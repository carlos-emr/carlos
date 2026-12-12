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
# deb-upgrade-baseline.sh — a stable key=value snapshot of a packaged CARLOS
# install, diffable before and after a package upgrade. Run as root on the host
# (MariaDB root over the unix socket). Pair with deb-upgrade-verify.sh:
#
#   ./scripts/deb-upgrade-baseline.sh > /root/baseline-before.txt
#   apt-get install ./carlos-emr_<new>.deb ...          # the upgrade
#   PRE=/root/baseline-before.txt ./scripts/deb-upgrade-verify.sh
#
# DB_NAME and ADMIN_USER default to carlos/carlosdoc; MYSQL_SOCKET is optional.
# Output format 2 uses digests of credential fields, never an authentication hash
# or a PIN prefix. Capture pre/post with the same script version (umask 077).
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
source "$HERE/lib/deb-upgrade-common.sh"
emit() { printf '%s=%s\n' "$1" "$2"; }
query() {
    local value
    value=$(db_query "$2") || return 1
    emit "$1" "${value//$'\n'/,}"
}
file_hash() {
    local value
    value=$(sha256sum < "$2") || return 1
    emit "$1" "${value:0:16}"
}
# Remove only exact mandatory-cutover entries for preservation hashes.
# Original AbandonOldChart lines and every prior comment/byte remain in the
# comparison; this does not broadly exempt that key from configuration checks.
properties_without_cutover() {
    python3 - "$CARLOS_ETC_DIR/carlos.properties" "${1:-content}" "${@:2}" 3<&0 <<'PYCUTOVER'
import json
import pathlib
import re
import sys

mode = sys.argv[2]
if mode == "active":
    with open(3, "rb") as filtered:
        content = filtered.read()
else:
    content = pathlib.Path(sys.argv[1]).read_bytes()
entry = (b"\n\n# Mandatory modern-chart cutover; retain this on rollback (#4793).\n"
         b"AbandonOldChart=true\n")
# Keep this exact block in step with debian/assets/disable-legacy-chart-filters.py.
chart_defaults = (b"\n\n# Clinical access defaults set by the CARLOS upgrade\n"
                  b"program=off\nFILTER_ON_FACILITY=false\n")
if mode in ("status", "active", "chart-defaults"):
    # Parse Java properties, including escape sequences and continued lines.
    def unescape(value):
        result = []
        index = 0
        while index < len(value):
            char = value[index]
            index += 1
            if char == '\\':
                if index == len(value):
                    break
                char = value[index]
                index += 1
                if char == 'u':
                    digits = value[index:index + 4]
                    if not re.fullmatch('[0-9a-fA-F]{4}', digits):
                        raise ValueError('Malformed Java properties unicode escape')
                    char = chr(int(digits, 16))
                    index += 4
                else:
                    char = {'t': '\t', 'n': '\n', 'r': '\r', 'f': '\f'}.get(char, char)
            result.append(char)
        return ''.join(result)

    def logical_lines():
        logical = ''
        continued = False
        for physical in re.split(r'\r\n|\r|\n', content.decode('iso-8859-1')):
            part = physical.lstrip(' \t\f')
            if not continued and (not part or part.startswith(('#', '!'))):
                continue
            logical += part
            trailing = len(logical) - len(logical.rstrip('\\'))
            if trailing % 2:
                logical = logical[:-1]
                continued = True
                continue
            yield logical
            logical = ''
            continued = False
        if continued:
            yield logical

    effective = None
    active = {}
    migrated = set(sys.argv[3:])
    for line in logical_lines():
        end = 0
        escaped = False
        while end < len(line):
            char = line[end]
            if not escaped and char in '=:\t\f ':
                break
            escaped = char == '\\' and not escaped
            end += 1
        value = end
        while value < len(line) and line[value] in ' \t\f':
            value += 1
        if value < len(line) and line[value] in '=:':
            value += 1
        while value < len(line) and line[value] in ' \t\f':
            value += 1
        key, decoded = unescape(line[:end]), unescape(line[value:])
        if mode == "active":
            if key in migrated and line.startswith(f"{key}="):
                continue
            if re.match(r'^db_reporting_(username|password)[ \t]*[=:]', line):
                continue
            active.setdefault(key, []).append(decoded)
        elif mode == "chart-defaults" and key in ("program", "FILTER_ON_FACILITY"):
            active[key] = decoded
        elif key == 'AbandonOldChart':
            effective = decoded
    if mode == "active":
        print(json.dumps(active, sort_keys=True, ensure_ascii=True))
    elif mode == "chart-defaults":
        effective_defaults = active == {"program": "off", "FILTER_ON_FACILITY": "false"}
        print(f"{content.count(chart_defaults)}:{'off' if effective_defaults else 'other'}")
    else:
        # Idempotent cutover leaves an effective true even if settings follow it (#5763).
        print('ready' if effective is not None and effective.lower() == 'true' else 'absent')
else:
    # A later init-config can append settings after an earlier cutover entry.
    # Exempt those exact historical migration entries too, never arbitrary flags.
    sys.stdout.buffer.write(content.replace(entry, b"").replace(chart_defaults, b""))
PYCUTOVER
}
admin_count=$(db_query "SELECT COUNT(*) FROM security WHERE user_name=$ADMIN_SQL")
[[ $admin_count == 1 ]] || { echo 'ERROR: expected exactly one selected administrator row.' >&2; exit 1; }
emit baseline.format 2
for entry in 'carlos-emr:carlos-emr' 'drugref:carlos-emr-drugref' 'renderer:carlos-emr-eform-renderer' 'carlos-ctl:carlos-ctl'; do
    package=${entry#*:}
    if ! value=$(dpkg-query -W -f='${Version}' "$package" 2>/dev/null); then
        # carlos-ctl predates its own package on old installs; the renderer
        # (or its empty transitional successor) is absent on any install that
        # never had a 2026.08.0-alpha17-or-earlier release.
        [[ $package == carlos-ctl || $package == carlos-emr-eform-renderer ]] || exit 1
        value=''
    fi
    emit "pkg.${entry%%:*}" "$value"
done
value=$(dpkg -S /usr/sbin/carlos-ctl | cut -d: -f1); emit ctl.owner "$value"
value=$(systemctl is-active carlos-emr) || [[ -n $value ]]; emit service.active "$value"
value=$(systemctl show carlos-emr -p NRestarts --value); emit service.nrestarts "$value"
query flyway.count 'SELECT COUNT(*) FROM flyway_schema_history WHERE success=1'
query flyway.versions 'SELECT version FROM flyway_schema_history WHERE success=1 ORDER BY installed_rank'
query flyway.failed 'SELECT COUNT(*) FROM flyway_schema_history WHERE success=0'
for t in demographic appointment prescription drugs allergies consultationRequests casemgmt_note preventions hl7TextMessage document tickler; do
    query "rows.$t" "SELECT COUNT(*) FROM $t"
done
query admin.hash "SELECT SHA2(CONCAT('password:',IFNULL(password,'<NULL>')),256) FROM security WHERE user_name=$ADMIN_SQL"
query admin.forceReset "SELECT forcePasswordReset FROM security WHERE user_name=$ADMIN_SQL"
query admin.pin "SELECT SHA2(CONCAT('pin:',IFNULL(pin,'<NULL>')),256) FROM security WHERE user_name=$ADMIN_SQL"
query consultServices.active "SELECT COUNT(*) FROM consultationServices WHERE active='1'"
query prescription.sigIds 'SELECT CONCAT(IFNULL(digital_signature_id,"NULL"),":",COUNT(*)) FROM prescription GROUP BY digital_signature_id ORDER BY digital_signature_id'
query consultReq.nullStatus 'SELECT COUNT(*) FROM consultationRequests WHERE status IS NULL'
for f in carlos-emr.env carlos.properties backup.env; do file_hash "cfg.$f.sha" "$CARLOS_ETC_DIR/$f"; done
value=$(cat "$CARLOS_ETC_DIR/tls/mode"); emit cfg.tls.mode "$value"
file_hash cfg.tls.cert.sha "$CARLOS_ETC_DIR/tls/fullchain.pem"
for mapping in 'province:CARLOS_PROVINCE' 'tz:CARLOS_TZ' 'dbname:CARLOS_DB_NAME'; do
    value=$(sed -n "s/^${mapping#*:}=//p" "$CARLOS_ETC_DIR/carlos-emr.env" | tr -d '"')
    [[ -n $value ]] || { echo "ERROR: missing ${mapping#*:} in packaged environment." >&2; exit 1; }
    emit "cfg.${mapping%%:*}" "$value"
done
value=$(grep -E '^consultation_signature_enabled=' "$CARLOS_ETC_DIR/carlos.properties" || true); emit cfg.consultSig "$value"
value=$(grep -E '^rx_fax_enabled=' "$CARLOS_ETC_DIR/carlos.properties" || true); emit cfg.rxFax "$value"
# The carlos-emr postinst rewrites health_tracker=false -> true once on upgrade,
# and the OSCAR_DEFAULT_MIGRATIONS keys (old stock line -> OSCAR installer
# value) once on upgrade, so deb-upgrade-verify.sh needs each value and a hash
# of everything else in the file to tell those sanctioned rewrites apart from
# any other change. Keep this list in step with the OSCAR_DEFAULTS block in
# debian/carlos-emr.postinst.
OSCAR_DEFAULT_MIGRATIONS=(new_flowsheet_enabled workflow_enhance rx_fax_enabled eform_signature_enabled
    eform_generator_indivica_signature_enabled eform_generator_indivica_print_enabled
    eform_generator_indivica_fax_enabled tickler_edit_enabled consultation_dynamic_labelling_enabled
    onare_labreqver lab_req_include_chartno use_lab_clientreference ALLOW_UPDATE_DOCUMENT_CONTENT
    displayNotesOnScheduleScreen displayAlertsOnScheduleScreen DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM)
value=$(grep -E '^health_tracker=' "$CARLOS_ETC_DIR/carlos.properties" || true); emit cfg.healthTracker "$value"
# The postinst also resets the two OAuth access-mode keys to their stock
# default once (.oauth-access-defaults-migrated), whatever they were set to.
# Keep in step with OAUTH_ACCESS_DEFAULTS in deb-upgrade-verify.sh.
OAUTH_ACCESS_MIGRATIONS=(oauth.scope.enforcement.enabled oauth.scope.legacy.access)
# The postinst also rewrites the old stock HL7_LAB_MEASUREMENT_FILTER line to
# the one the package's skeleton carries, once (.lab-measurement-filter-migrated,
# #4613), and then the #4613 stock line to it, once
# (.lab-measurement-filter-words-migrated, #6121). The line is long and full of ';' and '%', so the snapshot carries
# digests instead of the value: of the key's definition lines in the /etc file,
# and of the skeleton's line (empty when there is no skeleton). A definition is
# taken in java.util.Properties syntax (indented, or with a whitespace separator),
# as the postinst counts it, so an override written that way cannot change
# unseen. Keep in step with LAB_FILTER_OLD_SHA in deb-upgrade-verify.sh.
value=$({ grep -E '^[[:space:]]*HL7_LAB_MEASUREMENT_FILTER([[:space:]=:]|$)' "$CARLOS_ETC_DIR/carlos.properties" || true; } | sha256sum) || exit 1
emit cfg.labFilter.sha "${value:0:16}"
# How many LOGICAL definitions of the key the file has, as java.util.Properties reads it and as the
# postinst's rewrite counts it: continuation lines are joined and the key's escapes are decoded
# (HL7_LAB_MEASUREMENT\_FILTER and HL7_LAB_\u004dEASUREMENT_FILTER are the same key). The digest above
# sees only the plain spelling, so on its own it can mistake the stock physical line for the
# effective definition when a later, differently spelled one overrides it; the rewrite then rightly
# leaves the file alone. The verifier expects the rewrite only when this is 1 (or absent: an older
# snapshot). A test holds this parser to the postinst's (debian/assets/tests/test_lab_filter_logical_count.py).
# cfg.labFilter.effective.sha is the digest of the physical span (its line or continued lines) of the LAST
# definition, the one java.util.Properties keeps; with a single definition it is the span the rewrite compares
# with the stock line, so a stock-looking line that is really part of another property's continued value is
# not taken for the definition. A newline is added at the end of the file, as the stock digests carry one;
# "none" when the key is not defined. cfg.labFilter.outside.sha digests the physical lines that would define the
# key if they began a logical line but continue another property's value (Java reads them as part of that value):
# the digest of nothing when there are none, so the verifier can check them apart from the definition.
value=$(python3 - "$CARLOS_ETC_DIR/carlos.properties" <<'PY' || true
import hashlib
import re
import sys

configuration_key = "HL7_LAB_MEASUREMENT_FILTER"
property_key = re.compile(rb"^((?:\\.|[^\\ \t\f=:])*)(?:[ \t\f=:]|$)")
key_escape = re.compile(r"\\u([0-9a-fA-F]{4})|\\(.)")

def decode_key_escape(match):
    if match[1] is not None:
        return chr(int(match[1], 16))
    return {"t": "\t", "n": "\n", "r": "\r", "f": "\f"}.get(match[2], match[2])

def is_filter_definition(logical):
    key = property_key.match(logical)
    return key is not None and key_escape.sub(
        decode_key_escape, key[1].decode("latin-1")
    ) == configuration_key

def filter_definitions(content):
    start = None
    parts = []
    for physical in re.finditer(rb"[^\r\n]*(?:\r\n|\r|\n|$)", content):
        if not physical[0]:
            break
        line = physical[0].rstrip(b"\r\n").lstrip(b" \t\f")
        if start is None:
            if not line or line.startswith((b"#", b"!")):
                continue
            start = physical.start()
        if (len(line) - len(line.rstrip(b"\\"))) % 2:
            parts.append(line[:-1])
            continue
        logical = b"".join([*parts, line])
        if is_filter_definition(logical):
            yield start, physical.end(), logical
        start = None
        parts.clear()
    if start is not None:
        logical = b"".join(parts)
        if is_filter_definition(logical):
            yield start, len(content), logical

def hidden_definitions(content):
    """Physical lines that would define the key if they began a logical line, but continue another property's value."""
    start = None
    parts = []
    hidden = []
    for physical in re.finditer(rb"[^\r\n]*(?:\r\n|\r|\n|$)", content):
        if not physical[0]:
            break
        line = physical[0].rstrip(b"\r\n").lstrip(b" \t\f")
        continued = (len(line) - len(line.rstrip(b"\\"))) % 2
        if start is None:
            if not line or line.startswith((b"#", b"!")):
                continue
            start = physical.start()
        elif is_filter_definition(line[:-1] if continued else line):
            hidden.append(physical[0].rstrip(b"\r\n") + b"\n")
        if continued:
            parts.append(line[:-1])
            continue
        if not is_filter_definition(b"".join([*parts, line])):
            yield from hidden
        start = None
        parts.clear()
        hidden = []
    if start is not None and not is_filter_definition(b"".join(parts)):
        yield from hidden

try:
    with open(sys.argv[1], "rb") as handle:
        content = handle.read()
except OSError:
    content = b""
definitions = list(filter_definitions(content))
effective = "none"
if definitions:
    start, end, _ = definitions[-1]
    span = content[start:end]
    effective = hashlib.sha256(span if span.endswith(b"\n") else span + b"\n").hexdigest()[:16]
outside = hashlib.sha256(b"".join(hidden_definitions(content))).hexdigest()[:16]
print(len(definitions), effective, outside)
PY
)
lf_count=''; lf_effective=''; lf_outside=''
read -r lf_count lf_effective lf_outside <<<"$value" || true
emit cfg.labFilter.logical "${lf_count:-unknown}"
emit cfg.labFilter.effective.sha "${lf_effective:-unknown}"
emit cfg.labFilter.outside.sha "${lf_outside:-unknown}"
value=''
if [[ -r $CARLOS_SHARE_DIR/skel/carlos.properties ]]; then
    value=$({ grep -E '^HL7_LAB_MEASUREMENT_FILTER=' "$CARLOS_SHARE_DIR/skel/carlos.properties" || true; } | sha256sum) || exit 1
    value=${value:0:16}
fi
emit cfg.labFilter.skel.sha "$value"
# The postinst also rewrites the old stock Help link, resource_base_url, to the
# one the package's skeleton carries, once (.help-url-default-migrated). Keep in
# step with HELP_URL_OLD / HELP_URL_NEW in deb-upgrade-verify.sh. A key the
# operator redefined appears more than once; join the lines (percent-encoding
# '%' and ';' first, as for the OSCAR defaults below) so the snapshot stays one
# record, and take a definition in java.util.Properties syntax as the postinst
# counts it.
value=$({ grep -E '^[[:space:]]*resource_base_url([[:space:]=:]|$)' "$CARLOS_ETC_DIR/carlos.properties" || true; } | sed 's/%/%25/g; s/;/%3B/g' | paste -sd';' -) || exit 1
emit cfg.helpUrl "$value"
migrated_keys_re="^(health_tracker|HL7_LAB_MEASUREMENT_FILTER|resource_base_url$(printf '|%s' "${OSCAR_DEFAULT_MIGRATIONS[@]}" "${OAUTH_ACCESS_MIGRATIONS[@]}" | sed 's/\./\\./g'))="
for k in "${OSCAR_DEFAULT_MIGRATIONS[@]}"; do
    # A key the operator redefined appears more than once; join the lines so
    # the snapshot stays one record per key. Percent-encode '%' and ';' first
    # so one line containing ';' can never read the same as two joined lines.
    value=$(grep -E "^$k=" "$CARLOS_ETC_DIR/carlos.properties" | sed 's/%/%25/g; s/;/%3B/g' | paste -sd';' - || true); emit "cfg.oscarDefault.$k" "$value"
done
for k in "${OAUTH_ACCESS_MIGRATIONS[@]}"; do
    value=$(grep -F "$k=" "$CARLOS_ETC_DIR/carlos.properties" | grep -E "^$(printf '%s' "$k" | sed 's/\./\\./g')=" | sed 's/%/%25/g; s/;/%3B/g' | paste -sd';' - || true); emit "cfg.oauthAccess.$k" "$value"
done
# The Query by Example reporting account (#3372): carlos-ctl db-users appends
# db_reporting_username/db_reporting_password on the first upgrade whose package
# ships the grant list. The verifier checks the two keys one by one, so they are
# left out of both digests; the password only ever leaves this file as a digest.
reporting_keys_re='^[[:space:]]*db_reporting_(username|password)[[:space:]]*[=:]'
value=$({ grep -E '^[[:space:]]*db_reporting_username[[:space:]]*[=:]' "$CARLOS_ETC_DIR/carlos.properties" || true; } \
    | sed -E 's/^[[:space:]]*([^=:[:space:]]+)[[:space:]]*[=:][[:space:]]*/\1=/; s/[[:space:]]+$//; s/%/%25/g; s/;/%3B/g' | paste -sd';' -)
emit cfg.reportingUser "$value"
value=$({ grep -E '^[[:space:]]*db_reporting_password[[:space:]]*[=:]' "$CARLOS_ETC_DIR/carlos.properties" || true; } \
    | sed -E 's/^[^=:]*[=:][[:space:]]*//; s/[[:space:]]+$//')
if [ -z "$value" ]; then
    emit cfg.reportingPassword none
else
    value=$(printf '%s' "$value" | sha256sum); emit cfg.reportingPassword "${value:0:16}"
fi
emit cfg.reportingGrantList "$([ -r "$CARLOS_SHARE_DIR/webapp/carlos/WEB-INF/classes/db/reporting/carlos_report_grants.sql" ] && echo present || echo absent)"
value=$(properties_without_cutover status); emit cfg.modernChartCutover "$value"
value=$(properties_without_cutover chart-defaults); emit cfg.chartFilterDefaults "$value"
value=$(properties_without_cutover | sha256sum) || exit 1
emit cfg.carlos.properties.withoutCutover.sha "${value:0:16}"
value=$(properties_without_cutover | grep -vE "$migrated_keys_re" | { grep -vE "$reporting_keys_re" || true; } | sha256sum) || exit 1
emit cfg.carlos.properties.otherKeys.sha "${value:0:16}"
# Fingerprint the active settings, independent of layout. Keep definitions of the
# same decoded key in file order because Java Properties uses the last definition.
# carlos-ctl's prop_comment/prop_set
# can move a key without changing it -- e.g. an alpha13 renderer's postrm runs
# init-config with no browser present (commenting the renderer keys out) and
# the new carlos-emr's init-config then re-appends them with the same values --
# and deb-upgrade-verify.sh must not mistake that for a changed setting. The
# sanctioned one-time migrations are left out here too; the verifier checks
# those keys one by one.
active_properties_hash() {
    properties_without_cutover active health_tracker HL7_LAB_MEASUREMENT_FILTER resource_base_url \
        "${OSCAR_DEFAULT_MIGRATIONS[@]}" "${OAUTH_ACCESS_MIGRATIONS[@]}" | sha256sum
}
value=$(properties_without_cutover | active_properties_hash) || exit 1
emit cfg.carlos.properties.active.sha "${value:0:16}"
# Also fingerprint the exact edit the one-time report lease migration may make.
# Custom values stay in the ordinary preservation hashes.
stock_lease='^[[:blank:]]*db_remove_abandoned_timeout([[:blank:]]*[=:][[:blank:]]*|[[:blank:]]+)15[[:space:]]*$'
if [[ ! -e $CARLOS_STATE_DIR/.report-lease-default-migrated ]] \
    && [[ $(LC_ALL=C grep -Ec "$stock_lease" "$CARLOS_ETC_DIR/carlos.properties" || true) == 1 ]]; then
    value=$(properties_without_cutover | LC_ALL=C sed -E "/$stock_lease/d" | active_properties_hash) || exit 1
    emit cfg.carlos.properties.afterLeaseMigration.sha "${value:0:16}"
fi
emit cfg.initialAdminTxt "$([ -e "$CARLOS_ETC_DIR/initial-admin.txt" ] && echo present || echo absent)"
for s in .legacy-chart-filters-disabled .report-lease-default-migrated .consult-signature-default-migrated .health-tracker-default-migrated .oscar-feature-defaults-migrated .oauth-access-defaults-migrated .lab-measurement-filter-migrated .lab-measurement-filter-words-migrated .help-url-default-migrated .db-name-default-migrated .first-configure-pending .seed-credential-live; do
    emit "sentinel.$s" "$([ -e "$CARLOS_STATE_DIR/$s" ] && echo yes || echo no)"
done
emit docs.store ok
value=$(find "$DOC_DIR" -type f | wc -l); emit docs.files "$value"
value=$(grep -E '^build\.(version|job|number)=' "$CARLOS_SHARE_DIR/webapp/carlos/WEB-INF/classes/carlos-build.properties" | tr '\n' ' '); emit war.buildtag "$value"
value=$(curl -sk --max-time 10 -o /dev/null -w '%{http_code}' "$FRONT_URL"); emit http.front "$value"
