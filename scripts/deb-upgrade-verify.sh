#!/bin/bash
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
#
# This software is published under the GPL GNU General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 2
# of the License, or (at your option) any later version.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
#
# deb-upgrade-verify.sh — assert a package upgrade left an install intact.
# Takes the pre-upgrade snapshot in $PRE (from deb-upgrade-baseline.sh), takes
# a fresh one, diffs them, and asserts the contract an upgrade must keep:
# schema migrated forward (never re-run, never lost), the operator's password
# untouched, /etc config and TLS preserved, every clinical row count and every
# stored document file preserved, the service up behind the front door, and the
# new build identity in place. Run as root after `apt-get install` returns.
# UPGRADE_LOG, EXPECT_FLYWAY (count), EXPECT_NEW (space-separated versions) and
# EXPECT_TAG tune it for a given release pair. Otherwise the migration target is
# derived from the target package's common/province inventory. EXPECT_TAG must
# name the build expected before installation, or TARGET_BUILD_PROPERTIES must
# point at the build properties extracted from that package before the upgrade.
#
# EXPECT_FLYWAY counts applied history rows for this province. The derived count
# preserves the pre-upgrade history and adds only pending target migrations.
# EXPECT_NEW may be empty for a packaging-only upgrade.
#
# From 2026.08.0~alpha16 (developer builds: 2026.09.0~snapshot25) the carlos-ctl command is its own package that
# carlos-emr depends on (carlos-emr/carlos#4001). EXPECT_SPLIT=1 (the default
# once the post-upgrade dpkg knows carlos-ctl) adds the split contract: the
# command, its alias and its man page belong to carlos-ctl and nothing of the
# old in-carlos-emr copy remains; the manifests carlos-ctl reads are shipped by
# carlos-emr; `carlos-ctl check` names both package versions; the boot-time
# provisioning unit starts /usr/sbin/carlos-ctl. EXPECT_CTL pins the carlos-ctl
# version the upgrade was expected to leave installed (empty: any).
set -uo pipefail
PRE="${PRE:-/root/baseline-before.txt}"; POST="${POST:-/root/baseline-after.txt}"
UPGRADE_LOG="${UPGRADE_LOG:-/root/upgrade.log}"
EXPECT_TAG="${EXPECT_TAG:-}"
EXPECT_SPLIT="${EXPECT_SPLIT:-$(dpkg-query -W -f='${db:Status-Status}' carlos-ctl 2>/dev/null | grep -qx installed && echo 1 || echo 0)}"
EXPECT_CTL="${EXPECT_CTL:-}"
HERE="$(cd "$(dirname "$0")" && pwd)"
source "$HERE/lib/deb-upgrade-common.sh"
# Own the log path instead of writing a predictable name into a world-writable /tmp.
CHECK_LOG="$(mktemp -t deb-upgrade-check.XXXXXX)" || exit 2
DOC_LIST="$(mktemp -t deb-upgrade-documents.XXXXXX)" || { rm -f "$CHECK_LOG"; exit 2; }
trap 'rm -f "$CHECK_LOG" "$DOC_LIST"' EXIT
g() {
  awk -v key="$2" 'index($0,key "=")==1 { print substr($0,length(key)+2); found++ } END { if (found!=1) exit 1 }' "$1"
}
pass=0; fail=0
ok()  { echo "PASS $1"; pass=$((pass+1)); }
bad() { echo "FAIL $1"; fail=$((fail+1)); }
[ -r "$PRE" ] || { echo "PRE snapshot $PRE not readable"; exit 2; }
[[ ! "$PRE" -ef "$POST" ]] || { echo 'ERROR: PRE and POST must refer to different files; refusing to overwrite the baseline.' >&2; exit 2; }
[ "$(g "$PRE" baseline.format)" = 2 ] || { echo 'ERROR: capture a fresh format-2 PRE snapshot; legacy snapshots contain raw credential fields.' >&2; exit 2; }
if [ -z "$EXPECT_TAG" ]; then
  [ -r "${TARGET_BUILD_PROPERTIES:-}" ] || { echo 'ERROR: EXPECT_TAG or pre-extracted TARGET_BUILD_PROPERTIES is required.' >&2; exit 2; }
  EXPECT_TAG=$(python3 - "$TARGET_BUILD_PROPERTIES" <<'PYIDENTITY'
import pathlib,sys
keys=["build.version","build.job","build.number"]
lines=[line for line in pathlib.Path(sys.argv[1]).read_text().splitlines() if line.split("=",1)[0] in keys]
if any(sum(line.startswith(key+"=") and bool(line.split("=",1)[1]) for line in lines)!=1 for key in keys) or len(lines)!=3:
    raise SystemExit("target package requires exactly one nonempty build.version, build.job and build.number")
print(" ".join(lines)+" ",end="")
PYIDENTITY
  ) || { echo 'ERROR: target package build identity is incomplete or duplicated.' >&2; exit 2; }
fi
if [ -z "${EXPECT_FLYWAY:-}" ] || [ -z "${EXPECT_NEW+x}" ]; then
  migration_province=$(g "$PRE" cfg.province)
  [ "${migration_province,,}" != other ] || migration_province=on
  derived=$(python3 "$HERE/lib/deb-upgrade-expectations.py" "$PRE" \
    "${TARGET_MIGRATION_DIR:-$CARLOS_SHARE_DIR/schema/migration}" "$migration_province") || exit 2
  EXPECT_FLYWAY="${EXPECT_FLYWAY:-${derived%%$'\n'*}}"
  derived_new=${derived#*$'\nversions='}
  EXPECT_NEW="${EXPECT_NEW-$derived_new}"
fi
[ -r "$UPGRADE_LOG" ] && { echo "== upgrade log =="; grep -E "^UPGRADE_RC=" "$UPGRADE_LOG"; grep -iE "^E: |dpkg: error|No space|FAILED" "$UPGRADE_LOG" | head -5 | cut -c1-140; }
if [ -r "$UPGRADE_LOG" ] && grep -q '^UPGRADE_RC=' "$UPGRADE_LOG"; then
  upgrade_rc=$(g "$UPGRADE_LOG" UPGRADE_RC)
  [ "$upgrade_rc" = 0 ] || bad 'upgrade command failed or its recorded exit status is invalid'
fi
started=$SECONDS; deadline=$((SECONDS+300)); c=000
while [ "$SECONDS" -lt "$deadline" ]; do
  c=$(curl -sk --max-time 10 -o /dev/null -w "%{http_code}" "$FRONT_URL") || c=000
  [ "$c" = 200 ] && break
  sleep 5
done
echo "front=$c after $((SECONDS-started))s"
echo "== carlos-ctl check =="
carlos-ctl check > "$CHECK_LOG" 2>&1 || bad 'carlos-ctl health check failed'
grep -E "All checks passed|check\(s\) failed" "$CHECK_LOG" || true
if ! "$HERE/deb-upgrade-baseline.sh" > "$POST"; then
  echo 'ERROR: post-upgrade baseline failed; refusing to compare partial snapshots.' >&2
  exit 2
fi
# Required values must exist exactly once and be non-empty: missing queries or
# malformed snapshots must never turn into equality-of-empty-values successes.
required=(baseline.format service.active flyway.count flyway.versions flyway.failed admin.hash admin.forceReset admin.pin
  cfg.carlos-emr.env.sha cfg.carlos.properties.sha cfg.backup.env.sha cfg.tls.cert.sha cfg.province cfg.tz cfg.dbname cfg.tls.mode
  rows.demographic rows.appointment rows.prescription rows.drugs rows.allergies rows.consultationRequests rows.casemgmt_note
  rows.preventions rows.hl7TextMessage rows.document rows.tickler docs.files war.buildtag http.front)
for snapshot in "$PRE" "$POST"; do
  for key in "${required[@]}"; do
    if ! value=$(g "$snapshot" "$key") || [ -z "$value" ]; then
      echo "ERROR: missing, duplicate or empty required snapshot field: $key" >&2
      exit 2
    fi
    case "$key" in
      flyway.count|flyway.failed|rows.*|docs.files)
        [[ $value =~ ^[0-9]+$ ]] || { echo "ERROR: non-numeric snapshot field: $key" >&2; exit 2; } ;;
      admin.hash|admin.pin)
        [[ $value =~ ^[[:xdigit:]]{64}$ ]] || { echo "ERROR: invalid credential digest field: $key" >&2; exit 2; } ;;
    esac
  done
done
# Older format-2 PRE receipts predate this field. Require it only in the
# freshly captured POST; old preservation digests already include all prior bytes.
if ! cutover_status=$(g "$POST" cfg.modernChartCutover) || [ -z "$cutover_status" ]; then
  echo 'ERROR: missing, duplicate or empty required snapshot field: cfg.modernChartCutover' >&2
  exit 2
fi
echo "== pre/post diff (changed non-credential keys) =="
diff <(grep -v '^admin\.' "$PRE" | sort) <(grep -v '^admin\.' "$POST" | sort) | grep -E "^[<>]" | sed 's/^</  before: /;s/^>/  after:  /' || true
echo "== assertions =="
# The postinst always appends this exact final entry after init-config. Its
# presence proves older Properties readers see true without ignoring or
# rewriting any prior operator definitions. Preservation hashes omit only
# exact migration entries (including previous configures), retaining original
# operator chart flags and comments.
if [ "$cutover_status" = ready ]; then
  ok "mandatory modern-chart cutover is durably configured for rollback"
else
  bad "mandatory AbandonOldChart=true cutover is missing from the external configuration"
fi
[ "$(g "$POST" service.active)" = active ] && ok "carlos-emr service active" || bad "service is $(g "$POST" service.active)"
[ "$(g "$POST" flyway.count)" = "$EXPECT_FLYWAY" ] && [ "$(g "$POST" flyway.failed)" = 0 ] && ok "Flyway at $EXPECT_FLYWAY applied, 0 failed" || bad "flyway count=$(g "$POST" flyway.count) failed=$(g "$POST" flyway.failed)"
newv=$(comm -13 <(g "$PRE" flyway.versions | tr , '\n' | sort) <(g "$POST" flyway.versions | tr , '\n' | sort) | sort -V | tr '\n' ' ' | sed 's/ $//')
[ "$newv" = "$EXPECT_NEW" ] && ok "exactly the expected new migrations applied: $newv" || bad "new migrations were: '$newv' (expected '$EXPECT_NEW')"
# A successful version row alone cannot prove that the conversion ran.
if [[ " $EXPECT_NEW " == *" 1.0.59.72 "* ]]; then
  completed=$(db_query "SELECT COUNT(*) FROM phone_number_original
    WHERE kind='run' AND route='migration' AND JSON_VALID(detail)
      AND JSON_EXTRACT(detail,'$.notStored')=0") || completed=''
  [ "$completed" = 1 ] && ok "phone conversion completed with no remaining legacy values" || bad "missing or incomplete phone conversion report"
fi
lost=$(comm -23 <(g "$PRE" flyway.versions | tr , '\n' | sort) <(g "$POST" flyway.versions | tr , '\n' | sort) | tr '\n' ' ')
[ -z "$lost" ] && ok "no previously applied migration disappeared from history" || bad "migrations missing after upgrade: $lost"
[ "$(g "$PRE" admin.hash)" = "$(g "$POST" admin.hash)" ] && ok "operator password digest unchanged (bootstrap-admin is idempotent)" || bad "selected administrator password CHANGED across upgrade"
[ "$(g "$PRE" admin.pin)" = "$(g "$POST" admin.pin)" ] && ok "operator PIN digest unchanged" || bad "selected administrator PIN CHANGED across upgrade"
[ "$(g "$POST" admin.forceReset)" = "$(g "$PRE" admin.forceReset)" ] && ok "forcePasswordReset unchanged" || bad "forcePasswordReset $(g "$PRE" admin.forceReset) -> $(g "$POST" admin.forceReset)"
for k in cfg.carlos-emr.env.sha cfg.backup.env.sha cfg.tls.cert.sha cfg.province cfg.tz cfg.dbname cfg.tls.mode; do [ "$(g "$PRE" $k)" = "$(g "$POST" $k)" ] && ok "$k preserved" || bad "$k changed: $(g "$PRE" $k) -> $(g "$POST" $k)"; done
# carlos.properties must be byte-identical EXCEPT for the one-time rewrites the
# postinst is allowed to make on the upgrade that first writes each sentinel:
# the old stock health_tracker=false becomes true (.health-tracker-default-migrated),
# and each OSCAR_DEFAULT_MIGRATIONS key's old stock line becomes the OSCAR
# installer value (.oscar-feature-defaults-migrated). The one other tolerated
# difference is layout alone -- the same active settings, with keys commented
# out and re-appended unchanged -- which the cfg.carlos.properties.active.sha
# digest isolates. Any other changed, added or removed active setting is still
# a failure. The exact mandatory-modern-chart suffix is also excluded from
# preservation hashes, with its presence checked above. Prior chart values and
# comments remain compared. Keep the pairs in step with debian/carlos-emr.postinst.
OSCAR_DEFAULT_MIGRATIONS=(
  'new_flowsheet_enabled=false|new_flowsheet_enabled=true'
  'workflow_enhance=false|workflow_enhance=true'
  'rx_fax_enabled=false|rx_fax_enabled=true'
  'eform_signature_enabled=false|eform_signature_enabled=true'
  'eform_generator_indivica_signature_enabled=false|eform_generator_indivica_signature_enabled=true'
  'eform_generator_indivica_print_enabled=false|eform_generator_indivica_print_enabled=true'
  'eform_generator_indivica_fax_enabled=false|eform_generator_indivica_fax_enabled=true'
  'tickler_edit_enabled=false|tickler_edit_enabled=true'
  'consultation_dynamic_labelling_enabled=false|consultation_dynamic_labelling_enabled=true'
  'onare_labreqver=07|onare_labreqver=10'
  'lab_req_include_chartno=false|lab_req_include_chartno=true'
  'use_lab_clientreference=false|use_lab_clientreference=true'
  'ALLOW_UPDATE_DOCUMENT_CONTENT= false|ALLOW_UPDATE_DOCUMENT_CONTENT= true'
  'displayNotesOnScheduleScreen=false|displayNotesOnScheduleScreen=true'
  'displayAlertsOnScheduleScreen=false|displayAlertsOnScheduleScreen=true'
  'DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=false|DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=true'
)
# The OAuth access-mode keys are reset to their stock default once, from ANY
# single-definition value (.oauth-access-defaults-migrated). Keep in step with
# the OAUTH_ACCESS_DEFAULTS block in debian/carlos-emr.postinst.
OAUTH_ACCESS_DEFAULTS=(
  'oauth.scope.enforcement.enabled|oauth.scope.enforcement.enabled=false'
  'oauth.scope.legacy.access|oauth.scope.legacy.access=restricted'
)
# The old stock HL7_LAB_MEASUREMENT_FILTER line (#4613) is rewritten once to the
# line the package's skeleton carries (.lab-measurement-filter-migrated). The
# snapshots carry digests of that key, so this is the 16-hex sha256 prefix of the
# old stock line plus its newline: the LAB_FILTER_OLD of debian/carlos-emr.postinst,
# and a contract test holds the two together.
LAB_FILTER_OLD_SHA=8a16bd11665e3306
# The #4613 stock line, which matched its words at the start of a result, is in
# turn rewritten once to the skeleton's line (.lab-measurement-filter-words-migrated,
# #6121): the 16-hex sha256 prefix of that line plus its newline, the
# LAB_FILTER_WORDS_OLD of debian/carlos-emr.postinst.
LAB_FILTER_WORDS_OLD_SHA=f799b7ced1fe272d
# The digest of no definition at all (sha256 of empty input): a skeleton that
# lacks the key, or an /etc file whose key was deleted, never sanctions a rewrite.
LAB_FILTER_NONE_SHA=e3b0c44298fc1c14
# The old stock Help link (a path that now returns 404) is rewritten once to the
# line the package's skeleton carries (.help-url-default-migrated). Keep in step
# with the HELP_URL block in debian/carlos-emr.postinst; a contract test holds
# these two lines to the postinst and to the shipped carlos.properties.
HELP_URL_OLD='resource_base_url=http://oscarmanual.org/14/'
HELP_URL_NEW='resource_base_url=https://github.com/carlos-emr/carlos/wiki'
ht_pre=$(g "$PRE" cfg.healthTracker 2>/dev/null || true); ht_post=$(g "$POST" cfg.healthTracker 2>/dev/null || true)
ht_sentinel_pre=$(g "$PRE" sentinel..health-tracker-default-migrated 2>/dev/null || true)
od_sentinel_pre=$(g "$PRE" sentinel..oscar-feature-defaults-migrated 2>/dev/null || true)
oa_sentinel_pre=$(g "$PRE" sentinel..oauth-access-defaults-migrated 2>/dev/null || true)
# Every migrated line either stayed put or made exactly its sanctioned
# old-stock -> new-stock move on an upgrade that had not yet run that migration.
ht_ok=0
if [ "$ht_pre" = "$ht_post" ] || { [ "$ht_pre" = health_tracker=false ] && [ "$ht_post" = health_tracker=true ] && [ "$ht_sentinel_pre" != yes ]; }; then ht_ok=1; fi
od_ok=1; od_changed=""
for pair in "${OSCAR_DEFAULT_MIGRATIONS[@]}"; do
  old_line=${pair%%'|'*}; new_line=${pair#*'|'}; k=${old_line%%=*}
  pre=$(g "$PRE" "cfg.oscarDefault.$k" 2>/dev/null || true); post=$(g "$POST" "cfg.oscarDefault.$k" 2>/dev/null || true)
  [ "$pre" = "$post" ] && continue
  od_changed="$od_changed $k"
  { [ "$pre" = "$old_line" ] && [ "$post" = "$new_line" ] && [ "$od_sentinel_pre" != yes ]; } || od_ok=0
done
# An OAuth access key either stayed put or, on the upgrade that first writes
# its sentinel, moved from one definition of any value to exactly the stock line.
oa_ok=1; oa_changed=""
for pair in "${OAUTH_ACCESS_DEFAULTS[@]}"; do
  k=${pair%%'|'*}; new_line=${pair#*'|'}
  pre=$(g "$PRE" "cfg.oauthAccess.$k" 2>/dev/null || true); post=$(g "$POST" "cfg.oauthAccess.$k" 2>/dev/null || true)
  [ "$pre" = "$post" ] && continue
  oa_changed="$oa_changed $k"
  case "$pre" in
    *';'*|'') oa_ok=0; continue ;;
  esac
  { [ "$post" = "$new_line" ] && [ "$oa_sentinel_pre" != yes ]; } || oa_ok=0
done
# The lab filter either stayed put or, on the upgrade that first writes its
# sentinel, moved from exactly the old stock line to exactly the skeleton's.
lf_pre=$(g "$PRE" cfg.labFilter.sha 2>/dev/null || true); lf_post=$(g "$POST" cfg.labFilter.sha 2>/dev/null || true)
lf_skel=$(g "$POST" cfg.labFilter.skel.sha 2>/dev/null || true)
lf_sentinel_pre=$(g "$PRE" sentinel..lab-measurement-filter-migrated 2>/dev/null || true)
# The digests above see only the plain spelling of the key. The rewrites run only when the key has ONE logical
# definition (java.util.Properties: continuations joined, key escapes decoded), so a stock physical line that a
# later, differently spelled definition overrides is not a rewrite the upgrade owed. The baseline records the
# count. A PRE snapshot from an older baseline has none: then the count this run recorded in POST stands in for
# it, because a correct upgrade never changes it (the rewrite turns the one definition it owes into one, and
# nothing else in an upgrade writes this key; a file it left alone is counted as it was). Without either count,
# whether a rewrite was owed is unknown, and the checks below say so rather than report a missed rewrite.
lf_logical=$(g "$PRE" cfg.labFilter.logical 2>/dev/null || true)
[[ $lf_logical =~ ^[0-9]+$ ]] || lf_logical=$(g "$POST" cfg.labFilter.logical 2>/dev/null || true)
lf_counted() { [[ $lf_logical =~ ^[0-9]+$ ]]; }
lf_unique() { [ "$lf_logical" = 1 ]; }
lf_uncounted_msg="HL7_LAB_MEASUREMENT_FILTER: neither snapshot counts the key's definitions (cfg.labFilter.logical), so whether the upgrade owed the rewrite could not be established"
lf_around_msg="HL7_LAB_MEASUREMENT_FILTER was rewritten to the skeleton's line, but the lines that would define the key inside other values are not as PRE had them (or, with a PRE snapshot that predates cfg.labFilter.outside.sha, POST is not one plain single-line definition)"
# How Java reads the key, from the parser the postinst shares. cfg.labFilter.effective.sha is the physical span of
# its LAST definition, the one Java uses; with one definition it is what the rewrite compares with the stock line,
# so a stock-looking line inside another property's continued value is no definition at all.
# cfg.labFilter.outside.sha digests the lines that would define the key but sit inside another property's value.
# The plain digest above covers both kinds of plain line, so what was owed and done is decided from the parse, and
# the lines inside other values are checked apart.
lf_logical_post=$(g "$POST" cfg.labFilter.logical 2>/dev/null || true)
lf_def_pre=$(g "$PRE" cfg.labFilter.effective.sha 2>/dev/null || true)
lf_def_post=$(g "$POST" cfg.labFilter.effective.sha 2>/dev/null || true)
lf_out_pre=$(g "$PRE" cfg.labFilter.outside.sha 2>/dev/null || true)
lf_out_post=$(g "$POST" cfg.labFilter.outside.sha 2>/dev/null || true)
lf_is_def() { [[ $1 =~ ^([0-9a-f]{16}|none)$ ]]; }
# An older PRE snapshot records no parse; it is judged only against an ordinary POST: the key's one definition is
# its only plain line, on one physical line, and no line that would define the key sits inside another value.
lf_plain_post() { [ "$lf_logical_post" = 1 ] && [ "$lf_def_post" = "$lf_post" ] && [ "$lf_out_post" = "$LAB_FILTER_NONE_SHA" ]; }
lf_none_post() { [ "$lf_logical_post" = 0 ] && [ "$lf_post" = "$LAB_FILTER_NONE_SHA" ] && [ "$lf_out_post" = "$LAB_FILTER_NONE_SHA" ]; }
if lf_is_def "$lf_def_pre"; then
  lf_def=$lf_def_pre
elif [ -n "$lf_pre" ] && [ "$lf_pre" = "$lf_post" ] && lf_is_def "$lf_def_post"; then
  # Plain lines left alone: POST's parse is PRE's, unless something reordered the file (checked below).
  lf_def=$lf_def_post
else
  # Only the plain line is known; an ordinary POST has to confirm it (lf_around_kept).
  lf_def=$lf_pre
fi
# Owed: the key had one definition and its span was exactly that stock line. Done: POST has one definition and it
# is the skeleton's line. Around: the lines that would define the key inside other values are as PRE had them; for
# an older PRE snapshot, POST must be ordinary.
lf_owed() { lf_unique && [ "$lf_def" = "$1" ]; }
lf_done() { [ "$lf_logical_post" = 1 ] && [ "$lf_def_post" = "$lf_skel" ]; }
lf_around_kept() {
  if [[ $lf_out_pre =~ ^[0-9a-f]{16}$ ]]; then [ "$lf_out_pre" = "$lf_out_post" ]; else lf_plain_post; fi
}
lfw_sentinel_pre=$(g "$PRE" sentinel..lab-measurement-filter-words-migrated 2>/dev/null || true)
# The skeleton's line counts only when it exists and is not the old line itself.
lf_skel_fixed() { [ -n "$lf_skel" ] && [ "$lf_skel" != "$LAB_FILTER_OLD_SHA" ] && [ "$lf_skel" != "$LAB_FILTER_NONE_SHA" ]; }
# ... and, for the #6121 move, is not the #4613 line either.
lf_skel_words_fixed() { lf_skel_fixed && [ "$lf_skel" != "$LAB_FILTER_WORDS_OLD_SHA" ]; }
lf_ok=0; lf_changed=no
if [ -n "$lf_pre" ] && [ "$lf_pre" = "$lf_post" ]; then
  lf_ok=1
elif lf_owed "$LAB_FILTER_OLD_SHA" && lf_skel_fixed && lf_done && lf_around_kept && [ "$lf_sentinel_pre" != yes ]; then
  lf_ok=1; lf_changed=yes
elif lf_owed "$LAB_FILTER_WORDS_OLD_SHA" && lf_skel_words_fixed && lf_done && lf_around_kept && [ "$lfw_sentinel_pre" != yes ]; then
  lf_ok=1; lf_changed=yes
elif ! lf_is_def "$lf_def_pre" && [ -n "$lf_pre" ] && lf_done && ! lf_plain_post; then
  # The skeleton's line is POST's only definition, but an older PRE snapshot cannot show what was there before.
  bad "HL7_LAB_MEASUREMENT_FILTER: POST's only definition is the skeleton's line, but the PRE snapshot predates cfg.labFilter.effective.sha and POST is not one plain single-line definition, so whether the upgrade owed and made only the stock rewrite could not be established"
fi
# Unchanged plain lines do not show that Java still uses the same definition: the last one wins, whatever its
# spelling, so two definitions that trade places, or an edit of one spelled another way, leave the plain digest
# and the per-key digests as they were; so does swapping the continuation lines of a continued definition and
# another value. Compare the effective definition with PRE's record. An older PRE snapshot has none: then accept
# only an ordinary POST (or a key with no definition and no plain line), or a file left as it was apart from the
# modern-chart cutover entry, and otherwise report that preservation could not be established.
lf_file_kept() {
  local pre post pre_kept post_kept
  pre=$(g "$PRE" cfg.carlos.properties.sha 2>/dev/null || true); post=$(g "$POST" cfg.carlos.properties.sha 2>/dev/null || true)
  pre_kept=$(g "$PRE" cfg.carlos.properties.withoutCutover.sha 2>/dev/null || true)
  post_kept=$(g "$POST" cfg.carlos.properties.withoutCutover.sha 2>/dev/null || true)
  [ -n "$pre" ] && { [ "$pre" = "$post" ] || { [ -n "$post_kept" ] && { [ "$pre" = "$post_kept" ] || [ "$pre_kept" = "$post_kept" ]; }; }; }
}
if [ "$lf_ok" = 1 ] && [ "$lf_changed" = no ]; then
  if lf_is_def "$lf_def_pre"; then
    if [ "$lf_def_pre" != "$lf_def_post" ]; then
      lf_ok=0
      bad "the HL7_LAB_MEASUREMENT_FILTER definition Java uses (the last of ${lf_logical:-?}) changed: '$lf_def_pre' -> '$lf_def_post'"
    fi
  elif ! lf_plain_post && ! lf_none_post && ! lf_file_kept; then
    lf_ok=0
    bad "HL7_LAB_MEASUREMENT_FILTER: the PRE snapshot predates cfg.labFilter.effective.sha, carlos.properties changed and the key is not one plain single-line definition (POST: ${lf_logical_post:-?} definitions), so whether the definition Java uses was preserved could not be established"
  fi
fi
# The Help link either stayed put or, on the upgrade that first writes its
# sentinel, moved from exactly the old stock line to exactly the new one.
hu_pre=$(g "$PRE" cfg.helpUrl 2>/dev/null || true); hu_post=$(g "$POST" cfg.helpUrl 2>/dev/null || true)
hu_sentinel_pre=$(g "$PRE" sentinel..help-url-default-migrated 2>/dev/null || true)
hu_ok=0; hu_changed=no
if [ "$hu_pre" = "$hu_post" ]; then
  hu_ok=1
elif [ "$hu_pre" = "$HELP_URL_OLD" ] && [ "$hu_post" = "$HELP_URL_NEW" ] && [ "$hu_sentinel_pre" != yes ]; then
  hu_ok=1; hu_changed=yes
fi
# The Query by Example reporting account (#3372): either both keys stayed put,
# or the install recorded none and carlos-ctl db-users added carlos_report with a
# password (the snapshots hold only a digest of it). A changed name, or a password
# replaced across an upgrade, is not sanctioned.
rp_user_pre=$(g "$PRE" cfg.reportingUser 2>/dev/null || true); rp_user_post=$(g "$POST" cfg.reportingUser 2>/dev/null || true)
rp_pw_pre=$(g "$PRE" cfg.reportingPassword 2>/dev/null || true); rp_pw_post=$(g "$POST" cfg.reportingPassword 2>/dev/null || true)
rp_ok=0; rp_changed=no
if [ "$rp_user_pre" = "$rp_user_post" ] && [ "$rp_pw_pre" = "$rp_pw_post" ]; then
  rp_ok=1
elif { [ -z "$rp_user_pre" ] || [ "$rp_user_pre" = db_reporting_username= ]; } \
    && { [ -z "$rp_pw_pre" ] || [ "$rp_pw_pre" = none ]; } \
    && [ "$rp_user_post" = db_reporting_username=carlos_report ] \
    && [ -n "$rp_pw_post" ] && [ "$rp_pw_post" != none ]; then
  rp_ok=1; rp_changed=added
fi
# Exempt only the packaged defaults block from the preservation hash. Verify
# the marker and effective settings separately so a missing or repeated reset fails.
if [ -r "$CARLOS_SHARE_DIR/disable-legacy-chart-filters.py" ]; then
  chart_pre=$(g "$PRE" cfg.chartFilterDefaults 2>/dev/null || true)
  chart_post=$(g "$POST" cfg.chartFilterDefaults 2>/dev/null || true)
  chart_marker_pre=$(g "$PRE" sentinel..legacy-chart-filters-disabled 2>/dev/null || true)
  chart_marker_post=$(g "$POST" sentinel..legacy-chart-filters-disabled 2>/dev/null || true)
  if [[ $chart_marker_pre == yes && $chart_marker_post == yes && $chart_pre =~ ^(0|[1-9][0-9]*):(off|other)$ && $chart_pre == "$chart_post" ]]; then
    ok "previously applied chart defaults preserved"
  elif [[ $chart_marker_pre == no && $chart_marker_post == yes && $chart_pre =~ ^(0|[1-9][0-9]*):(off|other)$ && $chart_post =~ ^[1-9][0-9]*:off$ ]] &&
       { [[ ${chart_post%%:*} -eq $((${chart_pre%%:*} + 1)) ]] || [[ $chart_pre == "$chart_post" ]]; }; then
    ok "Programs and facility record filtering turned off on upgrade"
  else
    bad "chart filter defaults or one-time marker could not be verified"
  fi
fi
cutover_normalized_pre=$(g "$PRE" cfg.carlos.properties.withoutCutover.sha 2>/dev/null || true)
cutover_normalized_post=$(g "$POST" cfg.carlos.properties.withoutCutover.sha 2>/dev/null || true)
lease_migrated_hash=$(g "$PRE" cfg.carlos.properties.afterLeaseMigration.sha 2>/dev/null || true)
active_post=$(g "$POST" cfg.carlos.properties.active.sha 2>/dev/null || true)
if [ "$(g "$PRE" cfg.carlos.properties.sha)" = "$(g "$POST" cfg.carlos.properties.sha)" ]; then
  ok "cfg.carlos.properties.sha preserved"
elif [ -n "$cutover_normalized_post" ] && {
    [ "$(g "$PRE" cfg.carlos.properties.sha)" = "$cutover_normalized_post" ] \
    || { [ -n "$cutover_normalized_pre" ] && [ "$cutover_normalized_pre" = "$cutover_normalized_post" ]; }
  }; then
  # Exact whole-file equality after removing only known cutover entries. The
  # first comparison also supports a receipt made before this metadata existed.
  ok "cfg.carlos.properties.sha preserved apart from the packaged chart defaults"
elif [ "$ht_ok" = 1 ] && [ "$od_ok" = 1 ] && [ "$oa_ok" = 1 ] && [ "$lf_ok" = 1 ] && [ "$hu_ok" = 1 ] && [ "$rp_ok" = 1 ] \
    && [ -n "$(g "$PRE" cfg.carlos.properties.otherKeys.sha 2>/dev/null || true)" ] \
    && [ "$(g "$PRE" cfg.carlos.properties.otherKeys.sha)" = "$(g "$POST" cfg.carlos.properties.otherKeys.sha)" ]; then
  ok "cfg.carlos.properties.sha changed only by the one-time stock-default migrations (health_tracker: '$ht_pre' -> '$ht_post'; OSCAR defaults:${od_changed:- none}; OAuth access:${oa_changed:- none}; lab filter: $lf_changed; Help link: $hu_changed; reporting account: $rp_changed)"
elif [ -n "$(g "$PRE" cfg.carlos.properties.active.sha 2>/dev/null || true)" ] \
    && [ "$(g "$PRE" cfg.carlos.properties.active.sha)" = "$(g "$POST" cfg.carlos.properties.active.sha)" ] \
    && [ "$ht_ok" = 1 ] && [ "$od_ok" = 1 ] && [ "$oa_ok" = 1 ] && [ "$lf_ok" = 1 ] && [ "$hu_ok" = 1 ] && [ "$rp_ok" = 1 ]; then
  # Same active settings apart from any sanctioned migration, different bytes:
  # a key was commented out and re-appended with its old value (see
  # deb-upgrade-baseline.sh).
  ok "cfg.carlos.properties layout changed but every active setting is preserved (health_tracker: '$ht_pre' -> '$ht_post'; OSCAR defaults:${od_changed:- none}; lab filter: $lf_changed; Help link: $hu_changed; reporting account: $rp_changed)"
elif [ -n "$lease_migrated_hash" ] && [ "$lease_migrated_hash" = "$active_post" ] \
    && [ "$(g "$POST" sentinel..report-lease-default-migrated)" = yes ] \
    && [ "$ht_ok" = 1 ] && [ "$od_ok" = 1 ] && [ "$oa_ok" = 1 ] && [ "$lf_ok" = 1 ] && [ "$hu_ok" = 1 ] && [ "$rp_ok" = 1 ]; then
  ok "cfg.carlos.properties adopted the packaged report lease timeout and preserved other active settings apart from sanctioned migrations"
else
  bad "cfg.carlos.properties.sha changed: $(g "$PRE" cfg.carlos.properties.sha) -> $(g "$POST" cfg.carlos.properties.sha) (health_tracker: '$ht_pre' -> '$ht_post'; OSCAR defaults changed:${od_changed:- none}; OAuth access changed:${oa_changed:- none}; lab filter: '$lf_pre' -> '$lf_post', sanctioned=$lf_ok; Help link: '$hu_pre' -> '$hu_post', sanctioned=$hu_ok; reporting account: '$rp_user_pre' -> '$rp_user_post', password digest $([ "$rp_pw_pre" = "$rp_pw_post" ] && echo kept || echo changed), sanctioned=$rp_ok)"
fi
# A package that ships the Query by Example grant list runs carlos-ctl db-users,
# which records the account: an install it leaves without one has Query by
# Example closed (it never falls back to the application account).
if [ "$(g "$POST" cfg.reportingGrantList 2>/dev/null || true)" = present ]; then
  if [ "$rp_user_post" = db_reporting_username=carlos_report ] && [ -n "$rp_pw_post" ] && [ "$rp_pw_post" != none ]; then
    ok "carlos.properties records the Query by Example reporting account"
  else
    bad "the package ships the Query by Example grant list but carlos.properties does not record carlos_report ('$rp_user_post')"
  fi
fi
# The OAuth access-mode reset is asserted when the PRE snapshot carries a
# single definition of either key that is not the stock default.
if [ "$oa_sentinel_pre" != yes ]; then
  oa_expected=0
  for pair in "${OAUTH_ACCESS_DEFAULTS[@]}"; do
    k=${pair%%'|'*}; new_line=${pair#*'|'}
    pre=$(g "$PRE" "cfg.oauthAccess.$k" 2>/dev/null || true)
    case "$pre" in
      ''|*';'*) continue ;;
    esac
    [ "$pre" = "$new_line" ] && continue
    oa_expected=1
    post=$(g "$POST" "cfg.oauthAccess.$k" 2>/dev/null || true)
    [ "$post" = "$new_line" ] && ok "the OAuth access setting $pre was reset to $new_line" || bad "$k was not reset: '$post'"
  done
  if [ "$oa_expected" = 1 ]; then
    [ "$(g "$POST" sentinel..oauth-access-defaults-migrated)" = yes ] && ok "OAuth access-defaults migration sentinel written" || bad "OAuth access-defaults migration sentinel missing after upgrade"
  fi
fi
if [ "$ht_pre" = health_tracker=false ] && [ "$ht_sentinel_pre" != yes ]; then
  [ "$ht_post" = health_tracker=true ] && ok "the old stock health_tracker=false was migrated to true" || bad "health_tracker was not migrated: '$ht_post'"
  [ "$(g "$POST" sentinel..health-tracker-default-migrated)" = yes ] && ok "health-tracker migration sentinel written" || bad "health-tracker migration sentinel missing after upgrade"
fi
# The lab filter rewrite is asserted when the PRE snapshot carries exactly the old stock line, as its plain
# line or as its parsed definition (a filter-looking line inside another value can hide it from the first),
# and the migration has not run yet.
# The sentinel is written whether or not the key has several logical definitions (the migration then
# leaves the file alone but is done); only the digest check needs the rewrite to have been owed: one
# definition, whose own span is the stock line (lf_owed), not a stock-looking line inside another value.
if { [ "$lf_pre" = "$LAB_FILTER_OLD_SHA" ] || [ "$lf_def" = "$LAB_FILTER_OLD_SHA" ]; } && [ "$lf_sentinel_pre" != yes ]; then
  if ! lf_counted; then
    bad "$lf_uncounted_msg"
  elif lf_owed "$LAB_FILTER_OLD_SHA"; then
    if lf_skel_fixed && lf_done && lf_around_kept; then
      ok "the old stock HL7_LAB_MEASUREMENT_FILTER was migrated to the skeleton's"
    elif lf_skel_fixed && lf_done; then
      bad "$lf_around_msg"
    else
      bad "HL7_LAB_MEASUREMENT_FILTER was not migrated: definition '$lf_def_post' (${lf_logical_post:-?} in POST), skeleton '$lf_skel'"
    fi
  fi
  [ "$(g "$POST" sentinel..lab-measurement-filter-migrated)" = yes ] && ok "lab-filter migration sentinel written" || bad "lab-filter migration sentinel missing after upgrade"
fi
# The whole-word rewrite (#6121) is asserted when the PRE snapshot carries exactly
# the #4613 stock line, the skeleton has moved on from it and it has not run yet.
if { [ "$lf_pre" = "$LAB_FILTER_WORDS_OLD_SHA" ] || [ "$lf_def" = "$LAB_FILTER_WORDS_OLD_SHA" ]; } \
    && [ "$lfw_sentinel_pre" != yes ] && lf_skel_words_fixed; then
  if ! lf_counted; then
    bad "$lf_uncounted_msg"
  elif lf_owed "$LAB_FILTER_WORDS_OLD_SHA"; then
    if lf_done && lf_around_kept; then
      ok "the #4613 stock HL7_LAB_MEASUREMENT_FILTER was migrated to the skeleton's whole-word line"
    elif lf_done; then
      bad "$lf_around_msg"
    else
      bad "HL7_LAB_MEASUREMENT_FILTER was not migrated from the #4613 line: definition '$lf_def_post' (${lf_logical_post:-?} in POST), skeleton '$lf_skel'"
    fi
  fi
  [ "$(g "$POST" sentinel..lab-measurement-filter-words-migrated)" = yes ] && ok "lab-filter whole-word migration sentinel written" || bad "lab-filter whole-word migration sentinel missing after upgrade"
fi
# The Help link rewrite is asserted when the PRE snapshot carries exactly the old
# stock line and the migration has not run yet.
if [ "$hu_pre" = "$HELP_URL_OLD" ] && [ "$hu_sentinel_pre" != yes ]; then
  [ "$hu_post" = "$HELP_URL_NEW" ] && ok "the old stock Help link was migrated to $HELP_URL_NEW" || bad "the Help link was not migrated: '$hu_post'"
  [ "$(g "$POST" sentinel..help-url-default-migrated)" = yes ] && ok "Help-link migration sentinel written" || bad "Help-link migration sentinel missing after upgrade"
fi
# Like the health_tracker check above, the migration is only asserted when the
# PRE snapshot carries at least one old stock line it should have rewritten.
if [ "$od_sentinel_pre" != yes ]; then
  od_expected=0
  for pair in "${OSCAR_DEFAULT_MIGRATIONS[@]}"; do
    old_line=${pair%%'|'*}; new_line=${pair#*'|'}; k=${old_line%%=*}
    if [ "$(g "$PRE" "cfg.oscarDefault.$k" 2>/dev/null || true)" = "$old_line" ]; then
      od_expected=1
      post=$(g "$POST" "cfg.oscarDefault.$k" 2>/dev/null || true)
      [ "$post" = "$new_line" ] && ok "the old stock $old_line was migrated to $new_line" || bad "$k was not migrated: '$post'"
    fi
  done
  if [ "$od_expected" = 1 ]; then
    [ "$(g "$POST" sentinel..oscar-feature-defaults-migrated)" = yes ] && ok "OSCAR feature-defaults migration sentinel written" || bad "OSCAR feature-defaults migration sentinel missing after upgrade"
  fi
fi
for k in rows.demographic rows.appointment rows.prescription rows.drugs rows.allergies rows.consultationRequests rows.casemgmt_note rows.preventions rows.hl7TextMessage rows.document rows.tickler; do [ "$(g "$PRE" $k)" = "$(g "$POST" $k)" ] && ok "$k preserved ($(g "$POST" $k))" || bad "$k changed: $(g "$PRE" $k) -> $(g "$POST" $k)"; done
# The document store may legitimately GROW on upgrade (a12 ships synthetic HRM
# fixture files); what must not happen is a stored document losing its file.
# Legacy HTML/link documents store their body in docxml rather than a file.
# Java String.trim() removes only U+0000..U+0020. Match those UTF-8 bytes in HEX
# so tabs/newlines and SQL modes cannot change the fallback eligibility check;
# return only the boolean, never the stored clinical HTML body.
if ! db_query "SELECT HEX(docfilename), CASE WHEN docxml IS NOT NULL AND HEX(docxml) NOT REGEXP '^(0[0-9A-F]|1[0-9A-F]|20)*$' THEN 1 ELSE 0 END FROM document" > "$DOC_LIST"; then
  echo 'ERROR: document inventory query failed; missing-file count is unknown.' >&2
  exit 2
fi
missing=$(python3 - "$DOC_DIR" "$DOC_LIST" "$(g "$POST" rows.document)" <<'PY'
from pathlib import Path
import sys
root = Path(sys.argv[1]).resolve()
missing = 0
entries = Path(sys.argv[2]).read_text().splitlines()
if len(entries) != int(sys.argv[3]):
    sys.exit('Document inventory row count changed since the snapshot')
for line in entries:
    try:
        encoded_name, inline = line.split('\t')
        if inline not in ('0', '1'):
            raise ValueError('Invalid inline-body flag')
        name = bytes.fromhex(encoded_name).decode('utf-8')
        candidate = (root / name).resolve()
        valid = bool(name) and candidate.is_relative_to(root) and (inline == '1' or candidate.is_file())
    except (ValueError, UnicodeError, OSError):
        valid = False
    missing += not valid
print(missing)
PY
) || { echo 'ERROR: document inventory validation failed.' >&2; exit 2; }
[ "$missing" = 0 ] && ok "every stored document has a file or inline HTML (store $(g "$PRE" docs.files) -> $(g "$POST" docs.files) files)" || bad "$missing document file(s) missing without an inline HTML fallback after upgrade"
echo "$(g "$POST" war.buildtag)" | grep -qF "$EXPECT_TAG" && ok "build tag carries the new version and deb stamp" || bad "build tag: $(g "$POST" war.buildtag)"
[ "$(g "$POST" http.front)" = 200 ] && ok "front door 200" || bad "front door $(g "$POST" http.front)"
if [ "$EXPECT_SPLIT" = 1 ]; then
  echo "== carlos-ctl split contract =="
  ctlv=$(g "$POST" pkg.carlos-ctl)
  [ -n "$ctlv" ] && ok "carlos-ctl installed ($ctlv)" || bad "carlos-ctl is not installed"
  [ -z "$EXPECT_CTL" ] || { [ "$ctlv" = "$EXPECT_CTL" ] && ok "carlos-ctl is the expected $EXPECT_CTL" || bad "carlos-ctl is $ctlv, expected $EXPECT_CTL"; }
  for f in /usr/sbin/carlos-ctl /usr/sbin/carlosctl /usr/share/man/man8/carlos-ctl.8.gz /usr/share/man/man8/carlosctl.8.gz; do
    owner=$(dpkg -S "$f" 2>/dev/null | cut -d: -f1 | sort -u | tr '\n' ' ' | sed 's/ $//')
    [ "$owner" = carlos-ctl ] && ok "$f belongs to carlos-ctl" || bad "$f belongs to '${owner:-nobody}'"
  done
  [ "$(readlink -f /usr/sbin/carlos-ctl)" = /usr/lib/carlos-ctl/carlos-ctl ] && ok "/usr/sbin/carlos-ctl resolves into /usr/lib/carlos-ctl" || bad "/usr/sbin/carlos-ctl resolves to $(readlink -f /usr/sbin/carlos-ctl)"
  [ -f /usr/lib/carlos-ctl/carlos_ctl/cli.py ] && ok "the CLI package is under /usr/lib/carlos-ctl" || bad "/usr/lib/carlos-ctl/carlos_ctl/cli.py missing"
  [ ! -e /usr/lib/carlos-emr/carlos_ctl ] && [ ! -e /usr/lib/carlos-emr/carlos-ctl ] && ok "nothing of the pre-split CLI copy remains under /usr/lib/carlos-emr" || bad "pre-split CLI copy still present: $(ls -d /usr/lib/carlos-emr/carlos_ctl /usr/lib/carlos-emr/carlos-ctl 2>/dev/null | tr '\n' ' ')"
  [ ! -e /usr/lib/carlos-emr/carlos_ctl/__pycache__ ] && ok "no orphaned bytecode cache under /usr/lib/carlos-emr" || bad "orphaned /usr/lib/carlos-emr/carlos_ctl/__pycache__"
  if python3 "$HERE/ci/installed_o19_manifests.py" /usr/share/carlos-emr/o19-manifest; then
    ok "OSCAR 19 manifests match the shipped CLI contract"
  else
    bad "installed OSCAR 19 manifest kinds or formats differ from the shipped CLI contract"
  fi
  grep -qFx "  carlos-emr $(g "$POST" pkg.carlos-emr)" "$CHECK_LOG" && ok "check names the carlos-emr version" || bad "check does not name carlos-emr $(g "$POST" pkg.carlos-emr)"
  grep -qFx "  carlos-ctl $ctlv" "$CHECK_LOG" && ok "check names the carlos-ctl version" || bad "check does not name carlos-ctl $ctlv"
  grep -q '^ExecStart=/usr/lib/carlos-emr/carlos-emr-properties-keeper -- /usr/sbin/carlos-ctl finish-install --boot$' /usr/lib/systemd/system/carlos-emr-provision.service 2>/dev/null && [ -x /usr/lib/carlos-emr/carlos-emr-properties-keeper ] && ok "carlos-emr-provision.service starts /usr/sbin/carlos-ctl through the properties keeper" || bad "carlos-emr-provision.service ExecStart: $(grep ^ExecStart= /usr/lib/systemd/system/carlos-emr-provision.service 2>/dev/null)"
  [ -x /usr/lib/carlos-ctl/carlos-ctl ] && grep -q '^export PYTHONDONTWRITEBYTECODE=1' /usr/lib/carlos-ctl/carlos-ctl && ok "the shim disables bytecode" || bad "the shim does not set PYTHONDONTWRITEBYTECODE"
  [ ! -d /usr/lib/carlos-ctl/carlos_ctl/__pycache__ ] && ok "check left no bytecode under /usr/lib/carlos-ctl" || bad "check wrote /usr/lib/carlos-ctl/carlos_ctl/__pycache__"
fi
echo "NOTE consultServices.active $(g "$PRE" consultServices.active) -> $(g "$POST" consultServices.active); prescription sig ids $(g "$PRE" prescription.sigIds) -> $(g "$POST" prescription.sigIds) (demo-data is skipped on an already-loaded install, so data-seed fixes reach fresh installs only)"
echo "== $pass passed, $fail failed =="
[ "$fail" = 0 ]
