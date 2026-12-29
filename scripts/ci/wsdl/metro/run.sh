#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Run the SOAP comparison on an existing package built from this checkout.
set -euo pipefail
cd "$(dirname "$0")/../../../.."
probe=scripts/ci/wsdl/metro
mode=()
if [[ ${1:-} == --report-only ]]; then
    mode=("$1")
    shift
fi
shopt -s nullglob
wars=(target/*.war)
if (( ${#wars[@]} != 1 )); then
    echo 'Build one fresh WAR first.' >&2
    exit 1
fi
mkdir -p target/metro
out=$(mktemp -d "$PWD/target/metro/comparison.XXXXXXXX")
stage="$out/stage"
mkdir -p "$stage/classes"
trap 'rm -rf -- "$stage"' EXIT
echo "Response comparison: $out"
goal=org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath
mvn -B -ntp "$@" "$goal" -DexcludeScope=runtime -DexcludeGroupIds=com.sun.xml.ws -Dmdep.outputFile="$stage/extras.cp"
python3 -B scripts/ci/check_service_war.py "${wars[0]}"
bash "$probe/clients/prepare.sh" "$stage" "$@"
jar --extract --file "${wars[0]}" --dir "$stage" WEB-INF/classes WEB-INF/lib WEB-INF/web.xml
web="$stage/WEB-INF"
# Keep the exact packaged provider and dependency versions with the comparison reports.
libraries=("$web"/lib/*.jar)
printf '%s\n' "${libraries[@]##*/}" | LC_ALL=C sort > "$out/libraries.txt"
trial="$stage/classes:$web/classes:$web/lib/*:$(cat "$stage/extras.cp")"
pkg=io.github.carlos_emr.carlos.webserv
# Load all application classes and Spring XML from the WAR. Only the synthetic peer
# and its fixtures belong on top of the product and test library classpaths.
fixtures=src/test/java/io/github/carlos_emr/carlos/webserv
mkdir -p "$stage/classes/wsdl"
cp src/test/resources/wsdl/{requests,responses}.properties "$stage/classes/wsdl/"
javac -proc:none -cp "$trial" -d "$stage/classes" "$probe"/{LegacyClients,SoapProbe}.java \
    "$fixtures"/{WireProbe,CompatibilityProbe,SoapServer,FixtureTokenValidator,SoapIngressChecks,SoapProfileChecks}.java
run_probe() {
    local name=$1 cp=$2 main=$3
    mkdir -p "$stage/$name"
    java -Dsoap.descriptor="$web/web.xml" -Dmetro.clients="$stage/clients" -Djava.io.tmpdir="$stage/$name" -Dhapi.home="$stage/$name" \
        -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true -Xmx2048m \
        -Djava.awt.headless=true -Duser.language=en -Duser.country=CA -Duser.timezone=UTC \
        --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED \
        -cp "$cp" "$pkg.$main" "$out/$name" "$name" > "$out/$name.log" 2>&1 || {
            tail -40 "$out/$name.log" >&2
            exit 1
        }
    local replay
    for replay in frozen live; do
        if [[ $(grep -c "^Generated clients: $replay " "$out/$name.log") != 1 ]]; then
            echo "Missing or duplicate $replay client replay for $name" >&2
            exit 1
        fi
    done
}
run_probe trial "$trial" SoapProbe
grep -E '^(Observed startup|Generated clients:|SOAP )' "$out/trial.log"
python3 -B "$probe/baseline.py" "$out"
python3 -B "$probe/compare.py" "$out" "${mode[@]}"
