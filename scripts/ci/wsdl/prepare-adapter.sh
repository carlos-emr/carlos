#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Prepare a temporary service provider for either comparison. The control still
# needs the reference JAR until it has completed its own wire replay.
set -euo pipefail
shopt -s nullglob
stage=$1
cp=$2
web="$stage/WEB-INF"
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
# This is a temporary test classpath. Never package or publish the extracted API.
legacy=("$web"/lib/wsdl4j-*.jar)
if (( ${#legacy[@]} != 1 )); then
    echo 'Expected a single reference wsdl4j JAR in the control WAR' >&2
    exit 1
fi
if [[ -n "${WSDL_API_JAR:-}" ]]; then
    api="$WSDL_API_JAR"
else
    api="$stage/api"
    mkdir "$api"
    jar --extract --file "${legacy[0]}" --dir "$api" javax/wsdl
    echo 'Using the existing javax.wsdl API from the control for this local trial only'
fi
printf '%s' "$easy:$stage/adapter.jar" > "$stage/adapter.cp"
printf '%s' "$api" > "$stage/api.cp"
