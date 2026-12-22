# Pinned Maven downloads (trusted checksums)

A CARLOS release refuses any file Maven downloads unless its SHA-512 is on a list committed to
this repository. That covers dependencies, plugins, plugins' dependencies, parent POMs and
imported BOMs. The check uses Maven Resolver's
[trusted checksums](https://maven.apache.org/resolver/expected-checksums.html), available from
Maven 3.9; the Ubuntu 26.04 build images ship 3.9.12.

| List | Built by | Enforced in |
| --- | --- | --- |
| `.mvn/checksums/checksums.sha512` | the CARLOS WAR and SBOM | `publish-release.yml` (release WAR and SBOM), `maven-project.yml` (*Build project (no tests)*, on every pull request), `debian/rules` (source package builds, so also `package-smoke.yml`) |
| `debian/drugref-maven-checksums/checksums.sha512` | DrugRef at `debian/drugref.pin` | `debian/rules` when it fetches the pinned DrugRef (`deb-packages.yml`, `package-smoke.yml`); not for a developer's `DRUGREF_SRC` |

`python3 scripts/maven_trusted_checksums.py args carlos|drugref` prints the flags those builds
pass to Maven. `scripts/ci/test_maven_trusted_checksums.py` checks that each of those builds
passes them, and that the lists are well formed.

## Why

`dependencies-lock.json` pins the WAR's own dependencies by hash, but not the Maven plugins that
compile, package and describe it. Those plugins run inside the release job, which can publish
and attest a release. That was why release builds never used the Google Cloud mirror of Central,
so a Central HTTP 429 failed the release.

With every file pinned, it no longer matters which server delivers it. A file from Central, from a
mirror of Central, from a repository a POM names (Shibboleth, JBoss), or from a restored CI cache
either has the recorded bytes or fails the build.

## Waiting out Central rate limiting

The release builds run Maven through `scripts/release-maven/mvn`:

- When a Central download fails with HTTP 429 or 5xx before any test has started, it runs the same
  command again after a wait of 1, 2 and 4 minutes, then every 5. What was already downloaded stays
  in the local repository.
- After 10 minutes of waiting (`CARLOS_RELEASE_MAVEN_CENTRAL_WAIT`, in seconds), it continues through
  the Google Cloud mirror (`scripts/release-maven/central-mirror-settings.xml`), only for a command
  that enforces the pinned list above. A command without it, such as `debian/rules` building a
  developer's `DRUGREF_SRC`, only ever waits on Central.
- It stops waiting after 25 minutes (`CARLOS_RELEASE_MAVEN_TOTAL_WAIT`). Then re-run the job; never
  move or re-tag.
- Any other failure, a 404 included, is returned at once and never repeated.

`publish-release.yml` puts it first on the release container's `PATH`; `deb-packages.yml` does the
same for `dpkg-buildpackage`, whose `debian/rules` runs a bare `mvn`, and runs it without the job's
GitHub and OIDC tokens. Both jobs allow 90 minutes. The CI wrapper
(`.github/actions/dev-container/bin/mvn`) is separate: it retries once through the mirror without the
pinned list, and the release workflows never use it (`scripts/ci/test_release_maven_wrapper.py`,
`test_ci_maven_rate_limit.py`).

## What a failure looks like

```
[ERROR] ... Missing from summaryFile trusted checksum(s) [SHA-512] for artifact se.vandmo:dependency-lock-maven-plugin:jar:1.1.1
[ERROR] ... Artifact org.springframework:spring-framework-bom:pom:7.0.11 trusted checksum mismatch: summaryFile=2f9a0...; calculated=...
```

- **Missing**: a dependency, plugin or BOM was added or bumped and the list was not recorded
  again. Record it (below).
- **Mismatch**: the bytes differ from the recorded ones. Do **not** re-record to make this go
  away. Find out first which server delivered the file and why it differs from what Central
  published.

The check also applies to files already in the local repository, so a tampered cache entry fails
the same way.

## Recording the list again

After any change that adds or bumps a Maven dependency, plugin or BOM (including a Dependabot
pull request and `make lock`), record the list again with JDK 25 and Maven 3.9:

```bash
python3 scripts/maven_trusted_checksums.py record carlos --check-mirror
```

```bash
python3 scripts/maven_trusted_checksums.py record drugref --check-mirror
```

Record `drugref` after moving `debian/drugref.pin` or `debian/drugref-dependencies-lock.json`.

`record`:

1. builds the same goals as the release, from an empty local repository and with an empty
   `settings.xml`, so no personal mirror is used. For `carlos` those are the lock check,
   `clean package war:exploded` and the CycloneDX SBOM; for `drugref`, the `debian/rules` build;
2. audits the result. Every downloaded file must be on the new list, and each file's SHA-1 must
   equal the `.sha1` that the repository serving it published;
3. with `--check-mirror`, builds again from a second empty repository through the Google Cloud
   mirror of Central (`.github/actions/dev-container/maven-alternate-central-settings.xml`)
   with the new list enforced, so a second source must deliver identical bytes;
4. only then replaces the committed list.

Review the diff like a lock file. It should add and remove only the artifacts the change was meant
to move. A changed hash for an unchanged path is a mismatch (above), never routine.

The first list was recorded with Temurin 25.0.5.1+2 and Maven 3.9.12, the release
builder's versions: 1,603 artifacts for CARLOS. All matched their repositories' published SHA-1,
and the Google Cloud mirror delivered identical bytes for every one.

## Not covered

- Maven itself and the JDK. They come from the digest-pinned base image and the signed Ubuntu
  archive, not from Maven repositories.
- Maven runs outside the builds above: tests, Sonar, SpotBugs, CDS harnesses. Their extra plugins
  (Surefire providers, JaCoCo, scanners) are not on the list, and those runs do not publish
  anything.
- `maven-metadata.xml`. The release builds resolve no version ranges or snapshots, so they
  download none; a build that needed one would have to resolve it before any pinned download.
