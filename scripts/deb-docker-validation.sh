#!/bin/bash
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
# Modifications by CARLOS Contributors, 2026.
#
# This software is published under the GNU Affero General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU Affero General Public License
# as published by the Free Software Foundation; either version 3
# of the License, or (at your option) any later version.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
#
# deb-docker-validation.sh -- the Docker variant of
# docs/ui-tests/deb-install-validation.md, as one command. It installs the
# CARLOS .debs into a disposable Ubuntu 26.04 systemd container, stages the
# runbook's fixtures, performs the mandatory first-login reset, writes the
# suite environment, and runs the Playwright suite and the server-log audit
# inside the container (database-backed checks need the MariaDB unix socket).
#
# WHY A CONTAINER NEEDS CARE. The packages need systemd as PID 1, and the
# systemd in Ubuntu 26.04 no longer boots on a cgroup-v1 hierarchy. On a
# hybrid host (cgroup v1 controllers plus a cgroup2 mount at
# /sys/fs/cgroup/unified) the unified hierarchy is bound over /sys/fs/cgroup;
# a pure cgroup-v2 host needs nothing; a pure v1 host is refused. The image's
# /usr/sbin/policy-rc.d is removed, or the maintainer scripts cannot start
# MariaDB and nginx and the install stops half-provisioned.
#
# WHY HOST NETWORKING. nginx redirects to https://$host$request_uri without a
# port, so the front door must really be on :443; and an apt/npm proxy that
# listens on the host loopback is only reachable from the host's namespace.
# The container therefore binds 80, 443, 3306, 18080 and 9515 on THIS host,
# so one validation container runs at a time (validate provinces in turn).
#
# DISPOSABLE HOSTS ONLY. The container is --privileged, uses host networking,
# loads publicly-known demonstration data and known credentials. The script
# refuses to run unless CARLOS_DISPOSABLE_HOST=true.
#
# Usage:
#   CARLOS_DISPOSABLE_HOST=true DEBS_DIR=/path/to/debs scripts/deb-docker-validation.sh up
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh suite --tier smoke
#   CARLOS_DISPOSABLE_HOST=true DEBS_DIR=/path/to/new/debs scripts/deb-docker-validation.sh upgrade 2026.08.0-beta2
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh audit
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh profile legacy-teleplan
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh suite --profile legacy-teleplan
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh profile default
#   CARLOS_DISPOSABLE_HOST=true scripts/deb-docker-validation.sh down
#
# Commands:
#   up            build the image, start the container, install the debs,
#                 require `carlos-ctl check` to pass, stage the fixtures,
#                 perform the first-login reset and write /root/suite-env.sh
#   suite [ARGS]  run strict, residue-audited qualification in the container
#                 through the installed-error fault adapter (two extra restarts
#                 and a temporary web.xml change); default: --tier smoke.
#                 Adds --strict-release --residue-audit; --skip/--dry-run are
#                 refused, and SKIP/known-fail/unexpected-pass fail the run.
#                 Uses the installed province unless ARGS name one; copies
#                 JUnit to LOG_DIR. Checks NRestarts except for managed profiles.
#                 Start ARGS with --expect-all to require one passing JUnit
#                 case for every --only on the installed province.
#                 For diagnostics, invoke run-playwright-suite.js directly.
#   audit [ARGS]  run scripts/deb-server-log-audit.sh ARGS in the container
#   upgrade TAG   install the published TAG package set in a fresh container,
#                 retain UI-created clinical canaries through the local package
#                 upgrade, verify PRE/POST, then run smoke and read-only core
#   profile NAME  switch the install to a configuration some checks need and
#                 restart it: legacy-teleplan (BC, NEW_BC_TELEPLAN=no, for
#                 `suite --profile legacy-teleplan`) or default (put back the
#                 setting the profile replaced)
#   shell         interactive shell in the container
#   down          remove the container (the image is kept)
#   print-preseed print the debconf preseed this run would use
#   print-suite-province  print the --province the suite would filter on
#   print-profile-edit NAME  print the carlos.properties edit `profile NAME` makes
#                 (shell text that edits the file named by $P)
#   cgroup-mode   print how the host's cgroup hierarchy would be mounted
#
# Environment:
#   DEBS_DIR            directory holding carlos-emr_*_amd64.deb,
#                       carlos-emr-drugref_*_all.deb, carlos-ctl_*_all.deb,
#                       and the release's ModSecurity backport pair, if shipped
#   CARLOS_PROVINCE     on | bc | other (default on)
#   INSTALL_DEMO_DATA   true | false (default true; the suite needs it)
#   RESET_PASSWORD      password installed by the first-login reset
#                       (default Carlos2026!Verify)
#   CONTAINER           container name (default carlos-deb-validation)
#   IMAGE               image tag (default carlos-deb-validation:26.04)
#   BASE_IMAGE          default ubuntu:26.04
#   PLAYWRIGHT_VERSION  default 1.61.1 (runbook section 5; do not run
#                       `playwright install`: the package ships Chromium)
#   AXE_CORE_VERSION    default 4.14.0 (accessibility-smoke prerequisite)
#   BUILD_PROXY         optional http(s) proxy URL for apt and npm while
#                       building the image and installing packages
#   BUILD_CA_BUNDLE     optional PEM bundle to trust for that proxy
#   APT_FORCE_HTTPS     true rewrites the image's apt sources to https://
#                       (for an egress proxy that only tunnels CONNECT)
#   CONTAINER_NETWORK   host (default) or bridge; bridge publishes no host ports
#   CONTAINER_CPUS      optional --cpus limit for the container (on a host that
#                       also builds, so the browser checks are not starved)
#   LOG_DIR             host directory for logs and reports
#                       (default target/deb-docker-validation, git-ignored)
#   CGROUP_ROOT         override /sys/fs/cgroup (tests only)
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CARLOS_PROVINCE="${CARLOS_PROVINCE:-on}"
INSTALL_DEMO_DATA="${INSTALL_DEMO_DATA:-true}"
RESET_PASSWORD="${RESET_PASSWORD:-Carlos2026!Verify}"
CONTAINER="${CONTAINER:-carlos-deb-validation}"
IMAGE="${IMAGE:-carlos-deb-validation:26.04}"
BASE_IMAGE="${BASE_IMAGE:-ubuntu:26.04}"
PLAYWRIGHT_VERSION="${PLAYWRIGHT_VERSION:-1.61.1}"
# Match the repository's exact dependency; a floating install changes the audit rules.
AXE_CORE_VERSION="4.14.0"
ENTITIES_VERSION="4.5.0"
PNGJS_VERSION="7.0.0"
BUILD_PROXY="${BUILD_PROXY:-}"
BUILD_CA_BUNDLE="${BUILD_CA_BUNDLE:-}"
APT_FORCE_HTTPS="${APT_FORCE_HTTPS:-false}"
CONTAINER_CPUS="${CONTAINER_CPUS:-}"
CONTAINER_NETWORK="${CONTAINER_NETWORK:-host}"
LOG_DIR="${LOG_DIR:-$REPO_ROOT/target/deb-docker-validation}"
CGROUP_ROOT="${CGROUP_ROOT:-/sys/fs/cgroup}"

die() { echo "deb-docker-validation: $*" >&2; exit 1; }
say() { echo "deb-docker-validation: $*"; }

usage() { sed -n '/^# Usage:/,/^set -euo pipefail/p' "${BASH_SOURCE[0]}" | sed '$d; s/^# \{0,1\}//'; }

case "$CARLOS_PROVINCE" in
  on|bc|other) ;;
  *) die "CARLOS_PROVINCE must be on, bc or other (got '$CARLOS_PROVINCE')" ;;
esac
case "$INSTALL_DEMO_DATA" in
  true|false) ;;
  *) die "INSTALL_DEMO_DATA must be true or false" ;;
esac
case "$CONTAINER_NETWORK" in
  host|bridge) ;;
  *) die "CONTAINER_NETWORK must be host or bridge" ;;
esac
# Both values are written into shell text that runs as root in the container
# (and RESET_PASSWORD into /root/suite-env.sh), so refuse anything that quoting
# could not carry through unchanged.
case "$RESET_PASSWORD" in
  *"'"*|*'"'*|*'$'*|*'`'*|*'\'*|'') die "RESET_PASSWORD must not be empty or contain quotes, \$, backticks or backslashes" ;;
esac
[ -z "$BUILD_PROXY" ] || [[ "$BUILD_PROXY" =~ ^https?://[A-Za-z0-9._:-]+/?$ ]] \
  || die "BUILD_PROXY must be a plain http(s)://host:port URL"
if [ "$CONTAINER_NETWORK" = bridge ] && [[ "${BUILD_PROXY,,}" =~ ^https?://(localhost|127\.[0-9.]+)(:|/|$) ]]; then
  die "Bridge containers need a BUILD_PROXY address reachable from the container; host loopback is not reachable"
fi

# The debconf answers of runbook section 3. reset-seed-admin stays true: the
# validation must prove a fresh install replaces the published seed credential
# and forces the first-login reset, which `up` then performs once.
preseed() {
  cat <<EOF
carlos-emr carlos-emr/server-name string localhost
carlos-emr carlos-emr/bind-ip string 0.0.0.0
carlos-emr carlos-emr/province select ${CARLOS_PROVINCE}
carlos-emr carlos-emr/tls-mode select selfsigned
carlos-emr carlos-emr/acme-email string
carlos-emr carlos-emr/java-heap string 2g
carlos-emr carlos-emr/reset-seed-admin boolean true
carlos-emr carlos-emr/install-demo-data boolean ${INSTALL_DEMO_DATA}
EOF
}

# Prints "v2", "hybrid" or "v1". Only the first two can boot systemd >= 256.
cgroup_mode() {
  if [ -e "$CGROUP_ROOT/cgroup.controllers" ]; then
    echo v2
  elif [ -e "$CGROUP_ROOT/unified/cgroup.controllers" ]; then
    echo hybrid
  else
    echo v1
  fi
}

cgroup_run_args() {
  case "$(cgroup_mode)" in
    v2) echo "--cgroupns=private" ;;
    hybrid) echo "--cgroupns=host -v $CGROUP_ROOT/unified:/sys/fs/cgroup:rw" ;;
    *) die "this host has a cgroup-v1-only hierarchy; Ubuntu 26.04's systemd cannot boot in a container here (use an LXD VM, runbook section 2)" ;;
  esac
}

require_disposable() {
  [ "${CARLOS_DISPOSABLE_HOST:-}" = true ] \
    || die "refusing to run: set CARLOS_DISPOSABLE_HOST=true on a disposable host (privileged container, host networking, demonstration data)"
  command -v docker >/dev/null || die "docker is not installed"
}

in_container() { docker exec "$CONTAINER" bash -c "$1"; }

build_image() {
  local ctx
  ctx="$(mktemp -d)"
  # A trap would be shared with the caller; remove the context explicitly.
  if [ -n "$BUILD_CA_BUNDLE" ]; then
    [ -r "$BUILD_CA_BUNDLE" ] || die "BUILD_CA_BUNDLE is not readable: $BUILD_CA_BUNDLE"
    cp "$BUILD_CA_BUNDLE" "$ctx/extra-ca.crt"
  else
    cp /etc/ssl/certs/ca-certificates.crt "$ctx/extra-ca.crt"
  fi
  cat > "$ctx/Dockerfile" <<'EOF'
# syntax=docker/dockerfile:1
ARG BASE_IMAGE=ubuntu:26.04
FROM ${BASE_IMAGE}
ARG BUILD_PROXY=
ARG APT_FORCE_HTTPS=false
ARG PLAYWRIGHT_VERSION
ARG AXE_CORE_VERSION
ARG ENTITIES_VERSION
ARG PNGJS_VERSION
RUN --mount=type=secret,id=validation_ca,required=true,mode=0444 set -e; \
    if [ "$APT_FORCE_HTTPS" = true ]; then \
      sed -i -e 's#http://#https://#g' \
        -e 's#https://security.ubuntu.com/ubuntu#https://archive.ubuntu.com/ubuntu#g' \
        /etc/apt/sources.list.d/*.sources; \
    fi; \
    if [ -n "$BUILD_PROXY" ]; then printf 'Acquire::http::Proxy "%s";\nAcquire::https::Proxy "%s";\n' "$BUILD_PROXY" "$BUILD_PROXY" > /etc/apt/apt.conf.d/99carlos-validation-proxy; fi; \
    printf 'Acquire::https::CaInfo "/run/secrets/validation_ca";\n' > /etc/apt/apt.conf.d/98carlos-validation-ca; \
    for attempt in 1 2 3; do \
      apt-get -o Acquire::https::No-Cache=true -o APT::Update::Error-Mode=any update \
        && DEBIAN_FRONTEND=noninteractive apt-get -o Acquire::https::No-Cache=true install -y --no-install-recommends \
          ca-certificates systemd systemd-sysv dbus iproute2 procps curl \
          nodejs npm poppler-utils tesseract-ocr tesseract-ocr-eng fonts-liberation gnupg libxml2-utils \
          python3 python3-defusedxml openjdk-25-jdk-headless \
        && break; \
      test "$attempt" -lt 3 || exit 1; \
      rm -rf /var/lib/apt/lists/*; \
      sleep 2; \
    done; \
    update-ca-certificates; \
    rm -f /etc/apt/apt.conf.d/98carlos-validation-ca; \
    rm -rf /var/lib/apt/lists/*; \
    rm -f /usr/sbin/policy-rc.d; \
    systemctl mask systemd-firstboot.service systemd-udevd.service systemd-modules-load.service \
      getty@tty1.service console-getty.service systemd-networkd-wait-online.service; \
    cd /root && npm init -y >/dev/null; \
    if [ -n "$BUILD_PROXY" ]; then export HTTPS_PROXY="$BUILD_PROXY"; fi; \
    export NODE_EXTRA_CA_CERTS=/run/secrets/validation_ca; \
    npm install --save-exact --no-audit --no-fund "playwright@${PLAYWRIGHT_VERSION}" "axe-core@${AXE_CORE_VERSION}" "entities@${ENTITIES_VERSION}" "pngjs@${PNGJS_VERSION}"
ENV container=docker
STOPSIGNAL SIGRTMIN+3
CMD ["/sbin/init"]
EOF
  say "building image $IMAGE from $BASE_IMAGE"
  docker build --network host --secret "id=validation_ca,src=$ctx/extra-ca.crt" -t "$IMAGE" \
    --build-arg BASE_IMAGE="$BASE_IMAGE" --build-arg BUILD_PROXY="$BUILD_PROXY" \
    --build-arg APT_FORCE_HTTPS="$APT_FORCE_HTTPS" --build-arg PLAYWRIGHT_VERSION="$PLAYWRIGHT_VERSION" --build-arg AXE_CORE_VERSION="$AXE_CORE_VERSION" \
    --build-arg ENTITIES_VERSION="$ENTITIES_VERSION" --build-arg PNGJS_VERSION="$PNGJS_VERSION" \
    "$ctx" >"$LOG_DIR/image-build.log" 2>&1 || { rm -rf "$ctx"; die "image build failed; see $LOG_DIR/image-build.log"; }
  rm -rf "$ctx"
}

find_one_deb() {
  local pattern="$1" matches
  matches=$(find "$DEBS_DIR" -maxdepth 1 -name "$pattern" | sort)
  [ "$(printf '%s\n' "$matches" | grep -c .)" = 1 ] \
    || die "DEBS_DIR must hold exactly one $pattern (found: ${matches:-none})"
  basename "$matches"
}

modsecurity_debs() (
  shopt -s nullglob
  local library=("$DEBS_DIR"/libmodsecurity3t64_*_amd64.deb)
  local headers=("$DEBS_DIR"/libmodsecurity-dev_*_amd64.deb)
  if (( ${#library[@]} == 0 && ${#headers[@]} == 0 )); then
    return 0 # Older releases used the Ubuntu archive packages.
  fi
  if (( ${#library[@]} != 1 || ${#headers[@]} != 1 )); then
    die 'DEBS_DIR must contain both ModSecurity backport packages, exactly once'
  fi
  basename -- "${library[0]}"
  basename -- "${headers[0]}"
)

cmd_up() {
  require_disposable
  if [ -n "$BUILD_CA_BUNDLE" ]; then
    [ -f "$BUILD_CA_BUNDLE" ] && [ -r "$BUILD_CA_BUNDLE" ] || die "BUILD_CA_BUNDLE must be a readable file"
    BUILD_CA_BUNDLE="$(realpath -- "$BUILD_CA_BUNDLE")"
  fi
  [ -n "${DEBS_DIR:-}" ] && [ -d "$DEBS_DIR" ] || die "DEBS_DIR must name the directory holding the .debs"
  DEBS_DIR="$(cd "$DEBS_DIR" && pwd)"
  local emr drugref ctl port waf_debs
  emr=$(find_one_deb 'carlos-emr_*_amd64.deb')
  drugref=$(find_one_deb 'carlos-emr-drugref_*_all.deb')
  ctl=$(find_one_deb 'carlos-ctl_*_all.deb')
  waf_debs=$(modsecurity_debs) || exit 1
  local install_debs=("/debs/$emr" "/debs/$drugref" "/debs/$ctl")
  if [ -n "$waf_debs" ]; then
    while IFS= read -r package; do install_debs+=("/debs/$package"); done <<< "$waf_debs"
  fi
  mkdir -p "$LOG_DIR"
  docker inspect "$CONTAINER" >/dev/null 2>&1 && die "container $CONTAINER already exists; run 'down' first"
  local extra=() cgroup_args
  # An assignment, not a substitution inside docker run's arguments: a v1-only
  # host must stop here, before an image is built or a container started. It is
  # decided before the port probe, so it does not depend on what else this host
  # happens to be listening on.
  cgroup_args=$(cgroup_run_args) || exit 1
  if [ "$CONTAINER_NETWORK" = host ]; then
  for port in 80 443 3306 18080 9515; do
    if ss -Hltn "sport = :$port" 2>/dev/null | grep -q .; then die "port $port is already in use on this host"; fi
  done
  fi
  [ -n "$CONTAINER_CPUS" ] && extra+=(--cpus "$CONTAINER_CPUS")
  build_image

  say "starting $CONTAINER (cgroup mode: $(cgroup_mode))"
  local validation_ca="${BUILD_CA_BUNDLE:-/etc/ssl/certs/ca-certificates.crt}"
  # shellcheck disable=SC2086 # cgroup_args is a deliberate word list
  docker run -d --name "$CONTAINER" --hostname "$CONTAINER" --privileged --network "$CONTAINER_NETWORK" \
    $cgroup_args "${extra[@]}" --tmpfs /run --tmpfs /run/lock \
    -v "$REPO_ROOT:/root/carlos:ro" -v "$DEBS_DIR:/debs:ro" \
    -v "$validation_ca:/run/carlos-validation-ca.pem:ro" \
    -e NODE_EXTRA_CA_CERTS=/run/carlos-validation-ca.pem -e CURL_CA_BUNDLE=/run/carlos-validation-ca.pem "$IMAGE" >/dev/null
  local state="" i
  for i in $(seq 1 60); do
    state=$(docker exec "$CONTAINER" systemctl is-system-running 2>/dev/null || true)
    case "$state" in
      running|degraded) break ;;
    esac
    sleep 2
  done
  case "$state" in
    running|degraded) ;;
    *) die "systemd did not come up in $CONTAINER (state '${state:-none}')" ;;
  esac

  docker exec -e CARLOS_DISPOSABLE_HOST=true "$CONTAINER" \
    bash /root/carlos/scripts/ci/prepare-container-securityfs.sh

  preseed | docker exec -i "$CONTAINER" debconf-set-selections
  say "installing ${install_debs[*]} (log: $LOG_DIR/install.log)"
  # The proxy is exported only for apt here; the running EMR never sees it.
  if ! docker exec -e DEBIAN_FRONTEND=noninteractive "$CONTAINER" bash -c "
      set -e
      if [ -n '$BUILD_PROXY' ]; then
        printf 'Acquire::http::Proxy \"%s\";\nAcquire::https::Proxy \"%s\";\n' '$BUILD_PROXY' '$BUILD_PROXY' > /etc/apt/apt.conf.d/99carlos-validation-proxy
      fi
      printf 'Acquire::https::CaInfo \"/run/carlos-validation-ca.pem\";\\n' > /etc/apt/apt.conf.d/98carlos-validation-ca
      apt-get -o APT::Update::Error-Mode=any update
      apt-get install -y --no-remove \"\$@\"" bash "${install_debs[@]}" >"$LOG_DIR/install.log" 2>&1; then
    die "apt-get install failed; see $LOG_DIR/install.log"
  fi
  # A transaction can finish with exit 0 and still leave provisioning pending;
  # the marker is the package's own record of that.
  if in_container 'test -e /var/lib/carlos-emr/.install-incomplete'; then
    in_container 'cat /var/lib/carlos-emr/.install-incomplete' >&2 || true
    die "the install left /var/lib/carlos-emr/.install-incomplete; see $LOG_DIR/install.log"
  fi
  if grep -q 'is installed but is NOT ready to use' "$LOG_DIR/install.log"; then
    say "NOTE: the installer printed 'NOT ready to use' during the transaction although no marker remains"
  fi
  in_container 'carlos-ctl check' >"$LOG_DIR/carlos-ctl-check.log" 2>&1 \
    || die "carlos-ctl check failed; see $LOG_DIR/carlos-ctl-check.log"
  grep -q '^All checks passed' "$LOG_DIR/carlos-ctl-check.log" \
    || die "carlos-ctl check did not report 'All checks passed'; see $LOG_DIR/carlos-ctl-check.log"
  say "carlos-ctl check: all checks passed"

  stage_fixtures
  first_login_reset
  write_suite_env
  drugref_smoke
  initialize_vascular_dictionary
  say "ready: https://127.0.0.1/carlos (suite environment in $CONTAINER:/root/suite-env.sh)"
}

# The Vascular Tracker checks refuse to start until the form's clinic-wide measurement
# dictionary exists, so that its one-off creation never falls inside a suite run's residue
# window. Create it the way a clinician's first visit does (scripts/vascular-dictionary-initialize.js).
initialize_vascular_dictionary() {
  say "initializing the Vascular Tracker measurement dictionary"
  in_container ". /root/suite-env.sh; node scripts/vascular-dictionary-initialize.js" \
    >"$LOG_DIR/vascular-dictionary.log" 2>&1 \
    || die "the Vascular Tracker dictionary initialization failed; see $LOG_DIR/vascular-dictionary.log"
}

# Whether this install gets runbook fixture d, the three LOCAL_SEED_OBEC_REPORT appointments booked
# against demo-dataset patients: an install with the demo dataset whose province is not BC.
# stage_fixtures inserts the rows and write_suite_env names their fixture profile under this ONE
# condition. Naming the profile where the rows were never inserted (a BC install did) makes
# patient-list-by-appointment-export read rows that are not there instead of seeding its own.
seeds_patient_list_fixture() {
  [ "$CARLOS_PROVINCE" != bc ] && [ "$INSTALL_DEMO_DATA" = true ]
}

# Runbook section 4 fixtures b, c, d and the CDS export PGP recipient, plus
# rx_fax_enabled for the Rx fax checks, CONSULTATION_AUTO_INCLUDE_MEDICATIONS
# for the unique-medication-list check, and login_lock=true. Each is test-only
# state on a disposable install; none relaxes a security default. login_lock
# keys the failed-login lockout to the username instead of the address: every
# check logs in from 127.0.0.1, so with the default address lockout one
# lockout check (account-lockout-unlock) locks every later check out.
stage_fixtures() {
  say "staging the runbook fixtures"
  local seed_patient_list=false
  if seeds_patient_list_fixture; then seed_patient_list=true; fi
  in_container "
    set -e
    P=/etc/carlos-emr/carlos.properties
    # Browser/PDF fixtures snapshot a real renderer store before their first render.
    # The production renderer creates this lazily; prepare the disposable fixture.
    install -d -o carlos -g carlos -m 0750 /var/lib/carlos-emr/catalina/work/carlos
    install -d -o carlos -g carlos -m 0700 /var/lib/carlos-emr/catalina/work/carlos/eform-browser-pdf-temp
    for d in /var/lib/carlos-emr/CarlosDocument/carlos/eform/images /var/lib/carlos-emr/CarlosDocument/eform/images; do
      install -d -o carlos -g carlos -m 0750 \"\$d\"
      install -o carlos -g carlos -m 0640 /root/carlos/scripts/fixtures/eform/consultation-stamp.png \"\$d/consult_sig_999998.png\"
    done
    install -o carlos -g carlos -m 0640 /root/carlos/release/Document/carlos/eform/images/MissedAppointment.rtl \
      /var/lib/carlos-emr/CarlosDocument/carlos/eform/images/MissedAppointment.rtl
    if [ '$seed_patient_list' = true ]; then
      mariadb -u root carlos -e \"
        INSERT INTO appointment (provider_no, appointment_date, start_time, end_time, name, demographic_no,
            notes, reason, location, resources, type, style, billing, status, createdatetime, creator)
        SELECT * FROM (SELECT '9' p,'2026-08-07' d,'09:00:00' s,'09:15:00' e,'LOCAL_SEED_OBEC_REPORT_1' n,714 dn,
              '' a,'' b,'' c,'' f,NULL g,'' h,'' i,'t' j,NOW() k,'carlosdoc' l
          UNION ALL SELECT '999998','2026-08-08','10:00:00','10:15:00','LOCAL_SEED_OBEC_REPORT_2',71,'','','','',NULL,'','','t',NOW(),'carlosdoc'
          UNION ALL SELECT '999998','2026-08-10','11:00:00','11:15:00','LOCAL_SEED_OBEC_REPORT_3',81,'','','','',NULL,'','','t',NOW(),'carlosdoc') seed
        WHERE NOT EXISTS (SELECT 1 FROM appointment WHERE name LIKE 'LOCAL_SEED_OBEC_REPORT_%');\"
    fi
    G=/var/lib/carlos-emr/export-gnupg
    if [ ! -d \"\$G\" ]; then
      install -d -o carlos -g carlos -m 0700 \"\$G\"
      runuser -u carlos -- gpg --homedir \"\$G\" --batch --passphrase '' \
        --quick-gen-key 'CARLOS Export Validation <export-validation@carlos.invalid>' default default never 2>/dev/null
    fi
    printf '%s\n' '#!/bin/sh' \
      '# PGP 2-style front end for GnuPG: carlos-export-pgp -e FILE RECIPIENT -> FILE.pgp' \
      '[ \"\$1\" = -e ] && [ -n \"\$2\" ] && [ -n \"\$3\" ] || exit 2' \
      'exec /usr/bin/gpg --batch --yes --trust-model always --output \"\$2.pgp\" --recipient \"\$3\" --encrypt \"\$2\"' \
      > /usr/local/bin/carlos-export-pgp
    chmod 0755 /usr/local/bin/carlos-export-pgp
    sed -i \"s#^PGP_BIN: .*#PGP_BIN: /usr/local/bin/carlos-export-pgp#;
            s#^PGP_KEY: .*#PGP_KEY: export-validation@carlos.invalid#;
            s#^PGP_ENV: .*#PGP_ENV: GNUPGHOME=\$G#\" \"\$P\"
    if grep -qE '^rx_fax_enabled' \"\$P\"; then sed -i -E 's#^rx_fax_enabled.*#rx_fax_enabled=true#' \"\$P\";
    else echo 'rx_fax_enabled=true' >> \"\$P\"; fi
    if grep -qE '^login_lock' \"\$P\"; then sed -i -E 's#^login_lock.*#login_lock=true#' \"\$P\";
    else echo 'login_lock=true' >> \"\$P\"; fi
    if grep -qE '^CONSULTATION_AUTO_INCLUDE_MEDICATIONS[[:space:]]*[=:]' \"\$P\"; then
      sed -i -E 's#^CONSULTATION_AUTO_INCLUDE_MEDICATIONS[[:space:]]*[=:].*#CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true#' \"\$P\"
    else echo 'CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true' >> \"\$P\"; fi
    carlos-ctl restart" >"$LOG_DIR/fixtures.log" 2>&1 || die "fixture staging failed; see $LOG_DIR/fixtures.log"
  wait_front_door
}

# Asked from inside the container, which is where the suite runs too.
wait_front_door() {
  local i
  for i in $(seq 1 120); do
    if in_container 'curl -skf --max-time 5 -o /dev/null https://127.0.0.1/carlos/'; then return 0; fi
    sleep 3
  done
  die "the front door did not answer https://127.0.0.1/carlos/ after the restart"
}

# Runbook section 6: the installer credential works once and must be replaced
# through the real forced-reset page before any suite run.
first_login_reset() {
  say "performing the first-login password reset"
  in_container "
    set -e
    cd /root/carlos
    export BASE_URL=https://127.0.0.1/carlos CHROME_PATH=/usr/lib/carlos-emr/chromium/chrome
    TEST_PIN=\"\$(sed -n 's/^ *PIN: *//p' /etc/carlos-emr/initial-admin.txt)\"
    printf '%s' \"\$TEST_PIN\" | grep -Eq '^[0-9]{4}\$'
    ADMIN_FILE=/etc/carlos-emr/initial-admin.txt NEW_PASSWORD='$RESET_PASSWORD' node scripts/deb-login-playwright-checks.js" \
    >"$LOG_DIR/first-login-reset.log" 2>&1 || die "packaged login checks failed; see $LOG_DIR/first-login-reset.log"
  say "first-login reset and fresh sign-in passed"
}

drugref_smoke() {
  local rc=0 log="$LOG_DIR/drugref-smoke.log"
  say "checking DrugRef and prescribing with the new password"
  # stage_fixtures restarted Tomcat after carlos-ctl check. DrugRef builds its
  # Hibernate session factory on the first XML-RPC call, which can outlast
  # RxDrugRef's five-second verify deadline. Wait for that read-only call once.
  # Playwright still verifies the date, status and actual prescribing results.
  in_container '
    set -o pipefail
    if ! curl --noproxy "*" -fsS --max-time 60 -H "Content-Type: text/xml" \
        --data "<methodCall><methodName>getLastUpdateTime</methodName><params/></methodCall>" \
        http://127.0.0.1:18080/drugref2/DrugrefService \
        | xmllint --nonet --xpath "/methodResponse/params/param/value" - >/dev/null; then
      echo "FAIL DrugRef readiness after fixture restart"
      exit 1
    fi
    . /root/suite-env.sh && node scripts/drugref-update-playwright-checks.js
  ' >"$log" 2>&1 || rc=$?
  if [ "$rc" = 2 ] && [ "$INSTALL_DEMO_DATA" = false ] && grep -q '^SKIP drugref-update -- no active patient' "$log"; then
    say "SKIP prescribing: no active patient fixture; see $log"
  elif [ "$rc" != 0 ]; then
    die "DrugRef smoke check failed after successful first login; see $log"
  fi
}

# The environment block of runbook section 6, with the build tag read from the
# installed WAR so the About-page assertion is exact for THIS package.
# The --province the suite filters on for the installed province. `other` installs the Ontario migrations
# (runbook section 2), so it takes the Ontario-compatible checks: leaving it empty would run every
# province-specific check, the BC billing ones included, against a schema they cannot use.
suite_province() {
  case "$CARLOS_PROVINCE" in
    on|other) printf ON ;;
    bc) printf BC ;;
  esac
}

write_suite_env() {
  local suite_province patient_list_fixture
  suite_province="$(suite_province)"
  # Without the profile the check seeds and removes its own three appointments (or SKIPs, naming what the
  # database lacks). The text goes into an unquoted heredoc, so it holds no quote, dollar or backtick.
  patient_list_fixture='# PATIENT_LIST_FIXTURE_PROFILE is left unset: this install was not given the LOCAL_SEED_OBEC_REPORT rows.'
  if seeds_patient_list_fixture; then patient_list_fixture='export PATIENT_LIST_FIXTURE_PROFILE=local-seed-obec-report-v1'; fi
  in_container "
    set -e
    props=/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/carlos-build.properties
    version=\"\$(sed -n 's/^build.version=//p' \$props)\"
    tag=\"\$version (\$(sed -n 's/^build.job=//p' \$props) \$(sed -n 's/^build.number=//p' \$props))\"
    mkdir -p /tmp/carlos-shots /tmp/carlos-artifacts
    cat > /root/suite-env.sh <<EOF
# Written by scripts/deb-docker-validation.sh (runbook deb-install-validation.md section 6).
export BASE_URL=https://127.0.0.1/carlos CHROME_PATH=/usr/lib/carlos-emr/chromium/chrome EXPECT_FRONT_DOOR=true
export TEST_USER=\"\\\$(sed -n 's/^ *user: *//p' /etc/carlos-emr/initial-admin.txt)\"
export TEST_PIN=\"\\\$(sed -n 's/^ *PIN: *//p' /etc/carlos-emr/initial-admin.txt)\"
export TEST_PASSWORD='$RESET_PASSWORD'
export MYSQL_HOST=localhost MYSQL_USER=root MYSQL_PASSWORD=dummy MYSQL_DATABASE=carlos
export TEST_PASSWORD_HASH=\"\\\$(mariadb -u root carlos -Nse \"SELECT password FROM security WHERE user_name='\\\${TEST_USER}' LIMIT 1\")\"
export PRESCRIPTION_SIGNATURE_CLEANUP=true
export EDOC_NAV_DOCUMENT_STORE=/var/lib/carlos-emr/CarlosDocument/carlos/document
export LAB_UPLOAD_DOCUMENT_STORE=/var/lib/carlos-emr/CarlosDocument/carlos/document
# lab-upload-signed-feed requires the server log; lab-upload-rollback reads it when named (runbook section 6).
export LAB_UPLOAD_JOURNAL_UNIT=carlos-emr
install -d -m 700 /tmp/carlos-lab-rollback-faults
export LAB_ROLLBACK_FAULT_ARTIFACT_DIR=/tmp/carlos-lab-rollback-faults
export PRESCRIPTION_SCRIPT_ID=45 PRESCRIPTION_DEMOGRAPHIC_NO=1
export CONSULT_DEMO_NO=1 CONSULT_SERVICE_ID=1 CONSULT_REQUEST_ID=1 CONSULT_STAMP_PROVIDER_NO=999998
export CONSULT_APPLICATION_TEMP_DIR=/var/lib/carlos-emr/catalina/temp/carlos-temp
$patient_list_fixture
export BILLING_APPOINTMENT_NO=11 BILLING_DEMOGRAPHIC_NO=1 BILLING_PROVIDER_NO=999998
export BILLING_APPOINTMENT_DATE=2024-04-16 BILLING_START_TIME=12:00:00
export RTL_TEMPLATE_NAME=MissedAppointment.rtl
export RX_FAX_PROVIDER_NO=999998 RX_FAX_DEMOGRAPHIC_NO=1
export RX_EXPECTED_BUILD_TAG='\$tag' EXPECTED_BUILD_VERSION='\$version'
# The packaged store layout. Without these, about 30 checks fail on a
# precondition before they drive anything.
export BASE_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument
# The package leaves show_aua unset, so the login page must not show an agreement.
export LOGIN_AGREEMENT_EXPECT=hidden
export DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export LETTER_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export BOUNDARY_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export FORWARDING_SCOPE_DOCUMENT_STORE=/var/lib/carlos-emr/CarlosDocument/carlos/document
export RA_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export INCOMINGDOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/incomingdocs
export OHIP_DISK_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/billing/download
export INVOICE_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/billing/invoices
export ONEDT_INBOX=/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/inbox
export ONEDT_ARCHIVE=/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/archive
export RA_EDT_INBOX=/var/lib/carlos-emr/CarlosDocument/carlos/onEDTDocs/inbox
export EFORM_IMAGE_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/eform/images
export SCREENSHOT_DIR=/tmp/carlos-shots ARTIFACT_DIR=/tmp/carlos-artifacts
# The package ships ALLOW_UPDATE_DOCUMENT_CONTENT=true.
export STORED_DOCUMENT_EXPECT_CONTENT_UPDATES=true
# This container is disposable: checks that change clinic-wide settings may run.
export CARLOS_DISPOSABLE_VM=true EXCLUSIVE=1 CARLOS_LOG_JOURNAL_UNIT=carlos-emr.service
# stage_fixtures enabled this in the disposable install and restarted CARLOS.
export CONSULTATION_AUTO_INCLUDE_MEDICATIONS=true
# The installed province: 'suite' passes it as --province unless one is given.
export CARLOS_SUITE_PROVINCE=$suite_province
export RX_FAX_DOCUMENT_DIR=/var/lib/carlos-emr/CarlosDocument/carlos/document
export RX_FAX_ROUND_TRIP_TIMEOUT_MS=180000 RX_FAX_SPOOL_DIR=/var/lib/carlos-emr/catalina/temp
export DRUGREF_UPDATE_TRIGGER=false DRUGREF_UPDATE_REQUIRE_STATUS=true
export FIRST_NATIONS_DEMOGRAPHIC_NO=1 CDS_EXPORT_GNUPGHOME=/var/lib/carlos-emr/export-gnupg
export NOTE_DEMOGRAPHIC_NO=2 PREVENTION_BRAND_QUERY=Tdap
export BILLING_SUBMIT_DATE=2024-05-06 BILLING_OHIP_CODE=A007A BILLING_BONUS_CODE=Q040A
export GROUP_DISK_SERVICE_DATE=2003-02-03 GROUP_DISK_PAID_CODE=A007A
export BILLING_CODE_EXISTING=A007A BILLING_CODE_NEW=X987Z
export APPOINTMENT_PROVIDER_NO=999998 APPOINTMENT_DEMOGRAPHIC_NO=1 APPOINTMENT_DAYS_AHEAD=400
export MESSENGER_PROVIDER_NO=999998 LAB_PROVIDER_NO=999998
export MEASUREMENT_DEMOGRAPHIC_NO=1 MEASUREMENT_GROUP=Anthropometrics MEASUREMENT_TYPE=WT
export NEXT_APPT_DEMOGRAPHIC_NO=1 NEXT_APPT_PROVIDER_NO=999998
export CARLOS_LOG_AUDIT_SINCE='\$(date -u '+%Y-%m-%d %H:%M:%S UTC')'
cd /root/carlos
EOF
    # Derive and quote inside this shell, after the heredoc: embedding an
    # already-quoted path into an unquoted heredoc would consume its escapes.
    suite_home=\"\$(node /root/carlos/scripts/packaged-home-dir.js)\"
    printf 'export HOME_DIR=%q\\n' \"\$suite_home\" >> /root/suite-env.sh
    chmod 0600 /root/suite-env.sh"
}

cmd_suite() {
  require_disposable
  mkdir -p "$LOG_DIR"
  local expect_all=false
  local -a required_cases=()
  if [ "${1:-}" = --expect-all ]; then expect_all=true; shift; fi
  [ "$#" -gt 0 ] || set -- --tier smoke
  # Packaged validation is qualification: missing prerequisites and known-fail
  # pins must remain failures. Local diagnostics can invoke the runner directly.
  set -- "$@" --strict-release --residue-audit
  # The run must match the configuration the install is in: an install left in a
  # profile may skip checks it cannot run; strict qualification rejects those skips.
  local active requested='' prev='' arg
  active=$(active_profile)
  local requested_province=''
  for arg in "$@"; do
    case "$prev" in
      --profile) requested=$arg ;;
      --province) requested_province=$arg ;;
      --only) required_cases+=("$arg") ;;
    esac
    prev=$arg
  done
  if [ "$expect_all" = true ] && [ "${#required_cases[@]}" -eq 0 ]; then
    die "--expect-all requires an explicit --only selection"
  fi
  local managed=false
  case "$requested" in
    address-lock|no-pin|multisite|caisi-admin|legacy-contacts|consult-health-care-team|private-consent|appointment-options|appointment-lock-expiry|on-billing-single-click|native-pathnet|first-nations|first-nations-encoding) managed=true ;;
  esac
  if [ "$managed" = true ]; then
    [ -z "$active" ] || die "restore the manual profile before running an automatic profile"
  else
  [ "${active:-default}" = "${requested:-default}" ] \
    || die "the install is in profile '${active:-default}' but the run asks for '${requested:-default}': run 'suite --profile ${active:-default}' or 'profile ${requested:-default}' first"
  fi
  # Select only checks for the installed province (and province-neutral ones),
  # unless the caller chose a province.
  local province
  province=$(in_container '. /root/suite-env.sh; printf %s "${CARLOS_SUITE_PROVINCE:-}"' 2>/dev/null || true)
  if [ "$expect_all" = true ]; then
    case "${province^^}" in ON|BC) ;; *) die "could not verify the installed province" ;; esac
    if [ -n "$requested_province" ] && [ "${requested_province^^}" != "${province^^}" ]; then
      die "requested province differs from the installed province"
    fi
  fi
  case " $* " in
    *" --province "*) ;;
    *) [ -z "$province" ] || set -- "$@" --province "$province" ;;
  esac
  local quoted before after rc=0 stamp
  quoted=$(printf '%q ' "$@")
  stamp=$(date -u +%Y%m%dT%H%M%SZ)
  if [ "$expect_all" = true ]; then
    # A rapid retry must only be able to retain its own report.
    local reserved_log
    reserved_log=$(mktemp "$LOG_DIR/suite-$stamp-XXXXXX.log")
    stamp=${reserved_log##*/suite-}
    stamp=${stamp%.log}
  fi
  before=$(in_container 'systemctl show carlos-emr -p NRestarts --value')
  in_container ". /root/suite-env.sh; CARLOS_DISPOSABLE_HOST=true node scripts/run-playwright-suite.js $quoted --junit /root/suite-$stamp.xml" \
    2>&1 | tee "$LOG_DIR/suite-$stamp.log" || rc=$?
  docker cp "$CONTAINER:/root/suite-$stamp.xml" "$LOG_DIR/" >/dev/null 2>&1 || {
    echo "FAIL required suite JUnit report could not be retained" >&2
    rc=1
  }
  if [ "$expect_all" = true ]; then
    local verify_args
    verify_args=$(printf '%q ' --junit "/root/suite-$stamp.xml" --province "$province" --profile "$requested" -- "${required_cases[@]}")
    in_container ". /root/suite-env.sh; python3 scripts/ci/verify-release-evidence.py verify-browser-selection $verify_args" || rc=1
  fi
  after=$(in_container 'systemctl show carlos-emr -p NRestarts --value')
  # A browser failure can be the first symptom of the JVM being killed and
  # restarted; a run that tested two processes must not finish green.
  if [ "$managed" = false ] && [ "$before" != "$after" ]; then
    echo "FAIL carlos-emr restarted during the suite ($before -> $after)"
    rc=1
  fi
  return "$rc"
}

# Only the package identity changes here: passwords, patient IDs and store paths
# from provisioning must survive the upgrade unchanged.
refresh_suite_build_identity() {
  in_container '
    python3 - <<"PYBUILD"
from pathlib import Path
import shlex
props = dict(line.split("=", 1) for line in Path("/usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/carlos-build.properties").read_text().splitlines() if "=" in line and not line.startswith("#"))
version = props["build.version"]
tag = version + " (" + props["build.job"] + " " + props["build.number"] + ")"
path = Path("/root/suite-env.sh")
lines = [line for line in path.read_text().splitlines() if not line.startswith(("export RX_EXPECTED_BUILD_TAG=", "export EXPECTED_BUILD_VERSION="))]
lines += ["export RX_EXPECTED_BUILD_TAG=" + shlex.quote(tag), "export EXPECTED_BUILD_VERSION=" + shlex.quote(version)]
path.write_text("\n".join(lines) + "\n")
PYBUILD
  '
}

cmd_upgrade() {
  require_disposable
  local from="${1:-}" target_dir target_emr target_drugref target_ctl previous waf_debs rc=0
  if ! [[ "$#" == 1 && "$from" =~ ^2026\.08\.[0-9]+(-[A-Za-z0-9.]+)?$ ]]; then
    printf '%s\n' 'upgrade requires exactly one from-version release tag (for example 2026.08.0-beta2)' >&2
    return 2
  fi
  [ -n "${DEBS_DIR:-}" ] && [ -d "$DEBS_DIR" ] || die 'DEBS_DIR must name the directory holding the target .debs'
  target_dir="$(cd "$DEBS_DIR" && pwd)"
  target_emr=$(find_one_deb 'carlos-emr_*_amd64.deb')
  target_drugref=$(find_one_deb 'carlos-emr-drugref_*_all.deb')
  target_ctl=$(find_one_deb 'carlos-ctl_*_all.deb')
  waf_debs=$(modsecurity_debs) || exit 1
  local target_debs=("$target_emr" "$target_drugref" "$target_ctl")
  if [ -n "$waf_debs" ]; then
    while IFS= read -r package; do target_debs+=("$package"); done <<< "$waf_debs"
  fi
  mkdir -p "$LOG_DIR"
  previous="$LOG_DIR/from-$from"
  python3 "$REPO_ROOT/scripts/lib/deb-release-assets.py" "$from" "$previous"
  DEBS_DIR="$previous" cmd_up
  if [ "${VERIFY_CHART_FILTER_UPGRADE:-0}" = 1 ]; then
    in_container 'printf "%s\n" "export VERIFY_CHART_FILTER_UPGRADE=1" >> /root/suite-env.sh'
  fi
  docker exec "$CONTAINER" mkdir -m 0700 /root/upgrade-target
  local package
  for package in "${target_debs[@]}"; do
    docker cp "$target_dir/$package" "$CONTAINER:/root/upgrade-target/$package" >/dev/null
  done
  # This process owns the canaries from creation until final cleanup, including
  # failure and signals. No keep-fixtures switch can leave ordinary checks dirty.
  in_container '. /root/suite-env.sh; CARLOS_DISPOSABLE_HOST=true node scripts/deb-upgrade-canaries.js' \
    >"$LOG_DIR/upgrade-canaries.log" 2>&1 || rc=$?
  local artifact
  for artifact in upgrade-before.txt upgrade-after.txt upgrade.log; do
    docker cp "$CONTAINER:/root/$artifact" "$LOG_DIR/$artifact" >/dev/null 2>&1 || true
  done
  if [[ $rc != 0 ]]; then
    # The disposable workflow uses synthetic records. Show its failing step even
    # when downloading the larger package diagnostics is unavailable.
    tail -n 70 "$LOG_DIR/upgrade-canaries.log" >&2
    die "upgrade canaries or verification failed; see $LOG_DIR/upgrade-canaries.log"
  fi
  refresh_suite_build_identity
  cmd_suite --tier smoke --residue-audit
  # Core readers do not create clinical rows; compare their installation
  # snapshots as well as checking their UI assertions and fixture residue.
  in_container '. /root/suite-env.sh; scripts/deb-upgrade-baseline.sh > /root/readers-before.txt'
  cmd_suite --only retired-view-aliases --only el-jstl-pages --only legacy-calculator-bookmarks --residue-audit
  in_container '. /root/suite-env.sh; scripts/deb-upgrade-baseline.sh > /root/readers-after.txt; diff -u /root/readers-before.txt /root/readers-after.txt' \
    >"$LOG_DIR/upgrade-readers-diff.log" 2>&1 || die 'read-only core checks changed the installation baseline'
  say "upgrade $from -> local target: canaries, verifier, smoke and read-only core passed"
}

cmd_audit() {
  require_disposable
  # printf '%q ' with no arguments still prints '', which the audit rejects
  # as an unknown empty argument.
  local quoted=''
  [ "$#" -eq 0 ] || quoted=$(printf '%q ' "$@")
  in_container ". /root/suite-env.sh; scripts/deb-server-log-audit.sh $quoted"
}

# The install configurations of run-playwright-suite.js PROFILES. A profile's setting goes into the
# install's own override file, after a marker line, and any line it replaces is kept commented out with
# a prefix, so `profile default` puts the file back as it was. Switching always resets first, so two
# switches in a row never keep the first profile's line as if it were the install's own.
PROFILE_MARK='# carlos-validation-profile:'
PROFILE_WAS='#carlos-validation-profile-was: '
# Sets PROFILE_KEY and PROFILE_VALUE to the one carlos.properties setting profile $1
# replaces (none for default). Not in a subshell, so an unknown name stops the script.
select_profile() {
  PROFILE_KEY=''
  PROFILE_VALUE=''
  case "$1" in
    legacy-teleplan) PROFILE_KEY=NEW_BC_TELEPLAN; PROFILE_VALUE=no ;;
    default) ;;
    *) die "profile must be legacy-teleplan or default (got '$1')" ;;
  esac
}

# The edit `profile NAME` makes to the properties file named by $P, as shell text:
# undo any earlier profile byte for byte, then (for a non-default profile) comment out
# the setting and append the marker and the replacement.
profile_edit() {
  select_profile "$1"
  cat <<PROFILE_EDIT
sed -i -E '/^$PROFILE_MARK /{N;d}' "\$P"
sed -i -E 's/^$PROFILE_WAS//' "\$P"
if [ -n '$PROFILE_KEY' ]; then
  sed -i -E 's/^(${PROFILE_KEY}[[:space:]]*[=:].*)\$/${PROFILE_WAS}\1/' "\$P"
  # Without a final newline the marker would join the file's last line, and the
  # next 'profile default' would not find it to remove.
  [ -z "\$(tail -c 1 "\$P")" ] || echo >> "\$P"
  printf '%s\n' '$PROFILE_MARK $1' '$PROFILE_KEY=$PROFILE_VALUE' >> "\$P"
fi
PROFILE_EDIT
}

# The profile the install was last switched to ('' when it runs the default configuration).
active_profile() {
  in_container "sed -n -E 's/^$PROFILE_MARK //p' /etc/carlos-emr/carlos.properties | tail -n 1" 2>/dev/null || true
}

cmd_profile() {
  local name="${1:-}"
  select_profile "$name"
  require_disposable
  mkdir -p "$LOG_DIR"
  if [ "$name" = legacy-teleplan ]; then
    local province
    province=$(in_container '. /root/suite-env.sh; printf %s "${CARLOS_SUITE_PROVINCE:-}"' 2>/dev/null || true)
    [ "$province" = BC ] || die "the legacy-teleplan profile is for a BC install (this one is '${province:-unknown}')"
  fi
  in_container "
    set -e
    P=/etc/carlos-emr/carlos.properties
    $(profile_edit "$name")
    carlos-ctl restart" >"$LOG_DIR/profile-$name.log" 2>&1 || die "switching to profile $name failed; see $LOG_DIR/profile-$name.log"
  wait_front_door
  say "profile $name: ${PROFILE_KEY:+$PROFILE_KEY=$PROFILE_VALUE, }the application was restarted"
}

main() {
  local cmd="${1:-}"
  [ "$#" -gt 0 ] && shift
  case "$cmd" in
    up) cmd_up ;;
    upgrade) cmd_upgrade "$@" ;;
    suite) cmd_suite "$@" ;;
    audit) cmd_audit "$@" ;;
    profile) cmd_profile "$@" ;;
    shell) require_disposable; docker exec -it "$CONTAINER" bash ;;
    down) require_disposable; docker rm -f "$CONTAINER" >/dev/null && say "removed $CONTAINER" ;;
    print-preseed) preseed ;;
    print-suite-province) suite_province; echo ;;
    print-profile-edit) profile_edit "${1:-}" ;;
    cgroup-mode) cgroup_mode ;;
    -h|--help|help|'') usage ;;
    *) usage >&2; exit 2 ;;
  esac
}

main "$@"
