#!/bin/sh
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
#
# Read-only hardware check for the machine that will run the CARLOS clinic AI. Needs no root, installs nothing,
# uses no network. Prints one PASS/WARN/FAIL line per item and a verdict, and writes hardware-report.json.
# Exit code: 0 = PASS (warnings allowed), 1 = a FAIL, 2 = a usage error. See README.md, step 1.
#
# The checks live in check_hardware.py. This wrapper only makes sure a usable python3 exists first, so a machine
# without one still gets a FAIL line rather than a shell error.
set -eu
case "$0" in */*) here=${0%/*} ;; *) here=. ;; esac
if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL  tools       missing: python3 3.10 or newer"
  echo "VERDICT: FAIL: tools"
  exit 1
fi
if ! python3 -I -c 'import sys; sys.exit(0 if sys.version_info >= (3, 10) else 1)'; then
  echo "FAIL  tools       missing: python3 3.10 or newer (this is $(python3 -I -c 'import platform; print(platform.python_version())'))"
  echo "VERDICT: FAIL: tools"
  exit 1
fi
exec python3 -I "$here/check_hardware.py" "$@"
