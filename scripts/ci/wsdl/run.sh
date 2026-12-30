#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Build the application and replay its public contracts without any external services.
set -euo pipefail
cd "$(dirname "$0")/../../.."
tests=PublishedWsdlContractUnitTest,WsdlModelContractUnitTest,PublishedSoapWireIntegrationTest,SoapInboundHardeningIntegrationTest
tests+=,OntarioEbsContractUnitTest,EdtClientBuilderTransportUnitTest,EbsTransportPolicyUnitTest,OlisSoapTransportIntegrationTest
tests+=,XmlWireProfileIntegrationTest,XmlWireProfileSoapIntegrationTest,SessionRestSecurityIntegrationTest,OAuthAuthorizeHardeningIntegrationTest
mvn -B -ntp "$@" -Dtest="$tests" -Dhapi.home="$PWD/target" -Dtest.forkCount=1 -Dmaven.javadoc.skip=true package \
    org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath -DincludeScope=test -Dmdep.outputFile=target/wsdl-test.cp
shopt -s nullglob
wars=(target/*.war)
test "${#wars[@]}" -eq 1
python3 -B scripts/ci/test_check_service_war.py
python3 -B scripts/ci/wsdl/providers.py target/wsdl-test.cp "${wars[0]%.war}/WEB-INF"
bash scripts/ci/wsdl/metro/run.sh "$@"
