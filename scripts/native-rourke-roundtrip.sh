#!/usr/bin/env bash
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
# Usage: scripts/native-rourke-roundtrip.sh MOUNT_ROOT [rourke-2017 ...]
# Without explicit IDs this verifies all five installed packages. Requires JDK 25
# and the compiled classes and Jackson libraries from a packaged CARLOS WAR. No database is used.
set -euo pipefail
if (( $# == 0 )); then
    printf 'Usage: %s MOUNT_ROOT [rourke-2017 ...]\n' "$0" >&2
    exit 2
fi
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
jdk=${JAVA_HOME:+$JAVA_HOME/bin/}
lib=${CARLOS_LIB:-}
shopt -s nullglob
if [[ -z "$lib" ]]; then
    matches=("$root"/target/carlos-*/WEB-INF/lib)
    if (( ${#matches[@]} != 1 )); then
        echo 'Set CARLOS_LIB to the exploded WAR WEB-INF/lib directory.' >&2
        exit 2
    fi
    lib=${matches[0]}
fi
# Exercise the exact loader from the selected build. Compiling the application from
# source with only Jackson would pull in controller and persistence dependencies.
compiled=${CARLOS_CLASSES:-"$lib/../classes"}
if [[ ! -f "$compiled/io/github/carlos_emr/carlos/form/structured/service/NativeQuestionnaire.class" ]]; then
    printf 'Set CARLOS_CLASSES to the matching exploded WAR WEB-INF/classes directory.\n' >&2
    exit 2
fi
classpath=$compiled
for library in jackson-annotations jackson-core jackson-databind; do
    matches=("$lib/$library"-*.jar)
    if (( ${#matches[@]} != 1 )); then
        printf 'Need one %s library in CARLOS_LIB.\n' "$library" >&2
        exit 2
    fi
    classpath="${classpath:+$classpath:}${matches[0]}"
done
classes=$(mktemp -d)
trap 'rm -rf -- "$classes"' EXIT
"${jdk}javac" --release 25 -Xlint:all -Werror -cp "$classpath" \
    -proc:none -d "$classes" "$root/scripts/ci/NativeRourkeRoundTrip.java"
"${jdk}java" -cp "$classes:$classpath" io.github.carlos_emr.carlos.form.structured.service.NativeRourkeRoundTrip "$@"
