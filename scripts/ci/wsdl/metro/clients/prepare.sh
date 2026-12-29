#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Compile the frozen clients once. Each server gets exactly the same stubs and runtime.
set -euo pipefail
work="$1/clients"
shift
dir=scripts/ci/wsdl/metro/clients
mkdir -p "$work/src" "$work/classes"
mvn -B -ntp "$@" -f "$dir/pom.xml" org.apache.maven.plugins:maven-dependency-plugin:3.11.0:build-classpath \
    -DincludeScope=runtime -Dmdep.outputFile="$work/runtime.cp"
cp=$(cat "$work/runtime.cp")
java -cp "$cp" "$dir/Generate.java" "$work/src" src/main/resources/wsdl/published/*.wsdl
javac -proc:none -cp "$cp" -d "$work/classes" "$dir/ClientProbe.java" "$work"/src/clients/*/*.java
