#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
set -euo pipefail

# Match the installed job's original Linux default shell for ordinary smoke.
if [[ ${CARLOS_PACKAGE_NOTE_DIAGNOSTIC:-} != true ]]; then
  exec bash -e "$1"
fi

phase=${CARLOS_PACKAGE_SMOKE_PHASE:-}
case "$phase" in
  companion|package-verification|install|report-lease|migrations|browser|server-audit|cleanup) ;;
  *) echo '{"outcome":"invalid-phase"}' >&2; exit 1 ;;
esac

if [[ ${GITHUB_EVENT_NAME:-} != workflow_dispatch || ${RUNNER_TEMP:-} != /* ||
      ! ${GITHUB_SHA:-} =~ ^[0-9a-f]{40}$ || ! ${GITHUB_RUN_ID:-} =~ ^[0-9]+$ ||
      ! ${GITHUB_RUN_ATTEMPT:-} =~ ^[0-9]+$ || ! ${CARLOS_PROVINCE:-} =~ ^(on|bc)$ ]]; then
  echo '{"outcome":"invalid-diagnostic-context"}' >&2
  exit 1
fi
umask 077
root=$RUNNER_TEMP/carlos-package-note-trace
scratch=$root/private
evidence=$root/evidence
mkdir -p "$scratch" "$evidence" 2>/dev/null || {
  echo '{"outcome":"diagnostic-storage-unavailable"}' >&2
  exit 1
}
# Raw logs, JUnit and fallback output must stay outside both artifact paths.
export LOG_DIR=$scratch
export GITHUB_STEP_SUMMARY=$scratch/step-summary.md
if [[ $phase == cleanup ]]; then
  trap 'rm -rf -- "$scratch" >/dev/null 2>&1' EXIT
fi

(
  # Keep setup and container/JUnit errors out of the console too.
  [[ $(git rev-parse HEAD) == "$GITHUB_SHA" ]] || exit 1
  if [[ $phase == browser ]]; then
    rm -f -- "$scratch/chart-note-trace.jsonl" "$evidence/chart-note-trace.jsonl" || exit 1
  fi
  bash -e "$1"
) >"$scratch/$phase.stdout" 2>&1 && step_exit=0 || step_exit=$?

trace_retained=false
exit_code=$step_exit
if [[ $phase == browser ]]; then
  if node scripts/lib/chart-lifecycle-trace.js "$scratch/chart-note-trace.jsonl" \
      "$evidence/chart-note-trace.jsonl" >"$scratch/trace-validation.log" 2>&1; then
    trace_retained=true
  elif [[ $exit_code == 0 ]]; then
    exit_code=1
  fi
fi

receipt=$(printf '{"phase":"%s","sourceSha":"%s","runId":"%s","attempt":"%s","province":"%s","stepExit":%s,"exit":%s,"traceRetained":%s}' \
  "$phase" "$GITHUB_SHA" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" "$CARLOS_PROVINCE" \
  "$step_exit" "$exit_code" "$trace_retained")
printf '%s\n' "$receipt"
if ! printf '%s\n' "$receipt" 2>/dev/null >"$evidence/phase-$phase.json"; then
  echo '{"outcome":"diagnostic-receipt-unavailable"}' >&2
  [[ $exit_code != 0 ]] || exit_code=1
fi
exit "$exit_code"
