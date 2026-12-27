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
tests=PublishedWsdlContractUnitTest,WsdlModelContractUnitTest,PublishedSoapWireIntegrationTest,SoapInboundHardeningIntegrationTest
tests+=,XmlWireProfileSoapIntegrationTest,AuthenticationInWSS4JInterceptorUnitTest
tests+=,EdtClientBuilderTransportUnitTest,OlisHl7AndSoapUnitTest,OlisSoapTransportIntegrationTest,OlisCredentialVaultServiceUnitTest
tests+=,OAuthRestContextIsolationUnitTest,RestServiceSurfaceRegistrationUnitTest,XmlWireProfileIntegrationTest

mvn -B -ntp "$@" -Dtest="$tests" -Dhapi.home="$stage" -Dtest.forkCount=1 -Dmaven.javadoc.skip=true package \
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

# Run the same selected tests on each classpath, including the Ministry HTTPS fixtures.
# Resolve class names first so a stale selector cannot silently drop one of the tests.
IFS=, read -r -a selected <<< "$tests"
classes=()
for test in "${selected[@]}"; do
    mapfile -t matches < <(find target/test-classes -name "$test.class")
    if (( ${#matches[@]} != 1 )); then
        echo "Expected one compiled test named $test" >&2
        exit 1
    fi
    file=${matches[0]#target/test-classes/}
    name=${file%.class}
    classes+=("${name//\//.}")
done
# Only test and provided scopes are supplied alongside WEB-INF. Retain the WAR's JAXB,
# SOAP, logging and IO libraries and add just the EasyWSDL-specific dependencies.
launcher=$(tr ':' '\n' < "$stage/easy.cp" | grep '/junit-platform-launcher-.*[.]jar$')
cp="$stage/classes:target/test-classes:$web/classes:$web/lib/*:$(cat "$stage/extras.cp"):$launcher"
# EasyWSDL's JAXB model needs BasicJAXB's runtime interfaces. Keep its unrelated
# explorer and image resources off the test path without changing the Maven artifact.
basic=$(tr ':' '\n' < "$stage/easy.cp" | grep '/hisrc-basicjaxb-runtime-.*[.]jar$')
mkdir "$stage/basic"
jar --extract --file "$basic" --dir "$stage/basic" org/jvnet/basicjaxb
easy=$(tr ':' '\n' < "$stage/easy.cp" | grep -E '/(easywsdl-|easycommons-)[^/]*[.]jar$' | paste -sd ':' -)
easy="$easy:$stage/basic"
pkg=io.github.carlos_emr.carlos.webserv
# Keep the provider separate from the JUnit launcher and linkage checks. Resolve
# it via the standard factory service file only on the trial classpath.
adapter="$stage/adapter"
mkdir -p "$adapter/META-INF/services"
printf '%s\n' "$pkg.EasyWsdlFactory" > "$adapter/META-INF/services/javax.wsdl.factory.WSDLFactory"
javac -proc:none -cp "$cp:$easy" -d "$adapter" \
    scripts/ci/wsdl/{ContractModel,EasyWsdlFactory,EasyWsdlReader,EasyWsdlWriter,PublishedLayout,SoapExtensions}.java
jar --create --file "$stage/adapter.jar" -C "$adapter" .
javac -proc:none -cp "$cp:$easy:$stage/adapter.jar" -d "$stage/classes" \
    scripts/ci/wsdl/{EasyWsdlProbe,ProviderLinkage}.java
jvm=(-Djava.io.tmpdir="$stage" -Dhapi.home="$stage" -XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true
     -Djava.awt.headless=true -Duser.language=en -Duser.country=CA -Xmx2048m
     --add-opens=java.base/java.lang=ALL-UNNAMED --add-opens=java.base/java.util=ALL-UNNAMED)
java "${jvm[@]}" -cp "$cp" "$pkg.ProviderLinkage" --control
java "${jvm[@]}" -cp "$cp" "$pkg.EasyWsdlProbe" --control "${classes[@]}"

# This is a temporary test classpath. Never package or publish the extracted API.
# Leave the WAR intact and remove the upstream implementation from the trial entirely.
legacy=("$web"/lib/wsdl4j-*.jar)
if (( ${#legacy[@]} != 1 )); then
    echo 'Expected a single reference wsdl4j JAR in the control WAR' >&2
    exit 1
fi
mv "${legacy[0]}" "$stage/reference.jar"
if [[ -n "${WSDL_API_JAR:-}" ]]; then
    api="$WSDL_API_JAR"
else
    api="$stage/api"
    mkdir "$api"
    jar --extract --file "$stage/reference.jar" --dir "$api" javax/wsdl
    echo 'Using the existing javax.wsdl API from the control for this local trial only'
fi
trial="$cp:$api:$easy:$stage/adapter.jar"
java "${jvm[@]}" -cp "$trial" "$pkg.ProviderLinkage" --trial
java "${jvm[@]}" -cp "$trial" "$pkg.EasyWsdlProbe" --trial "${classes[@]}"
