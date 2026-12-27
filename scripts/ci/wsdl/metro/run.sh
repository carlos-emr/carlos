#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Run the Metro comparison on an existing package built from this checkout.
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
if (( ${#wars[@]} != 1 )) || [[ ! -d target/test-classes ]]; then
    echo 'Build one fresh WAR and compile tests with Maven package first.' >&2
    exit 1
fi
mkdir -p target/metro
out=$(mktemp -d "$PWD/target/metro/comparison.XXXXXXXX")
stage="$out/stage"
mkdir -p "$stage/classes"
trap 'rm -rf -- "$stage"' EXIT
echo "Response comparison: $out"
goal=org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath
mvn -B -ntp "$@" "$goal" -DexcludeScope=runtime -Dmdep.outputFile="$stage/extras.cp"
mvn -B -ntp "$@" -f "$probe/pom.xml" "$goal" -DincludeScope=runtime -Dmdep.outputFile="$stage/metro.cp"
mvn -B -ntp "$@" -f scripts/ci/wsdl/pom.xml "$goal" -DincludeScope=runtime -Dmdep.outputFile="$stage/easy.cp"
bash "$probe/clients/prepare.sh" "$stage" "$@"
jar --extract --file "${wars[0]}" --dir "$stage" WEB-INF/classes WEB-INF/lib
web="$stage/WEB-INF"
control="$stage/classes:target/test-classes:$web/classes:$web/lib/*:$(cat "$stage/extras.cp")"
trial=$(python3 -B "$probe/classpath.py" "$web" "$stage")
pkg=io.github.carlos_emr.carlos.webserv
bash scripts/ci/wsdl/prepare-adapter.sh "$stage" "$control"
javac -proc:none -cp "$control:$(cat "$stage/adapter.cp")" -d "$stage/classes" "$probe"/{WireProbe,CompatibilityProbe,CxfControl,LegacyClients}.java
mapfile -t runtime < <(find src/metro/java -name '*.java' -print | sort)
javac -proc:none -cp "$trial" -d "$stage/classes" "${runtime[@]}" \
    "$probe"/{MetroProbe,MetroServer,FixtureTokenValidator,MetroIngressChecks,MetroProfileChecks,OntarioClients,MetroOlisFixture,MetroEbsClients}.java
run_probe() {
    local name=$1 cp=$2 main=$3
    mkdir -p "$stage/$name"
    java -Dmetro.clients="$stage/clients" -Djava.io.tmpdir="$stage/$name" -Dhapi.home="$stage/$name" \
        -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true -Xmx2048m \
        -Djava.awt.headless=true -Duser.language=en -Duser.country=CA \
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
run_probe control "$control" CxfControl
run_probe trial "$trial" MetroProbe
mv "$web"/lib/wsdl4j-*.jar "$stage/reference.jar"
run_probe easy "$control:$(cat "$stage/api.cp"):$(cat "$stage/adapter.cp")" CxfControl
grep -HE '^(Observed startup|Generated clients:)' "$out/control.log" "$out/easy.log" "$out/trial.log"
grep -E '^(Metro |Snapshot port|OLIS dispatch)' "$out/trial.log"
python3 -B "$probe/compare.py" "$out" "${mode[@]}"
