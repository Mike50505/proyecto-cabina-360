"""Reparte el almacenamiento entre el disco del servidor y R2.

- `temporary/…` (partes de subidas en curso, duran minutos): disco local, rápido y sin
  costo por operación.
- Todo lo demás (videos, miniaturas, logos, portadas): R2.
- Lectura, tamaño y borrado también miran el disco: los archivos que se guardaron antes de
  activar R2 siguen funcionando hasta copiarlos con `manage.py copy_media_to_r2`.
"""

from typing import BinaryIO, Sequence

from .base import StoredObject
from .exceptions import StorageValidationError
from .local import LocalStorageProvider
from .r2 import ConcatenatedReader, R2StorageProvider

TEMPORARY_PREFIX = "temporary/"


class RoutedStorageProvider:
    def __init__(self, local: LocalStorageProvider, remote: R2StorageProvider):
        self.local = local
        self.remote = remote

    @staticmethod
    def is_temporary(key: str) -> bool:
        return key.startswith(TEMPORARY_PREFIX)

    def _target(self, key: str):
        return self.local if self.is_temporary(key) else self.remote

    def put_stream(self, key: str, stream: BinaryIO, *, expected_size: int) -> StoredObject:
        return self._target(key).put_stream(key, stream, expected_size=expected_size)

    def compose(
        self,
        source_keys: Sequence[str],
        destination_key: str,
        *,
        expected_size: int,
        expected_sha256: str,
    ) -> StoredObject:
        if self.is_temporary(destination_key) and all(self.is_temporary(key) for key in source_keys):
            return self.local.compose(
                source_keys, destination_key, expected_size=expected_size, expected_sha256=expected_sha256
            )
        target = self._target(destination_key)
        stream = ConcatenatedReader(self.open(key) for key in source_keys)
        try:
            stored = target.put_stream(destination_key, stream, expected_size=expected_size)
        finally:
            stream.close()
        if stored.sha256 != expected_sha256.lower():
            target.delete(destination_key)
            raise StorageValidationError("El checksum final no coincide.")
        return stored

    def open(self, key: str, mode: str = "rb") -> BinaryIO:
        if self.is_temporary(key):
            return self.local.open(key, mode)
        try:
            return self.remote.open(key, mode)
        except FileNotFoundError:
            return self.local.open(key, mode)

    def exists(self, key: str) -> bool:
        if self.is_temporary(key):
            return self.local.exists(key)
        return self.remote.exists(key) or self.local.exists(key)

    def size(self, key: str) -> int:
        if self.is_temporary(key):
            return self.local.size(key)
        try:
            return self.remote.size(key)
        except FileNotFoundError:
            return self.local.size(key)

    def delete(self, key: str) -> bool:
        if self.is_temporary(key):
            return self.local.delete(key)
        deleted_remote = self.remote.delete(key)
        deleted_local = self.local.exists(key) and self.local.delete(key)
        return deleted_remote or deleted_local

    def move(self, source_key: str, destination_key: str) -> None:
        source_holder = self.local if self.is_temporary(source_key) or not self.remote.exists(source_key) else self.remote
        target = self._target(destination_key)
        if source_holder is target:
            target.move(source_key, destination_key)
            return
        size = source_holder.size(source_key)
        with source_holder.open(source_key) as stream:
            target.put_stream(destination_key, stream, expected_size=size)
        source_holder.delete(source_key)

    def signed_url(self, key: str, **options) -> str | None:
        """URL temporal de R2, o `None` si el archivo todavía está en el disco."""
        if self.is_temporary(key) or not self.remote.exists(key):
            return None
        return self.remote.signed_url(key, **options)

    def ping(self) -> bool:
        return self.remote.ping()
