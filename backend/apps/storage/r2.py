"""Cloudflare R2 (API compatible con S3).

Mismo contrato que `LocalStorageProvider`: claves relativas validadas, tamaño y SHA-256
comprobados al escribir y lecturas por bloques con soporte de `seek` (rangos de video).
El bucket debe ser **privado**: los invitados nunca reciben una URL pública permanente.
"""

import hashlib
import io
import mimetypes
import threading
import time
from pathlib import PurePosixPath
from typing import BinaryIO, Iterable, Sequence

from .base import StoredObject
from .exceptions import InvalidStorageKey, StorageValidationError

_MISSING_CODES = {"404", "NoSuchKey", "NotFound"}


def validate_key(key: str) -> str:
    pure_key = PurePosixPath(key)
    if not key or pure_key.is_absolute() or not pure_key.parts or ".." in pure_key.parts:
        raise InvalidStorageKey("La clave de almacenamiento no es válida.")
    return str(pure_key)


def _is_missing(error) -> bool:
    response = getattr(error, "response", None) or {}
    code = str(response.get("Error", {}).get("Code", ""))
    status = str(response.get("ResponseMetadata", {}).get("HTTPStatusCode", ""))
    return code in _MISSING_CODES or status == "404"


class _ValidatingReader(io.RawIOBase):
    """Envuelve un stream: cuenta bytes, calcula SHA-256 y corta si excede el tamaño esperado."""

    def __init__(self, source: BinaryIO, expected_size: int):
        self._source = source
        self._expected = expected_size
        self.written = 0
        self.digest = hashlib.sha256()

    def readable(self) -> bool:
        return True

    def readinto(self, buffer) -> int:
        block = self._source.read(len(buffer))
        if not block:
            return 0
        self.written += len(block)
        if self.written > self._expected:
            raise StorageValidationError("El stream excede el tamaño esperado.")
        self.digest.update(block)
        buffer[: len(block)] = block
        return len(block)


class ConcatenatedReader(io.RawIOBase):
    """Lee varios streams seguidos (partes de una subida) sin cargarlos en memoria."""

    def __init__(self, streams: Iterable[BinaryIO]):
        self._streams = iter(streams)
        self._current: BinaryIO | None = None

    def readable(self) -> bool:
        return True

    def readinto(self, buffer) -> int:
        while True:
            if self._current is None:
                self._current = next(self._streams, None)
                if self._current is None:
                    return 0
            block = self._current.read(len(buffer))
            if block:
                buffer[: len(block)] = block
                return len(block)
            self._current.close()
            self._current = None

    def close(self) -> None:
        if self._current is not None:
            self._current.close()
            self._current = None
        super().close()


class R2ReadStream(io.RawIOBase):
    """Lectura perezosa con `seek`: cada salto pide a R2 solo el rango que falta."""

    def __init__(self, client, bucket: str, key: str, size: int):
        self._client = client
        self._bucket = bucket
        self._key = key
        self._size = size
        self._position = 0
        self._body = None

    @property
    def size(self) -> int:
        return self._size

    def readable(self) -> bool:
        return True

    def seekable(self) -> bool:
        return True

    def tell(self) -> int:
        return self._position

    def seek(self, offset: int, whence: int = io.SEEK_SET) -> int:
        if whence == io.SEEK_SET:
            position = offset
        elif whence == io.SEEK_CUR:
            position = self._position + offset
        elif whence == io.SEEK_END:
            position = self._size + offset
        else:
            raise ValueError("whence no válido")
        if position < 0:
            raise ValueError("Posición negativa")
        if position != self._position:
            self._close_body()
            self._position = position
        return self._position

    def readinto(self, buffer) -> int:
        if self._position >= self._size or len(buffer) == 0:
            return 0
        if self._body is None:
            response = self._client.get_object(
                Bucket=self._bucket, Key=self._key, Range=f"bytes={self._position}-"
            )
            self._body = response["Body"]
        block = self._body.read(len(buffer))
        if not block:
            return 0
        buffer[: len(block)] = block
        self._position += len(block)
        return len(block)

    def _close_body(self) -> None:
        if self._body is not None:
            try:
                self._body.close()
            finally:
                self._body = None

    def close(self) -> None:
        self._close_body()
        super().close()


class R2StorageProvider:
    """Proveedor de objetos para Cloudflare R2."""

    # Un video de 30 s a 1080p pesa 20–60 MB: una sola petición hasta 16 MB, por partes arriba.
    multipart_threshold = 16 * 1024 * 1024
    head_cache_seconds = 10.0

    def __init__(self, client, bucket: str, *, prefix: str = ""):
        if not bucket:
            raise ValueError("Falta el nombre del bucket de R2.")
        self.client = client
        self.bucket = bucket
        self.prefix = prefix.strip("/")
        self._heads: dict[str, tuple[float, int | None]] = {}
        self._lock = threading.Lock()

    @classmethod
    def from_settings(cls) -> "R2StorageProvider":
        import boto3
        from botocore.config import Config
        from django.conf import settings

        client = boto3.client(
            "s3",
            endpoint_url=settings.R2_ENDPOINT_URL,
            aws_access_key_id=settings.R2_ACCESS_KEY_ID,
            aws_secret_access_key=settings.R2_SECRET_ACCESS_KEY,
            region_name="auto",
            config=Config(
                signature_version="s3v4",
                retries={"max_attempts": 5, "mode": "standard"},
                connect_timeout=10,
                read_timeout=60,
                # Las sumas CRC automáticas de boto3 ≥ 1.36 no son necesarias con R2 y algunas
                # versiones del servicio las rechazaban: se piden solo cuando la API lo exige.
                request_checksum_calculation="when_required",
                response_checksum_validation="when_required",
            ),
        )
        return cls(client, settings.R2_BUCKET, prefix=settings.R2_KEY_PREFIX)

    # ── claves ──
    def _object_key(self, key: str) -> str:
        key = validate_key(key)
        return f"{self.prefix}/{key}" if self.prefix else key

    # ── metadatos con una caché corta (un reproductor pide muchos rangos seguidos) ──
    def _head_size(self, key: str) -> int | None:
        now = time.monotonic()
        with self._lock:
            cached = self._heads.get(key)
            if cached and now - cached[0] < self.head_cache_seconds:
                return cached[1]
        from botocore.exceptions import ClientError

        try:
            response = self.client.head_object(Bucket=self.bucket, Key=self._object_key(key))
            size = int(response["ContentLength"])
        except ClientError as error:
            if not _is_missing(error):
                raise
            size = None
        with self._lock:
            if len(self._heads) > 2048:
                self._heads.clear()
            self._heads[key] = (now, size)
        return size

    def _forget(self, key: str) -> None:
        with self._lock:
            self._heads.pop(key, None)

    # ── contrato StorageProvider ──
    def put_stream(self, key: str, stream: BinaryIO, *, expected_size: int) -> StoredObject:
        from boto3.s3.transfer import TransferConfig

        object_key = self._object_key(key)
        reader = _ValidatingReader(stream, expected_size)
        content_type = mimetypes.guess_type(key)[0] or "application/octet-stream"
        try:
            self.client.upload_fileobj(
                reader,
                self.bucket,
                object_key,
                ExtraArgs={"ContentType": content_type},
                Config=TransferConfig(
                    multipart_threshold=self.multipart_threshold,
                    multipart_chunksize=self.multipart_threshold,
                    use_threads=False,
                ),
            )
        finally:
            self._forget(key)
        if reader.written != expected_size:
            self.client.delete_object(Bucket=self.bucket, Key=object_key)
            raise StorageValidationError("El stream no coincide con el tamaño esperado.")
        return StoredObject(key=key, size=reader.written, sha256=reader.digest.hexdigest())

    def compose(
        self,
        source_keys: Sequence[str],
        destination_key: str,
        *,
        expected_size: int,
        expected_sha256: str,
    ) -> StoredObject:
        stream = ConcatenatedReader(self.open(key) for key in source_keys)
        try:
            stored = self.put_stream(destination_key, stream, expected_size=expected_size)
        finally:
            stream.close()
        if stored.sha256 != expected_sha256.lower():
            self.delete(destination_key)
            raise StorageValidationError("El checksum final no coincide.")
        return stored

    def open(self, key: str, mode: str = "rb") -> BinaryIO:
        if mode != "rb":
            raise ValueError("R2 solo se abre para lectura binaria.")
        size = self._head_size(key)
        if size is None:
            raise FileNotFoundError(key)
        return io.BufferedReader(R2ReadStream(self.client, self.bucket, self._object_key(key), size), 1024 * 1024)

    def exists(self, key: str) -> bool:
        return self._head_size(key) is not None

    def size(self, key: str) -> int:
        size = self._head_size(key)
        if size is None:
            raise FileNotFoundError(key)
        return size

    def delete(self, key: str) -> bool:
        existed = self._head_size(key) is not None
        self.client.delete_object(Bucket=self.bucket, Key=self._object_key(key))
        self._forget(key)
        return existed

    def move(self, source_key: str, destination_key: str) -> None:
        if not self.exists(source_key):
            raise FileNotFoundError(source_key)
        self.client.copy_object(
            Bucket=self.bucket,
            Key=self._object_key(destination_key),
            CopySource={"Bucket": self.bucket, "Key": self._object_key(source_key)},
        )
        self._forget(destination_key)
        self.delete(source_key)

    # ── extras de R2 ──
    def signed_url(
        self,
        key: str,
        *,
        expires: int,
        content_type: str | None = None,
        download: bool = False,
        filename: str | None = None,
    ) -> str:
        params = {
            "Bucket": self.bucket,
            "Key": self._object_key(key),
            "ResponseCacheControl": "private, no-store",
        }
        if content_type:
            params["ResponseContentType"] = content_type
        if download:
            from django.utils.http import content_disposition_header

            params["ResponseContentDisposition"] = content_disposition_header(True, filename or PurePosixPath(key).name)
        return self.client.generate_presigned_url("get_object", Params=params, ExpiresIn=expires)

    def ping(self) -> bool:
        self.client.head_bucket(Bucket=self.bucket)
        return True
