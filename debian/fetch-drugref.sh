#!/bin/sh
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
# Fetch the DrugRef2 source for the carlos-emr-drugref binary package.
#
#   debian/fetch-drugref.sh <ref> <destdir> [<release-tag>]
#
# Kept out of debian/rules so an air-gapped builder can replace it. (The
# DRUGREF_SRC=/path/to/checkout escape hatch is honoured by debian/rules
# itself, which then never invokes this script — nothing here reads it.)
#
# debian/rules passes <release-tag>, the pin's tag=, only when it builds the
# pinned ref. The checkout must then be that release: once the tag is
# published it must name exactly <ref>, and until then <ref> must be on
# drugref2026's default branch, so a pin can never ship a commit that only a
# pull request branch holds (the pin before DrugRef 1.0.0 named one: the stacked
# drugref2026 #19/#20 work had merged into their base branches, not master).
set -eu

command -v git >/dev/null 2>&1 || {
    echo "fetch-drugref: git is not installed (it is in Build-Depends; for an offline build export DRUGREF_SRC or DRUGREF_WAR instead)" >&2
    exit 1
}

ref="$1"
dest="$2"
tag="${3:-}"
repo="${DRUGREF_REPO:-https://github.com/carlos-emr/drugref2026.git}"

verify_release() {
    head="$(git -C "$dest" rev-parse HEAD)"
    # ls-remote, not a failed fetch, decides "unpublished": a network error
    # must fail the build rather than skip the tag check.
    listed="$(git ls-remote "$repo" "refs/tags/$tag")"
    if [ -n "$listed" ]; then
        git -C "$dest" fetch --quiet "$repo" "+refs/tags/$tag:refs/tags/$tag"
        tagged="$(git -C "$dest" rev-parse "refs/tags/$tag^{commit}")"
        if [ "$tagged" != "$head" ]; then
            echo "fetch-drugref: DrugRef release $tag is commit $tagged, but debian/drugref.pin builds $head; pin the commit the release names" >&2
            exit 1
        fi
        echo "DrugRef release $tag verified at $head"
        return
    fi
    # Not published yet: build the pinned commit only if the default branch
    # holds it, and say that the release itself is still unchecked.
    git -C "$dest" fetch --quiet "$repo" HEAD
    if ! git -C "$dest" merge-base --is-ancestor "$head" FETCH_HEAD; then
        echo "fetch-drugref: $head is not on drugref2026's default branch; pin a commit the default branch holds" >&2
        exit 1
    fi
    echo "WARNING: DrugRef release $tag is not published yet; building $head from drugref2026's default branch" >&2
}

if [ -d "$dest/.git" ]; then
    # An existing checkout must still land on the CURRENT pin: exiting early
    # here meant an incremental build silently packaged whatever revision the
    # previous build fetched, even after debian/drugref.pin moved.
    echo "updating existing DrugRef2 checkout at $dest to $ref"
    # Detach to FETCH_HEAD when the scoped fetch succeeds: fetching a URL
    # updates no local refs, so `checkout --detach <branch>` resolved the
    # STALE clone-time branch tip and silently packaged the old revision.
    # (A sha ref is unaffected either way; branch/tag refs need this.)
    # --force and clean: $dest belongs to the build (a fresh fetch deletes it
    # outright), and an edit or a stray file left in it would be built and,
    # for the pinned ref, stamped as the release. Land on exactly the commit.
    if git -C "$dest" fetch --quiet "$repo" "$ref"; then
        git -C "$dest" checkout --quiet --force --detach FETCH_HEAD
    else
        git -C "$dest" fetch --quiet "$repo"
        git -C "$dest" checkout --quiet --force --detach "$ref"
    fi
    git -C "$dest" clean --quiet -ffdx
else
    echo "fetching DrugRef2 $ref from $repo"
    # Guard the recursive delete: an empty or root-ish $dest from a caller bug
    # must fail here, not become an rm -rf of something that matters.
    case "$dest" in
        ""|/|.|..|*/.|*/..|-*)
            echo "fetch-drugref: refusing to delete suspicious destination '$dest'" >&2
            exit 1
            ;;
    esac
    if [ ! -d "$(dirname "$dest")" ]; then
        echo "fetch-drugref: parent of '$dest' does not exist" >&2
        exit 1
    fi
    rm -rf -- "$dest"
    git clone --quiet "$repo" "$dest"
    git -C "$dest" checkout --quiet --detach "$ref"
fi

if [ -n "$tag" ]; then
    verify_release
fi
echo "drugref source at $(git -C "$dest" rev-parse HEAD)"
