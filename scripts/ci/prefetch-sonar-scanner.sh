#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
set -euo pipefail

# Run outside the project with Maven's default Central repository. The build
# mirror shares Central's cache ID, so start with a clean Maven home and copy
# the resolved plugin and dependencies over any cached copies only on success.
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cd "$work"
export MAVEN_OPTS="${MAVEN_OPTS:-} -Duser.home=$work"

# The plugin's help goal loads the same classpath as sonar without a project,
# credentials, or a scanner engine download. Keep successful downloads on retry.
ansi=$'\033''\[[0-9;]*m'
error="^(${ansi})*\[(${ansi})*ERROR(${ansi})*\]"
central='https?://(repo\.maven\.apache\.org|repo1\.maven\.org)/maven2'
rate_limit='(status( code)?:?[[:space:]]+429|HTTP(/[0-9.]+)?[[:space:]]+429|429[[:space:]]+Too Many Requests)([^0-9]|$)'
for delay in 2 4 8 0; do
  if mvn -B -U -ntp -itr \
      -Daether.connector.http.retryHandler.intervalMax=10000 \
      -Dmaven.wagon.httpconnectionManager.maxBackoffSeconds=10 \
      "org.sonarsource.scanner.maven:sonar-maven-plugin:${SONAR_SCANNER_VERSION:?}:help" >fetch.log 2>&1; then
    cp -a .m2/repository/. "$HOME/.m2/repository/"
    exit 0
  else
    status=$?
  fi
  cat fetch.log
  if (( delay == 0 )) || ! grep -Eiq "${error}.*Could not transfer (artifact|metadata) .*${central}.*${rate_limit}" fetch.log; then
    exit "$status"
  fi
  echo "::warning::Maven Central rate-limited the SonarCloud scanner fetch. Retrying in ${delay}s."
  sleep "$delay"
done
