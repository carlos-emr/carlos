#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
#
# browser-portions.sh <on|bc> <folder for the results> [file with names]
#
# Runs the browser checks of one province in portions against the installation that
# `scripts/deb-docker-validation.sh up` has made, and writes a line for each check to
# <folder>/<province>.tsv (name, outcome, seconds, message). A check that has a line is not run
# again, so the script can be stopped and started at any time. To repeat a check, delete its line.
# Without a file with names it takes every check that needs no profile, no manual step and no
# outside service. Run it from the root of the clone. PORTION=<n> changes the size (default 25).
set -euo pipefail

province=${1:?province: on or bc}
out=${2:?folder for the results}
names=${3:-}
container=${CONTAINER:-carlos-deb-validation}
portion=${PORTION:-25}
mkdir -p "$out/logs"
results=$out/$province.tsv
touch "$results"

python3 - "$province" "$names" > "$out/$province.names" <<'PY'
import json, sys
province, names = sys.argv[1], sys.argv[2]
checks = json.load(open('scripts/playwright-suite.json', encoding='utf-8'))['checks']
mine = [c for c in checks if {p.lower() for p in c['provinces']} & {'all', province}]
if names:
    known = {c['name'] for c in mine}
    wanted = [n for n in open(names, encoding='utf-8').read().split()]
    for n in wanted:
        if n not in known:
            print('not a check of this province:', n, file=sys.stderr)
    chosen = [n for n in wanted if n in known]
else:
    usual = [c for c in mine if not c.get('manual') and not c.get('profile') and 'live-external' not in c['tiers']]
    order = {'smoke': 0, 'core': 1, 'front-door': 2, 'extended': 3}
    usual.sort(key=lambda c: (bool(c.get('runLast')), min(order.get(t, 4) for t in c['tiers'])))
    chosen = [c['name'] for c in usual]
print('\n'.join(chosen))
PY

while :; do
  mapfile -t next < <(awk -F'\t' 'NR == FNR { done[$1] = 1; next } !($1 in done)' \
    <(cut -f1 "$results"; echo '#') "$out/$province.names" | head -n "$portion")
  [ "${#next[@]}" -gt 0 ] || break
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  only=()
  for name in "${next[@]}"; do only+=(--only "$name"); done
  echo "$(date -u +%H:%M) $province: ${#next[@]} checks, from ${next[0]}"
  # A failed check gives a code other than 0; its line in the report says what happened.
  docker exec "$container" bash -c \
    '. /root/suite-env.sh; report=$1; shift; CARLOS_DISPOSABLE_HOST=true node scripts/run-playwright-suite.js "$@" --junit "$report"' \
    portion "/root/portion-$stamp.xml" --province "${province^^}" "${only[@]}" \
    > "$out/logs/$province-$stamp.log" 2>&1 || true
  if ! docker cp "$container:/root/portion-$stamp.xml" "$out/logs/$province-$stamp.xml" > /dev/null 2>&1; then
    echo "no report for this portion: read $out/logs/$province-$stamp.log" >&2
    exit 1
  fi
  python3 - "$out/logs/$province-$stamp.xml" >> "$results" <<'PY'
import sys
import xml.etree.ElementTree as ET
for case in ET.parse(sys.argv[1]).getroot().iter('testcase'):
    outcome, message = 'pass', ''
    for tag, word in (('failure', 'FAIL'), ('error', 'FAIL'), ('skipped', 'skip'), ('system-out', 'unexpected-pass')):
        found = case.find(tag)
        if found is not None:
            outcome, message = word, found.get('message') or found.text or ''
            break
    print(case.get('name'), outcome, case.get('time'), ' '.join(message.split())[:400], sep='\t')
PY
  missing=$(awk -F'\t' 'NR == FNR { done[$1] = 1; next } !($1 in done)' "$results" <(printf '%s\n' "${next[@]}"))
  if [ -n "$missing" ]; then
    printf '%s\n' "$missing" | sed 's/$/\tnot-run\t0\tno line in the report/' >> "$results"
  fi
done
cut -f2 "$results" | sort | uniq -c
