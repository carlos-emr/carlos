#!/bin/sh
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
#
# Removes what install.sh put on the clinic AI machine: both services and the firewall rules, the gateway, the model
# and the pinned Ollama. Keeps the install record, the log and the keys. Run with sudo. See README.md, "Uninstall".
#   sudo uninstall.sh                   keys and config kept
#   sudo uninstall.sh --destroy-keys    also shreds this machine's key and config, after a typed confirmation
#
# To stop the AI at once, do it on the CARLOS host instead (README.md, first section): nothing here is needed for that.
set -eu
case "$0" in */*) here=${0%/*} ;; *) here=. ;; esac
if [ ! -x /usr/bin/python3 ]; then
  echo "REFUSED: /usr/bin/python3 is needed"
  exit 1
fi
exec /usr/bin/python3 -I -B "$here/install_kit.py" --uninstall "$@"
