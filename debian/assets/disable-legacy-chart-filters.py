#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Apply the one-time chart filter defaults to a Java properties override."""

import fcntl
import os
from pathlib import Path
import stat
import sys

# Java reads the last active value. Two newlines also end a continued
# property in an existing locally edited file, without losing its value.
EXPECTED = b"\n\n# Clinical access defaults set by the CARLOS upgrade\nprogram=off\nFILTER_ON_FACILITY=false\n"


def disable_filters(properties: Path, marker: Path) -> None:
    if marker.exists():
        return
    properties = properties.resolve(strict=True)
    # Appended in place, never by renaming a new file over it, so the file keeps its inode: its other
    # hard links, ACLs and extended attributes stay with it, and the file a managed link names stays
    # the one its owner manages. Under the record lock that CARLOS's configuration preflight and
    # carlos-emr-properties-keeper take. A stop part-way leaves the original bytes and the start of the
    # block; the next configure appends the whole block again, its two newlines end that fragment, and
    # Java reads the last value.
    fd = os.open(properties, os.O_RDWR | os.O_NOFOLLOW)
    with os.fdopen(fd, "r+b") as stream:
        if not stat.S_ISREG(os.fstat(stream.fileno()).st_mode):
            raise OSError(f"{properties} is not a regular file")
        fcntl.lockf(stream, fcntl.LOCK_EX)
        if not stream.read().endswith(EXPECTED):
            stream.seek(0, os.SEEK_END)
            stream.write(EXPECTED)
            stream.flush()
            os.fsync(stream.fileno())
        stream.seek(0)
        if not stream.read().endswith(EXPECTED):
            raise OSError("Cannot verify the installed chart filter defaults")
    marker.touch()
    print("carlos-emr: Programs and facility record filtering set to off. "
          "This can reveal records scoped only by those controls. "
          "Facilities, signing, and patient restrictions remain available.")


if __name__ == "__main__":
    disable_filters(Path(sys.argv[1]), Path(sys.argv[2]))
