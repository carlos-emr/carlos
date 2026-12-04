#!/bin/sh
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
#
# Installs the CARLOS clinic AI machine: the pinned Ollama, the pinned model, the frozen gateway, its services and
# firewall rules. Run with sudo. See README.md, steps 2 and 4.
#   sudo install.sh --carlos-ip <CARLOS host IP> --listen <this machine's reserved private IP>
#   sudo install.sh --enable --carlos-certificate <CARLOS's client certificate>      (after IT key steps 1 to 4)
# Exit code: 0 = done, 1 = refused (the last line says why), 2 = a usage error.
#
# The steps live in install_kit.py; this wrapper only makes sure the system python3 is usable first.
set -eu
case "$0" in */*) here=${0%/*} ;; *) here=. ;; esac
if [ ! -x /usr/bin/python3 ] || ! /usr/bin/python3 -I -c 'import sys; sys.exit(0 if sys.version_info >= (3, 10) else 1)'; then
  echo "REFUSED: /usr/bin/python3 3.10 or newer is needed (Ubuntu 24.04 has it)"
  exit 1
fi
exec /usr/bin/python3 -I -B "$here/install_kit.py" "$@"
