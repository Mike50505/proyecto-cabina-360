"""Bucket S3/R2 en memoria para pruebas (solo las operaciones que usa el proveedor)."""

import io
from urllib.parse import urlencode

from botocore.exceptions import ClientError


def _missing(operation: str) -> ClientError:
    return ClientError({"Error": {"Code": "404"}, "ResponseMetadata": {"HTTPStatusCode": 404}}, operation)


class _Body:
    def __init__(self, data: bytes):
        self._buffer = io.BytesIO(data)

    def read(self, size: int = -1) -> bytes:
        return self._buffer.read(size)

    def close(self) -> None:
        self._buffer.close()


class FakeS3Client:
    def __init__(self):
        self.objects: dict[tuple[str, str], bytes] = {}
        self.content_types: dict[tuple[str, str], str] = {}
        self.ranges: list[str | None] = []
        self.heads = 0

    def upload_fileobj(self, Fileobj, Bucket, Key, ExtraArgs=None, Config=None):  # noqa: N803
        chunks = []
        while block := Fileobj.read(64 * 1024):
            chunks.append(block)
        self.objects[(Bucket, Key)] = b"".join(chunks)
        self.content_types[(Bucket, Key)] = (ExtraArgs or {}).get("ContentType", "")

    def head_object(self, Bucket, Key):  # noqa: N803
        self.heads += 1
        if (Bucket, Key) not in self.objects:
            raise _missing("HeadObject")
        return {"ContentLength": len(self.objects[(Bucket, Key)])}

    def get_object(self, Bucket, Key, Range=None):  # noqa: N803
        if (Bucket, Key) not in self.objects:
            raise _missing("GetObject")
        self.ranges.append(Range)
        data = self.objects[(Bucket, Key)]
        start = int(Range.removeprefix("bytes=").split("-")[0]) if Range else 0
        return {"Body": _Body(data[start:])}

    def delete_object(self, Bucket, Key):  # noqa: N803
        self.objects.pop((Bucket, Key), None)
        return {}

    def copy_object(self, Bucket, Key, CopySource):  # noqa: N803
        self.objects[(Bucket, Key)] = self.objects[(CopySource["Bucket"], CopySource["Key"])]
        return {}

    def generate_presigned_url(self, operation, Params, ExpiresIn):  # noqa: N803
        query = {k: v for k, v in Params.items() if k not in {"Bucket", "Key"}}
        query["X-Amz-Expires"] = ExpiresIn
        return f"https://r2.example/{Params['Bucket']}/{Params['Key']}?{urlencode(query)}"

    def head_bucket(self, Bucket):  # noqa: N803
        return {}
