#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 CARLOS Contributors
# The normal run only targets a disposable local beta11 Ontario demo.
set -euo pipefail
if [[ ${QA_7277_DISPOSABLE:-} != yes || ${QA_7277_SCALE:-} != yes || ${QA_7277_ROUND:-} != yes ]]; then
    echo "See docs/ui-tests/beta11-round-7277.md for the three opt-ins." >&2
    exit 2
fi
suite=$(dirname "$0")
out=${1:?Provide a new output directory}
umask 077
mkdir -- "$out"
export SCALE_LANES=1
unset SCALE_SEED SCALE_PLAN SCALE_LIMIT SCALE_CASE
for module in repeats birth renal fracture forms; do
    seed=yes
    if [[ $module == fracture ]]; then seed=no; fi
    code=0
    SCALE_SEED=$seed node "$suite/$module.js" > "$out/$module.jsonl" || code=$?
    if (( code > 1 )); then exit "$code"; fi
done
node "$suite/ledger.js" "$out"/{repeats,birth,renal,fracture,forms}.jsonl > "$out/results.csv"
