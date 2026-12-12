#!/bin/bash
# Copyright (C) 2026 CARLOS Contributors
# SPDX-License-Identifier: GPL-2.0-or-later
# Build the ModSecurity backport with Ubuntu's compiler and library dependencies.
set -euo pipefail

here=$(cd -- "$(dirname -- "$0")" && pwd)
# shellcheck source=modsecurity.pin
. "$here/modsecurity.pin"

if [[ $# != 1 ]]; then
    echo "Usage: $0 <output directory>" >&2
    exit 2
fi
if [[ $(dpkg-architecture -qDEB_HOST_ARCH) != amd64 ]] || ! (
    . /etc/os-release
    [[ $ID == ubuntu && $VERSION_ID == 26.04 ]]
); then
    echo 'build-modsecurity: expected Ubuntu 26.04 amd64' >&2
    exit 1
fi

mkdir -p -- "$1"
output=$(realpath -- "$1")
build=$(mktemp -d)
trap 'rm -rf -- "$build"' EXIT
cd -- "$build"

fetch() {
    local url=$1 file=$2 sha256=$3
    curl --fail --silent --show-error --location --proto '=https' --retry 3 \
        --max-time 180 --output "$file" "$url"
    printf '%s  %s\n' "$sha256" "$file" | sha256sum --check --strict
}

source=modsecurity-$upstream_version
orig=modsecurity_$upstream_version.orig.tar.gz
packaging=modsecurity_$packaging_version.debian.tar.xz
fetch "https://github.com/owasp-modsecurity/ModSecurity/releases/download/v$upstream_version/modsecurity-v$upstream_version.tar.gz" \
    "$orig" "$upstream_sha256"
fetch "https://archive.ubuntu.com/ubuntu/pool/universe/m/modsecurity/$packaging" \
    "$packaging" "$packaging_sha256"
mkdir "$source"
tar -xzf "$orig" --strip-components=1 -C "$source"
tar -xJf "$packaging" -C "$source"

cd "$source"
{
    printf 'modsecurity (%s) resolute; urgency=high\n\n' "$deb_version"
    printf '  * Backport upstream ModSecurity %s for CVE-2026-52747 and CVE-2026-104269.\n\n' "$upstream_version"
    printf ' -- CARLOS EMR Maintainers <michael@maplecreekmedical.ca>  Fri, 11 Dec 2026 00:00:00 +0000\n\n'
    cat debian/changelog
} > debian/changelog.new
mv debian/changelog.new debian/changelog
dpkg-buildpackage -us -uc -b

# Ubuntu's nginx connector depends on the development package, which in turn
# requires the exact library version. Both must be delivered together.
packages=()
for name in libmodsecurity3t64 libmodsecurity-dev; do
    file="../${name}_${deb_version}_amd64.deb"
    [[ $(dpkg-deb -f "$file" Package) == "$name" ]]
    [[ $(dpkg-deb -f "$file" Version) == "$deb_version" ]]
    [[ $(dpkg-deb -f "$file" Architecture) == amd64 ]]
    packages+=("$file")
done
cp -- "${packages[@]}" "$output/"
