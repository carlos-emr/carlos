#!/bin/sh
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
#
# Install-day smoke test (README step 6), FAKE documents only. Run with sudo after step 4:
#   sudo clinic-ai-kit/smoke-test.sh smoke-set.json smoke-set-set2.json [review.csv]
#
# 1. A new folder /var/lib/carlos-clinic-ai/smoke-<UTC time>/, the gateway user's alone. It holds the two set parts
#    and the run script; nothing is appended to an earlier test's folder.
# 2. Two runs of the six documents, as the gateway user, through the installed gateway's own document route on the
#    local model (smoke/smoke_run.py). They take as long as the model does: on a CPU-only machine, tens of minutes.
# 3. The comparison against the frozen candidate's hosted answers (smoke/smoke_compare.py). Its exit code is this
#    script's: 0 PASS, 1 FAIL, 3 PENDING (points still to review), 2 refused.
set -eu
case "$0" in */*) here=${0%/*} ;; *) here=. ;; esac
if [ "$(id -u)" != 0 ]; then
  echo "REFUSED: run smoke-test.sh with sudo"
  exit 2
fi
if [ "$#" -lt 2 ] || [ "$#" -gt 3 ]; then
  echo "usage: sudo smoke-test.sh SMOKE-SET.json SMOKE-SET-SET2.json [REVIEW.csv]"
  exit 2
fi
if [ ! -x /usr/bin/python3 ]; then
  echo "REFUSED: /usr/bin/python3 is needed"
  exit 2
fi
manifest=$1
set2=$2
review=${3:-}
dir=/var/lib/carlos-clinic-ai/smoke-$(date -u +%Y%m%dT%H%M%SZ)
if [ -e "$dir" ]; then
  echo "REFUSED: $dir exists"
  exit 2
fi
install -d -o carlos-ai -g carlos-ai -m 700 "$dir"
install -o carlos-ai -g carlos-ai -m 600 "$manifest" "$dir/smoke-set.json"
install -o carlos-ai -g carlos-ai -m 600 "$set2" "$dir/smoke-set-set2.json"
install -o carlos-ai -g carlos-ai -m 600 -t "$dir" "$here/smoke/smoke_run.py" "$here/smoke/smoke_compare.py"
echo "smoke test folder: $dir"
for n in 1 2; do
  if ! runuser -u carlos-ai -- /usr/bin/python3 -I -B "$dir/smoke_run.py" \
      --set "$dir/smoke-set.json" "$dir/smoke-set-set2.json" --out "$dir/run$n.jsonl"; then
    echo "REFUSED: local run $n did not finish; nothing was compared"
    exit 2
  fi
done
set -- --set "$dir/smoke-set.json" "$dir/smoke-set-set2.json" --local "$dir/run1.jsonl" "$dir/run2.jsonl" \
  --json "$dir/report.json"
if [ -n "$review" ]; then
  set -- "$@" --review "$review"
fi
status=0
/usr/bin/python3 -I -B "$here/smoke/smoke_compare.py" "$@" || status=$?
echo "smoke test report: $dir/report.json (exit $status)"
exit "$status"
