# CARLOS Release Process

CARLOS uses Calendar Versioning (CalVer), protected maintenance branches, and
immutable GitHub releases. This document is the source of truth for selecting a
target branch, preparing a release, creating tags, and forwarding fixes.

## Version format

Exact release versions and tags use the same value:

```text
YYYY.MM.PATCH[-alphaN|-betaN|-rcN]
```

Working snapshot versions append `-SNAPSHOT` to the intended exact version:

```text
YYYY.MM.PATCH[-alphaN|-betaN|-rcN]-SNAPSHOT
```

Examples are `2026.08.0-alpha2`, `2026.08.0-rc1`, `2026.08.0`, and
`2026.08.1`. This is CalVer rather than strict Semantic Versioning: the year
and zero-padded month identify the release train, `PATCH` identifies a stable
maintenance release, and the optional qualifier identifies a prerelease.

Ongoing work always uses the next intended version with `-SNAPSHOT` and an SCM
tag of `HEAD`. Published commits use an exact version and an SCM tag identical
to the release tag. Snapshots are never tagged or published.

## Branch roles

| Branch | Purpose | Version state |
| --- | --- | --- |
| `develop` | Default integration branch for the next release train | Next `YYYY.MM.0-SNAPSHOT` |
| `release/YYYY.MM` | Stabilization and supported fixes for one release train | Next prerelease or patch `-SNAPSHOT` |
| `main` | Published releases for the current release train | Exact, non-SNAPSHOT release |

Normal features and fixes target `develop`. A high-priority bug or security fix
for a supported release starts from and targets its `release/YYYY.MM` branch.
Release-preparation PRs are the only application changes that target `main`.
All protected branches require a reviewed pull request.

`main` is not an integration branch and never moves to a `-SNAPSHOT` version.
Release-infrastructure or documentation corrections may land there when they
are required to operate the release process, but those commits are not releases
and must not be tagged with an existing version. Application development stays
on `develop` or the applicable maintenance branch.

For example, while 2026.08 is being stabilized and 2026.09 is under active
development, the intended states are:

| Branch | Example state |
| --- | --- |
| `develop` | `2026.09.0-SNAPSHOT`, SCM tag `HEAD` |
| `release/2026.08` | `2026.08.0-alpha3-SNAPSHOT`, SCM tag `HEAD` |
| `main` | Exact most recently promoted 2026.08 release metadata |

Advancing a maintenance branch to its next snapshot is bookkeeping for future
work; it does not by itself justify publishing that prerelease. Before the
stable release, the planned snapshot may advance through alpha, beta, or release
candidate identifiers. After `2026.08.0` is stable, the next maintenance version
is `2026.08.1-SNAPSHOT`, published later as `2026.08.1`.

While a release train is current, each alpha, beta, release candidate, and
stable release is promoted from its maintenance branch to `main` and tagged on
the resulting main commit. After `main` advances to a newer train, later patches
for an older supported train are tagged at the exact head of that train's
`release/YYYY.MM` branch.

### Changes of main that a back-merge left out

A back-merge can record `main` as merged and still keep the release version of some
files. #7462 did this on purpose, so that code removed for its licence does not come
back. Git then reads every difference as a deliberate removal. A later merge of `main`
does not bring the changes back, and promoting the branch deletes them from `main`
without a conflict. Clinics would lose fixes that they already have.

`docs/testing/release-2026.08-main-changes.json` lists what #7462 left out. **It blocks
promotion** until this command, run in a full clone, reports that nothing is missing:

```bash
python3 scripts/ci/check_main_changes.py
```

- To restore an entry, bring its behaviour back on the release branch with a test. Then
  set its `status` to `restored` and name the test files in `tests`, in the same change.
- Do not copy the files of `main`. Several of them contain code that was removed because
  it is GPL-2.0-only; that code stays removed, here and on `main`.
- `settled` gives, for each remaining path, the reason why nothing is lost.
- When a later back-merge also keeps release versions, add what it leaves out: set
  `merge` to that merge commit once the entries of the earlier one are restored. The
  command names every path that the record does not cover.

## Forward and back merges

Fixes move forward by merge so Git retains their ancestry:

1. Merge the fix into the oldest affected supported `release/YYYY.MM` branch.
2. Create an integration branch from each newer target branch.
3. Merge the older line into the integration branch with `--no-ff --no-commit`.
4. Resolve version metadata in favor of the target branch, sign off the merge
   commit, and open a PR to the target branch.

For a forward merge into `develop`, retain the newer project version on
`develop` and `project.scm.tag=HEAD`. For a merge into a newer maintenance line,
retain the planned snapshot on that line. Never allow version metadata from an
older line to move a newer line backward.

Versioned Flyway migrations require the same care. Files present in a published
tag are checksum-frozen. If two lines independently used the same migration
number, keep every published file byte-for-byte unchanged and renumber only the
unreleased migration on the newer target line. Update the migration inventories
and validate the combined common/province sequences before merging.

Do not routinely cherry-pick fixes or merge a newer release line backward into
an older one. After publishing a release from `main`, back-merge the tagged main
commit into its maintenance branch before advancing that branch to its next
snapshot. Keep `develop` on its newer snapshot during every forward merge.

Merge commits must carry a DCO sign-off. If a true forward or back merge connects
older commits that the automated DCO job cannot verify individually, an
authorized maintainer may post the exact repository fallback phrase only after
reviewing the connected history. The phrase must include the current full
40-character PR head SHA so that it approves only that exact revision:

```text
Confirming DCO sign off for all commits at <full-pr-head-sha>
```

Any subsequent push changes the PR head SHA and requires a new confirmation.
If the original PR `DCO Sign-Off` workflow already failed before the comment
was posted, rerun that failed workflow so its check result also reflects the
current attestation; the issue-comment run updates the DCO status separately.

## Supported-release fix cycle

Use this cycle for a high-priority correctness or security fix found in an alpha,
beta, release candidate, or stable supported release. Keep embargoed security
work in the private security-advisory workflow until coordinated disclosure; the
branch-target rules below apply when the fix is landed.

1. Create a topic branch from the oldest affected supported
   `release/YYYY.MM` branch, not from `main` or `develop`.
2. Implement and test the fix without removing the maintenance branch
   `-SNAPSHOT` version or changing its SCM tag from `HEAD`.
3. Open a reviewed PR back to that same maintenance branch.
4. After it merges, forward-merge the maintenance branch into each newer
   supported line and finally `develop`, preserving each target version and SCM
   metadata. Do not ask contributors to duplicate or cherry-pick the fix.
5. Continue accumulating approved fixes until the release owner chooses the
   next prerelease or patch milestone. A snapshot name is an intention, not an
   obligation to publish immediately.
6. Publish the milestone using the release preparation and tagging process
   below. Then back-merge and advance the maintenance branch to its next
   planned snapshot.

## Preparing and publishing a release

First choose the publication target:

- While the train is current on `main`, create a preparation branch from its
  `release/YYYY.MM` branch and open the preparation PR to `main`. Tag the
  resulting `main` merge commit.
- After `main` has advanced to a newer train, prepare an older supported patch
  through a PR to that older `release/YYYY.MM` branch and tag the resulting
  maintenance-branch head. Never merge an older train backward into `main`.

Then:

1. Freeze merges into the release source branch. For a promotion to `main`, run
   `python3 scripts/ci/check_main_changes.py` and stop if it reports a missing change
   (see [Changes of main that a back-merge left out](#changes-of-main-that-a-back-merge-left-out)).
2. On the preparation branch, change the Maven project version from the planned
   snapshot to the exact release and change `project.scm.tag` from `HEAD` to the
   same exact value.
3. Run and pass all required checks. Verify the CLI release named by
   `debian/carlos-ctl.pin` is published and its asset passes both integrity
   and provenance verification:

   ```bash
   cli_candidate_dir=$(mktemp -d)
   debian/fetch-carlos-ctl.sh "$cli_candidate_dir"
   python3 scripts/ci/candidate_cli_package.py verify --destination "$cli_candidate_dir"
   ```

   Run with authenticated `gh` and without `CARLOS_CTL_DEB` or
   `CARLOS_CTL_SKIP_ATTESTATION`. A green PR that used the pin's fallback
   commit validates source compatibility only; it does not establish that
   the required release asset exists. Publish the CLI release first, then
   repeat this check. Then merge the preparation PR with a merge commit into
   the publication target selected above.
4. Fetch the merged target and confirm that its head commit, `pom.xml` version,
   and SCM tag are the exact values intended for publication.
5. Create and push an annotated tag on that exact commit. For example:

   ```bash
   RELEASE_TAG=2026.08.0-alpha3
   RELEASE_COMMIT="<verified-publication-target-sha>"
   git tag -a "$RELEASE_TAG" "$RELEASE_COMMIT" -m "Release $RELEASE_TAG"
   test "$(git rev-parse "${RELEASE_TAG}^{commit}")" = "$RELEASE_COMMIT"
   git push origin "$RELEASE_TAG"
   ```

6. The tag workflow runs the full build and tests, creates a draft release with the
   WAR and CycloneDX SBOM, and dispatches the Debian build on the same tag.
7. The Debian workflow builds and attaches the application, DrugRef and pinned
   CLI packages, with checksums and attestations. It verifies the complete remote
   asset set against the tagged source and publishes that same release as its
   final step. The release stays a draft until every required asset is present.
   A build or verification failure leaves the draft available for a retry.
8. If the Debian workflow fails, rerun its failed jobs. If the draft's WAR/SBOM
   build succeeded and its Debian dispatch needs repeating, use the tag's own ref.

   ```bash
   gh workflow run deb-packages.yml --ref "refs/tags/$RELEASE_TAG" -f "tag=$RELEASE_TAG"
   ```

   The workflow verifies and publishes the completed draft automatically. The
   optional qualification route for existing frozen drafts is described in the
   [release publication guide](testing/release-publication.md).
9. Confirm the prerelease/latest classification and asset attestations, then
   unfreeze the source branch.
10. If publication occurred from `main`, back-merge the tagged commit into its
   maintenance branch. Advance that branch to the next planned snapshot through
   a reviewed PR, then forward-merge the maintenance branch into newer lines.
   If publication occurred directly from an older maintenance branch, advance
   that branch to its next snapshot and forward-merge it in the same way.

Release tags are permanent declarations. They are annotated, protected, never
moved, deleted, or reused, and never serve as mutable aliases such as `latest`.
If publishing fails because of infrastructure, rerun the workflow for the same
tag. If the tagged code is defective, leave the tag unpublished and prepare the
next version identifier.

For a retry, dispatch the release workflow with the existing tag. Do not create
a replacement tag, move the original tag, or tag a newer branch head with the
same version. The workflow accepts an ancestor only when a prior unsuccessful
tag-push run provides evidence that this is a retry of the immutable tag.
Dispatch it on the tag's own ref, for example
`gh workflow run publish-release.yml --ref refs/tags/2026.08.0-alpha3 -f tag=2026.08.0-alpha3`:
the verification jobs load the local `.github/actions/dev-container` action from
the checked-out tree, so the workflow definition and the tagged source must come
from the same ref.

## Pull-request and CI coverage

Pull requests to `develop`, `main`, and `release/*` run the repository build,
test, JSP compilation, DCO, commit-format, dependency review, database, and
security checks as applicable. On trusted same-repository PRs, SonarCloud uses
the successful H2 job’s coverage report. Ordinary documentation changes skip
Maven and SonarCloud. Guides used as test inputs and machine-readable contracts
remain in scope. Update `scripts/ci/select_maven_checks.py` when adding these
inputs. The `tests` check verifies that every selected suite passed.

New branch pushes supersede earlier matching Maven jobs and Debian smoke runs
on the same branch. An unrelated documentation push leaves a running Java build
alone. Release publication calls the full Maven suite once per protected CalVer
tag build or explicit retry, including the [font matrix](pdf-font-policy.md).
It rebuilds from the tagged commit and never publishes a snapshot.

## Build identity (About page)

The build stamp CARLOS shows on the authenticated About page is the Maven
project version of the deployed WAR (plus an optional CI job / build number),
read from `carlos-build.properties` inside the WAR. It is not a configuration
property and cannot be pinned by an operator override, and it is not shown to
unauthenticated visitors on the login page; see `docs/build-identity.md`.
A published release therefore shows its exact tag (for example
`2026.08.0-alpha11`), and a maintenance snapshot shows the `-SNAPSHOT` version.

## Release assets and verification

Each GitHub release contains:

- `carlos-VERSION.war`
- `carlos-VERSION.war.sha256`
- `carlos-VERSION-cyclonedx.json`
- `carlos-VERSION-cyclonedx.json.sha256`
- the Debian packages, each with a `.sha256` and a provenance attestation, added
  by the `Debian Packages` workflow before the release is published:
  `carlos-emr_DEBVERSION_amd64.deb` (carries the eForm renderer's x86-64
  Chromium) and `carlos-emr-drugref_DEBVERSION_all.deb`. DEBVERSION is the tag
  with every `-` written as `.` (for example `2026.08.0.alpha14`). Through
  2026.08.0-alpha13 the main package was `_all` and the renderer a real `_amd64`
  package; 2026.08.0-alpha14 through alpha17 also shipped an empty transitional
  `carlos-emr-eform-renderer_DEBVERSION_all.deb`, which is no longer built; see
  `docs/install-deb.md`.
- `carlos-ctl_CTLVERSION_all.deb` and its `.sha256`: the release of
  [carlos-emr/carlos-ctl](https://github.com/carlos-emr/carlos-ctl) that
  `debian/carlos-ctl.pin` names, downloaded, verified (checksum and
  attestation) and re-attached by the same workflow. It is attested by the
  carlos-ctl release workflow, not by this repository's: verify it with
  `--repo carlos-emr/carlos-ctl`. The `Debian Packages` workflow refuses to
  finish a release whose pinned `carlos-ctl` release does not exist yet, so
  cut the `carlos-ctl` release (and move the pin) before tagging CARLOS. The
  pin is the version a release SHIPS; `carlos-emr`'s `Depends: carlos-ctl
  (>= ...)` in `debian/control` is the oldest CLI its maintainer scripts can
  run with, and is raised only when they start using a new verb or flag.

The release WAR, SBOM and DrugRef builds accept a file from a Maven repository
only if its SHA-512 is on the committed list (`.mvn/checksums/`,
`debian/drugref-maven-checksums/`); see `docs/maven-trusted-checksums.md`. A
pull request that bumps a dependency or plugin records the list again, so the
release never meets an unlisted artifact. Those builds run Maven through
`scripts/release-maven/mvn`, which waits out a Maven Central 429 for up to 10
minutes and then continues through the Google Cloud mirror under the same list;
if downloads are still refused after 25 minutes, re-run the failed job.

GitHub source archives supplement but do not replace the compiled WAR. Verify a
download before deployment:

```bash
sha256sum --check carlos-VERSION.war.sha256
sha256sum --check carlos-VERSION-cyclonedx.json.sha256
gh attestation verify carlos-VERSION.war --repo carlos-emr/carlos
gh attestation verify carlos-VERSION-cyclonedx.json --repo carlos-emr/carlos
gh attestation verify carlos-emr_DEBVERSION_amd64.deb --repo carlos-emr/carlos
gh attestation verify carlos-ctl_CTLVERSION_all.deb --repo carlos-emr/carlos-ctl
```

Alpha, beta, and release-candidate versions are GitHub prereleases. Only stable
versions may be marked as the latest release. Published releases and their tags
and assets are immutable.

## Support and retirement

The active release line and any explicitly supported maintenance lines receive
high-priority security and correctness fixes. Document support changes in
`SECURITY.md`. Retire a maintenance branch only after its support window ends;
historical tags and releases remain available permanently.
