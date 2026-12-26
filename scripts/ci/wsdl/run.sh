#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Run the published contract suite on the WAR's classes with and without the experimental adapter.
set -euo pipefail
cd "$(dirname "$0")/../../.."
out="$PWD/target/wsdl-probe"
mkdir -p "$out"
stage=$(mktemp -d "$out/run.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
classpath_goal=org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath
tests=PublishedWsdlContractUnitTest,PublishedSoapWireIntegrationTest,SoapInboundHardeningIntegrationTest
tests+=,XmlWireProfileSoapIntegrationTest,AuthenticationInWSS4JInterceptorUnitTest
tests+=,EdtClientBuilderTransportUnitTest,OlisHl7AndSoapUnitTest,OlisSoapTransportIntegrationTest,OlisCredentialVaultServiceUnitTest
tests+=,OAuthRestContextIsolationUnitTest,RestServiceSurfaceRegistrationUnitTest,XmlWireProfileIntegrationTest

mvn -B -ntp "$@" -Dtest="$tests" -Dtest.forkCount=1 -Dmaven.javadoc.skip=true package \
    "$classpath_goal" -DincludeScope=test -Dmdep.outputFile="$stage/test.cp"
mvn -B -ntp "$@" "$classpath_goal" -DexcludeScope=runtime -Dmdep.outputFile="$stage/extras.cp"
mvn -B -ntp "$@" -f scripts/ci/wsdl/pom.xml "$classpath_goal" -DincludeScope=runtime \
    -Dmdep.outputFile="$stage/easy.cp"

shopt -s nullglob
wars=(target/*.war)
if (( ${#wars[@]} != 1 )); then
    echo "Expected one CARLOS WAR in target. Check for stale artifacts." >&2
    exit 1
fi
jar --extract --file "${wars[0]}" --dir "$stage" WEB-INF/classes WEB-INF/lib
web="$stage/WEB-INF"
python3 scripts/ci/wsdl/providers.py "$stage/test.cp" "$stage/easy.cp" "$web"

# Supply only test and provided scopes (including embedded Tomcat) alongside the packaged
# application. Use CARLOS's JAXB, activation, logging and IO versions in both runs.
cp="$stage/classes:target/test-classes:$web/classes:$web/lib/*:$(cat "$stage/extras.cp")"
easy=$(tr ':' '\n' < "$stage/easy.cp" | grep -E '/(easywsdl-|easycommons-|hisrc-basicjaxb-|xmlunit-)[^/]*\.jar$' | paste -sd ':' -)
javac -proc:none -cp "$cp:$easy" -d "$stage/classes" scripts/ci/wsdl/*.java
main=io.github.carlos_emr.carlos.webserv.EasyWsdlProbe
jvm=(-Djava.io.tmpdir="$stage" -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true -Duser.language=en -Duser.country=CA)
java "${jvm[@]}" -cp "$cp" "$main" --control
java "${jvm[@]}" -cp "$cp:$easy" "$main"
