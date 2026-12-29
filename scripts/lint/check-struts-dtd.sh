#!/bin/bash
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
# Refuse Apache Struts anywhere in the application: its configuration, its classes, its tags and its libraries.
#
# CARLOS answers every page through Spring MVC (docs/web-pages.md). A file that brings Struts back could compile
# on a developer's machine and then do nothing, or answer addresses past the checks of the page servlet.
# The file keeps its old name because the CI workflow calls it.
set -euo pipefail
cd "${1:-$(dirname "$0")/../..}"

[ -f pom.xml ] && [ -d src/main ] || { echo "FAIL: $PWD is no CARLOS checkout, so nothing was checked."; exit 2; }

found=0
refuse() { # refuse <what it is> <the places>
    [ -z "$2" ] && return
    echo "FAIL: $1"
    sed 's/^/      /' <<<"$2"
    found=1
}
# grep answers 1 when nothing matches, which this check hopes for, and 2 when it could not look.
search() { grep -rnE "$@" || [ $? = 1 ]; }

configuration=$(find src -name 'struts*.xml' -o -name 'struts*.properties' -o -name 'xwork*.xml')
classes=$(search --include='*.java' '^\s*import\s+(static\s+)?(org\.apache\.struts|com\.opensymphony\.|ognl\.)' src)
pages=$(search --include='*.jsp' --include='*.jspf' --include='*.tag' --include='*.xml' \
    'org\.apache\.struts2|com\.opensymphony\.|uri\s*=\s*"/?struts' src)
libraries=$(search '<(groupId>org\.apache\.struts|artifactId>struts)' pom.xml)

refuse "Struts configuration; the address of a page stands on its controller" "$configuration"
refuse "a Struts class in Java code" "$classes"
refuse "a Struts class or tag library in a page or a configuration file" "$pages"
refuse "a Struts library in the build file" "$libraries"
[ "$found" = 0 ] || exit 1
echo "No Struts: PASS"
