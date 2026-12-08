#!/bin/sh
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
#
# IT key runbook, step 1, on the clinic AI machine: makes this machine's key and certificate in
# /etc/carlos-clinic-ai/tls/, as the gateway user, for the reserved address install.sh recorded. Prints the server pin
# and the certificate's expiry for the pilot record. Run with sudo, after install.sh.
#
# The key is made here and never leaves this machine. This script refuses when a key already exists: a key is never
# overwritten (runbook, "Replacing a key"). CARLOS's key is made on the CARLOS host (step 2), never here.
set -eu
case "$0" in */*) here=${0%/*} ;; *) here=. ;; esac
if [ ! -x /usr/bin/python3 ]; then
  echo "REFUSED: /usr/bin/python3 is needed"
  exit 1
fi
exec /usr/bin/python3 -I -B "$here/install_kit.py" --make-key "$@"
