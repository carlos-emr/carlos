<!-- Copyright 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->

# CARLOS JSTL subset 1.0.0

Tomcat 11 supplies the Servlet, JSP and EL APIs. CARLOS packages one library for
core, formatting and functions, including validators. This is a subset, with no
claim of Jakarta Tags conformance. See [#7607](https://github.com/carlos-emr/carlos/issues/7607).

## Provenance

[archives.sha256](archives.sha256) pins the four Maven Central paths and SHA-256
digests. [SHA256SUMS](SHA256SUMS) groups the input files by archive and pins each
entry before transformation. **Every listed entry has an Apache License 2.0
header**, including the two property files and the three TLDs. We rely on the
individual grants. The Eclipse projects' distribution-level EPL terms and
conditional secondary licenses were not used to select files.

| Upstream | Selection |
| --- | --- |
| Jakarta Tags API 3.0.2 sources | 10 Java files in core and fmt |
| GlassFish JSTL 3.0.1 sources | 56 Java files and both Resources bundles |
| Apache TomEE taglibs-shade 10.3.0 sources | JstlBaseTLV, JstlCoreTLV, JstlFmtTLV, UrlUtil, XmlUtil |
| Apache TomEE taglibs-shade 10.3.0 binary | Only META-INF/c.tld, fmt.tld, fn.tld |

[LICENSE](LICENSE) and the opening of [NOTICE](NOTICE) come from TomEE's
META-INF/LICENSE and META-INF/NOTICE. NOTICE also collects the selected files'
copyright lines. The separate BCEL notice concerns excluded code. No upstream
class files, module descriptor, SQL/XML tags, old EL parser, Xalan or BCEL are
copied. The GlassFish handlers preserve parameter encoding, including lowercase
hex and literal punctuation. TomEE supplies validators without the old parser.

The 71 Java sources and two bundles are unchanged. For each descriptor, the
original bytes become `*-old.tld`. A copy under the original filename carries a
modification notice and changes the URI prefix from
`http://java.sun.com/jsp/jstl/` to `jakarta.tags.`. The JAR includes both
manifests, the license and the combined notice in META-INF.

## Reproduce and update

From the repository root, use Python 3.11+ and OpenJDK 25 (initial build
25.0.3). Maven resolves the three provided APIs recorded in build.py. Their
SHA-512 pins come from the release checksum list. Rebuilding uses no network
once the archives and APIs are present.

```sh
mvn -B -ntp se.vandmo:dependency-lock-maven-plugin:check
inputs=$(mktemp -d)
while read -r digest path; do
  curl -fsSL "https://repo.maven.apache.org/maven2/$path" -o "$inputs/${path##*/}" || exit 1
done < third-party/jstl/archives.sha256
python3 third-party/jstl/build.py "$inputs"
```

The default compares every byte with the [local Maven artifact](../../local_repo/io/github/carlos_emr/carlos-jstl/1.0.0/).
The SHA-256 for 1.0.0 is `2a4b980d050edd770427920b7add2058d63380e15df09bfe06ade07e2083263e`.
Normal builds resolve this exact artifact so Maven, Jasper, test fixtures, the
WAR and the release CycloneDX SBOM all see the same dependency. The POM records
the three upstream versions and Apache license. The release runs
`scripts/ci/transaction_sbom.py` to verify the selected artifact hash and supply that
metadata even when CycloneDX cannot retrieve the local POM. Verify the generated inventory
contains one `io.github.carlos_emr:carlos-jstl` and neither former artifact.

1. Review upstream releases, file diffs, licenses and notices. Update both
   manifests from independently verified inputs. Preserve attribution and mark
   any edits. Never add a complete upstream archive to the application.
2. Bump the subset version in build.py, the local POM and directory, project
   dependency, packaging checks, SBOM script and fixtures. Run the command above with
   `--write` to generate the JAR, then repeat without it. Maven's recording audit
   also requires legacy repository sidecars. In the artifact directory run
   `for f in *.jar *.pom; do sha1sum "$f" | cut -d" " -f1 > "$f.sha1"; done`.
   Trust rests on SHA-256 and SHA-512. Stage local_repo files with `git add -f`.
3. Regenerate the dependency lock and follow the [trusted checksum procedure](../../docs/maven-trusted-checksums.md).
   Review the graph, [WAR checks](../../docs/container-provided-apis.md),
   `mvn test`, `mvn clean package -Pjspc`, and the deployed
   `scripts/el-jstl-pages-playwright-checks.js` before release.

## Deployment and rollback

Audit local JSPs and shared Tomcat libraries before upgrading. Both URI families
work for core, fmt and functions. Migrate custom SQL/XML tags and dependencies
on omitted API classes before rollout. Do not install another JSTL provider.
For rollback, redeploy the previous complete WAR or package and clear stale
compiled JSPs while Tomcat is stopped. For a source rollback revert the subset,
POM, pins, fixtures and checks together. Restoring GlassFish also restores
[embedded Xalan](../../docs/security/jstl-shaded-xalan.md). Keep the independent
standalone serializer removal (#7635).
