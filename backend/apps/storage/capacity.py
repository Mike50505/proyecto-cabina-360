import shutil
from dataclasses import asdict, dataclass
from pathlib import Path

from django.conf import settings

from apps.core.exceptions import InsufficientStorage


@dataclass(frozen=True)
class StorageCapacity:
    total_bytes: int
    used_bytes: int
    free_bytes: int
    minimum_free_bytes: int

    @property
    def healthy(self) -> bool:
        return self.free_bytes >= self.minimum_free_bytes

    def as_dict(self) -> dict:
        return {**asdict(self), "healthy": self.healthy}


def storage_capacity() -> StorageCapacity:
    root = Path(settings.MEDIA_ROOT)
    root.mkdir(parents=True, exist_ok=True)
    usage = shutil.disk_usage(root)
    return StorageCapacity(
        total_bytes=usage.total,
        used_bytes=usage.used,
        free_bytes=usage.free,
        minimum_free_bytes=settings.MIN_FREE_STORAGE_BYTES,
    )


def ensure_storage_capacity(required_bytes: int = 0) -> StorageCapacity:
    capacity = storage_capacity()
    if capacity.free_bytes - required_bytes < capacity.minimum_free_bytes:
        raise InsufficientStorage(
            "El servidor no tiene espacio suficiente para recibir la carga.",
            code="insufficient_storage",
        )
    return capacity
