#!/usr/bin/python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Build the read-only Canadian address reference shipped by carlos-emr."""
import argparse
import csv
import hashlib
import io
import itertools
import os
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile

URL = "https://www150.statcan.gc.ca/n1/pub/46-26-0002/2022001/202606.zip"
SHA256 = "c87df8d39537b75146ab4b38b9b1ca1f820d72e0f74ee2b3722059851a564364"
SIZE = 1_665_944_959
MIN_USABLE = 10_000_000
ROWS = 17_362_476
PROVINCES = set("NL PE NS NB QC ON MB SK AB BC YT NT NU".split())
FIELDS = ("CIVIC_NO CIVIC_NO_SUFFIX MAIL_STREET_NAME MAIL_STREET_TYPE MAIL_STREET_DIR "
          "MAIL_MUN_NAME MAIL_PROV_ABVN MAIL_POSTAL_CODE").split()
POSTAL = re.compile(r"[ABCEGHJKLMNPRSTVXY][0-9][ABCEGHJKLMNPRSTVWXYZ][0-9][ABCEGHJKLMNPRSTVWXYZ][0-9]")
NUMBER = re.compile(r"[1-9][0-9]{0,8}")
SUFFIX = re.compile(r"[A-Za-z]|[0-9]+/[0-9]+")
MEMBER = re.compile(r"Addresses/Address_[0-9]{2}(?:_part_[0-9]+)?\.csv")


def verify(path):
    with path.open("rb") as source:
        if path.stat().st_size != SIZE or hashlib.file_digest(source, "sha256").hexdigest() != SHA256:
            raise ValueError("June 2026 National Address Register size or SHA-256 mismatch")


def project(source, records):
    """Emit two sort keys per civic address. Exclude unit, GUID and coordinate data."""
    total = usable = 0
    provinces = set()
    with zipfile.ZipFile(source) as archive:
        for item in archive.infolist():
            if not MEMBER.fullmatch(item.filename):
                continue
            with archive.open(item) as raw, io.TextIOWrapper(raw, "utf-8-sig", newline="") as stream:
                reader = csv.reader(stream, strict=True)
                headers = next(reader)
                if len(set(headers)) != len(headers):
                    raise ValueError("duplicate NAR columns")
                columns = [headers.index(key) for key in FIELDS]
                for row in reader:
                    total += 1
                    if len(row) != len(headers):
                        raise ValueError("incomplete NAR row")
                    number, suffix, name, kind, direction, city, province, code = (
                        row[i].strip() for i in columns)
                    code = code.replace(" ", "")
                    if not (NUMBER.fullmatch(number) and (not suffix or SUFFIX.fullmatch(suffix))
                            and name and city and province in PROVINCES and POSTAL.fullmatch(code)):
                        continue
                    civic = number + (" " if "/" in suffix else "") + suffix
                    street = (kind, name) if province == "QC" else (name, kind)
                    address = " ".join(part for part in (civic, *street, direction) if part)
                    if not address.isprintable() or not city.isprintable():
                        continue
                    usable += 1
                    provinces.add(province)
                    value = f"\t{code}\t{province}\t{city}\t{address}\n"
                    records.write(code[:3] + value)
                    records.write(province + number[-3:] + value)
    return total, usable, provinces


def pack(records, target):
    """Stream sorted groups into deterministic compressed partitions, bounded by one ZIP entry."""
    counts = [0, 0]
    with records.open("rb") as source, zipfile.ZipFile(target, "w") as archive:
        for key, group in itertools.groupby(source, lambda line: line.split(b"\t", 1)[0]):
            info = zipfile.ZipInfo(key.decode("ascii"))
            info.compress_type = zipfile.ZIP_DEFLATED
            with archive.open(info, "w") as entry:
                for line in group:
                    entry.write(line.split(b"\t", 1)[1])
                    counts[key[1:2].isdigit()] += 1
        if not counts[0] or counts[0] != counts[1]:
            raise ValueError("incomplete address index")
        archive.writestr(zipfile.ZipInfo("nar-202606-v1"), str(counts[0]))
    return counts[0]


def build(source, target):
    with tempfile.TemporaryDirectory(dir=target.parent) as scratch:
        work = Path(scratch)
        if not source:
            source = work / "202606.zip"
            subprocess.run(["curl", "--fail", "--silent", "--show-error", "--location",
                            "--proto", "=https", "--retry", "3", "--max-time", "900",
                            "--max-filesize", str(SIZE), "--output", str(source), URL], check=True)
        verify(source)
        unordered = work / "keys"
        ordered = work / "sorted"
        with unordered.open("w", encoding="utf-8") as records:
            total, usable, provinces = project(source, records)
        if total != ROWS or usable < MIN_USABLE or provinces != PROVINCES:
            raise ValueError(f"incomplete NAR input: {total} rows, {usable} usable, {sorted(provinces)}")
        subprocess.run(["sort", "-u", "--parallel=2", "-S", "256M", "-T", str(work),
                        "-o", str(ordered), str(unordered)], env={**os.environ, "LC_ALL": "C"}, check=True)
        unordered.unlink()
        result = work / "addresses.zip"
        unique = pack(ordered, result)
        result.replace(target)
        print(f"NAR June 2026: {total} rows, {usable} usable, {unique} distinct civic addresses")
        print(f"Installed addresses.zip size: {target.stat().st_size} bytes")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    local = os.environ.get("CARLOS_NAR_ZIP")
    build(Path(local) if local else None, args.target)
