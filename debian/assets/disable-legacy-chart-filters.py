#!/usr/bin/env python3
"""Apply the one-time chart filter defaults to a Java properties override."""

import os
from pathlib import Path
import sys
import tempfile


def disable_filters(properties: Path, marker: Path) -> None:
    if marker.exists():
        return
    properties = properties.resolve(strict=True)
    original = properties.read_bytes()
    metadata = properties.stat()
    # Java reads the last active value. Two newlines also end a continued
    # property in an existing locally edited file, without losing its value.
    expected = b"\n\n# Clinical access defaults set by the CARLOS upgrade\nprogram=off\nFILTER_ON_FACILITY=false\n"
    if not original.endswith(expected):
        fd, name = tempfile.mkstemp(dir=properties.parent)
        try:
            with os.fdopen(fd, "wb") as stream:
                os.fchown(stream.fileno(), metadata.st_uid, metadata.st_gid)
                os.fchmod(stream.fileno(), metadata.st_mode & 0o777)
                stream.write(original + expected)
                stream.flush()
                os.fsync(stream.fileno())
            os.replace(name, properties)
        finally:
            Path(name).unlink(missing_ok=True)
    if not properties.read_bytes().endswith(expected):
        raise OSError("Cannot verify the installed chart filter defaults")
    marker.touch()
    print("carlos-emr: Programs and facility record filtering set to off. "
          "This can reveal records scoped only by those controls. "
          "Facilities, signing, and patient restrictions remain available.")


if __name__ == "__main__":
    disable_filters(Path(sys.argv[1]), Path(sys.argv[2]))
