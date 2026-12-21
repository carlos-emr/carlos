#!/usr/bin/env bash
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 CARLOS Contributors
# Each suite has a fresh login. The notes instance uses the same demo database.
set -euo pipefail
if [[ ${QA_7277_DISPOSABLE:-} != yes || ${QA_7277_SCALE:-} != yes || ${QA_7277_FOLLOW:-} != yes ]]; then
    echo "See docs/ui-tests/beta11-follow-7277.md for the disposable demo opt-ins." >&2
    exit 2
fi
case ${BASE_URL:-} in
    http://127.0.0.1:19081/carlos) ;;
    *) echo "Set the beta11 demo BASE_URL." >&2; exit 2 ;;
esac
suite=$(dirname "$0")
out=${1:?Provide a new directory for the run}
umask 077
mkdir -- "$out"
export SCALE_LANES=1
unset SCALE_SEED SCALE_PLAN SCALE_LIMIT SCALE_CASE FOLLOW_MOVE
run_suite() {
    local name=$1 code=0
    shift
    env "$@" node "$suite/$name.js" > "$out/$name.jsonl" || code=$?
    if (( code > 1 )); then exit "$code"; fi
}
run_suite rx SCALE_SEED=yes
SCALE_SEED=yes FOLLOW_MOVE=yes node "$suite/phone.js" > "$out/setup.log"
run_suite phone
run_suite notes SCALE_SEED=yes BASE_URL=http://127.0.0.1:19082/carlos
run_suite measure SCALE_SEED=yes
run_suite labs
node "$suite/ledger.js" "$out"/{rx,phone,notes,measure,labs}.jsonl > "$out/results.csv"
