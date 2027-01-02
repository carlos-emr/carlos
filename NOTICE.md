# CARLOS EMR - Project Notice

<!-- The following identifiers cover this document only. -->
<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: GPL-3.0-or-later -->

## Project Identity

CARLOS (Clinical Assisting Recording Ledger Open Source) is an independent
open-source electronic medical records system. This project is developed and
maintained by the CARLOS community.

## Project Heritage

This codebase has evolved through multiple open-source projects:
- **CARLOS** (2026-present) - Current independent project
- **OpenO EMR** - Intermediate fork
- **OSCAR McMaster** - Original project (2001-2020)

## 2025-2026 Fork Transition

As part of establishing CARLOS as an independent project, the codebase underwent
namespace reorganizations through multiple forks:
- `org.oscarehr.*` → `ca.openosp.openo.*` (OpenO EMR fork)
- `ca.openosp.openo.*` → `io.github.carlos_emr.carlos.*` (CARLOS fork)

These changes touched most source files but represent structural reorganizations
rather than functional modifications of individual files.

## Copyright & Attribution

This software contains code from multiple contributors over 20+ years:

- Department of Family Medicine, McMaster University (2001-2020)
- Centre for Research on Inner City Health, St. Michael's Hospital, Toronto (2005-2012)
- OSCARservice, OpenSoft System (2006-2016)
- Peter Hutten-Czapski (2007-2026+)
- Indivica Inc. (2008-2012)
- PeaceWorks Technology Solutions (2011-2012)
- University of Victoria, Department of Computer Science (2013-2015)
- KAI Innovations Inc. (2014-2015)
- The Pharmacists Clinic, University of British Columbia (2015-2019)
- Magenta Health (2024+)
- OpenOSP and the OpenO EMR contributors (2025-2026)
- CARLOS Contributors (2026+)
- And many other contributors

Dates are mostly taken from the copyright notices and may not reflect contribution spans.
All original copyright notices are preserved in source files as required by
the GNU General Public License.

## Licence of Each File

A file's `SPDX-License-Identifier` line names its licence unless a matching
`REUSE.toml` entry sets `precedence = "override"`. For this release, CARLOS chose
GPL-3.0-or-later for files that allowed GPL version 2 or any later version.
The [root](REUSE.toml), [database](database/mysql/REUSE.toml) and
[source](src/REUSE.toml) annotations record that choice for CI files, published
migrations and sealed eForm scripts whose original headers remain in place.

Files that CARLOS wrote for the Schedule Workspace are under AGPL-3.0-or-later.
Files inherited from OSCAR or OpenO and code contributed under the GPL keep
their original copyright notices under GPL-3.0-or-later. Three Schedule Workspace
files carry both licences. Their headers identify the parts from the older day sheet.

CARLOS's JDBC connection factories, checkout logic, HikariCP bridge and generated
JDBC forwarding classes are under AGPL-3.0-or-later. `CarlosDataSource` continues
the work of St. Michael's Hospital in `OscarTrackingBasicDataSource` and retains
the hospital's copyright notice and GPL-3.0-or-later licence.

New native form engine code, tools and synthetic packages written by CARLOS
use AGPL-3.0-or-later. Adaptations of GPL code retain their original attribution
under GPL-3.0-or-later where permitted. The native form migration entries in
[`database/mysql/REUSE.toml`](database/mysql/REUSE.toml) preserve the original
Flyway checksums. Clinical content and third-party materials keep their own terms.

CARLOS wrote the new Export forms and Chart export settings pages, including
their original wording and layout, under AGPL-3.0-or-later. The same licence
covers the [chart comparison](docs/cds-chart-comparison.md), its original tables
and the comparison script. The chart composer and adaptations of the existing
CDS chart page retain GPL-3.0-or-later. The English and French `cdsExportMessages`
bundles identify the new text separately from the inherited chart messages.
The [source annotations](src/REUSE.toml) record the older grants where the
headers lack an SPDX identifier.

Some tests, scripts and documentation pages with work by outside authors were moved to a
new licence in December 2026.
[`outside-authors-2026-12-24.md`](docs/legal/relicensing/outside-authors-2026-12-24.md)
records what the project owner confirmed about them, and which files were put back.

## Prescription Directions

The new prescription parser, prescribing card and tests written by CARLOS
use AGPL-3.0-or-later. Five files adapt the older prescription editor and
use GPL-3.0-or-later under its “or later” grant. Their headers identify
the sources and preserve McMaster University's notices. These files are
`RxDraftVersion.java`, `StagedSigCalculator.java`, `DoseUnit.java`,
`rx-sig-card.js` and `rx-legacy-sig.js`.

The [SIG guide](docs/sig-parser.md) and the original text and tables in
the [comparison with 2026.08](docs/rx/sig-parser-behaviour-changes.md)
use AGPL-3.0-or-later. Directions quoted from earlier tests or published
collections keep their source licences, as recorded in the
[test data notices](src/test/resources/prescript/sig/REUSE.toml).

## Apache mail components

CARLOS uses Apache Geronimo Jakarta Mail 2.1 :: Spec 1.2.0 (including its relocated
Apache James Mime4j classes) and Apache Commons Net 3.13.0 under the
[Apache License 2.0](LICENSES/Apache-2.0.txt).

Apache Geronimo Jakarta Mail 2.1 :: Spec
Copyright 2026 The Apache Software Foundation

Apache Commons Net
Copyright 2001-2026 The Apache Software Foundation

This product includes software developed at The Apache Software Foundation
(https://www.apache.org/).

## Apache Tomcat transaction types

CARLOS compiles [15 unmodified Java files from Apache Tomcat 11.0.29](third-party/tomcat-transaction/)
under the [Apache License 2.0](third-party/tomcat-transaction/LICENSE).
Copyright 1999-2026 The Apache Software Foundation.
This product includes software developed at The Apache Software Foundation
(https://www.apache.org/). The WAR and installed web application include the
licence and attribution under `WEB-INF/classes/META-INF/tomcat-transaction/`.

## Database Files

Most files under `database/mysql/` carry no notice of their own. Flyway
migrations cannot be edited once published, and data files have no place for one.
[`database/mysql/REUSE.toml`](database/mysql/REUSE.toml) records the SPDX licence
and copyright holder for each of them, and marks data that came from other
organizations. The licence texts are in [`LICENSES/`](LICENSES/).

## Scripts

Files added to `scripts/` since February 2026 are under AGPL-3.0-or-later,
copyright CARLOS Contributors, unless the file or its directory names someone
else or another licence. [`scripts/REUSE.toml`](scripts/REUSE.toml) records this
for files that cannot hold a notice of their own.

## GitHub dependency review workflow

CARLOS adapted [GitHub's starter workflow](https://github.com/actions/starter-workflows/blob/e3c451d60f119b71caebf13c98ac45da6e15b4b7/code-scanning/dependency-review.yml)
for [dependency review](.github/workflows/dependency-review.yml). The CARLOS
additions, including the branch filters, concurrency rules and job settings,
are copyright 2026 CARLOS Contributors under AGPL-3.0-or-later. The starter
workflow retains [GitHub's MIT notice](https://github.com/actions/starter-workflows/blob/e3c451d60f119b71caebf13c98ac45da6e15b4b7/LICENSE).

```text
MIT License

Copyright (c) 2020 GitHub

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE. THIS LICENSE DOES NOT GRANT YOU RIGHTS TO USE ANY CONTRIBUTORS'
NAME, LOGO, OR TRADEMARKS.
```

## SQL parser

CARLOS distributes the unmodified [JSqlParser 5.4](https://github.com/JSQLParser/JSqlParser/tree/jsqlparser-5.4)
under the [Apache License 2.0](LICENSES/Apache-2.0.txt) option offered by the project.
The WAR includes the [attribution](src/main/webapp/WEB-INF/licenses/jsqlparser.txt)
and the licence text in `WEB-INF/licenses/`.

## Web services

The [CARLOS WAR](docs/soap-wsdl-provider.md) includes
[Spring Web MVC 7.0.11](https://repo.maven.apache.org/maven2/org/springframework/spring-webmvc/7.0.11/spring-webmvc-7.0.11.pom)
for SOAP, REST and OAuth dispatch under the [Apache License 2.0](LICENSES/Apache-2.0.txt).
The Spring Web MVC JAR retains its original `META-INF/license.txt` and
`META-INF/notice.txt` files.

For XML streaming, the WAR includes
[Aalto XML 1.4.0](https://repo.maven.apache.org/maven2/com/fasterxml/aalto-xml/1.4.0/aalto-xml-1.4.0.pom)
under the [Apache License 2.0](LICENSES/Apache-2.0.txt) and
[StAX2 API 4.3.2](https://repo.maven.apache.org/maven2/org/codehaus/woodstox/stax2-api/4.3.2/stax2-api-4.3.2.pom)
(Copyright © 2010– FasterXML.com) under the [BSD 2-Clause License](LICENSES/BSD-2-Clause.txt).
Both JARs retain their original `META-INF/LICENSE` files. The WAR includes
this notice and the full terms of both licences under `META-INF/`.

WSDL model tests and reference clients use [Metro JAX-WS 4.0.5](https://repo.maven.apache.org/maven2/com/sun/xml/ws/jaxws-rt/4.0.5/jaxws-rt-4.0.5.pom)
on the test classpath. The [SOAP comparison](docs/soap-metro-comparison.md) uses a separate Maven
project with [JAX-WS tools 4.0.3](https://repo.maven.apache.org/maven2/com/sun/xml/ws/jaxws-tools/4.0.3/jaxws-tools-4.0.3.pom)
to generate temporary clients from the published WSDLs. The tools and
generated comparison clients stay outside the WAR.

## Images

[`src/REUSE.toml`](src/REUSE.toml) records the CARLOS logo, loading spinner and
prescription symbol under GPL-3.0-or-later. The
[spinner generator](scripts/generate-carlos-spinner.js) uses the existing
CARLOS logo and shares its licence.

The numbered, Empty Room and Confirmed
appointment icons and their [generator](scripts/generate-appointment-icons.js)
are AGPL-3.0-or-later, copyright 2026 CARLOS Contributors. The original
McMaster appointment icons, their signed and verified variants and the
inherited interface icons are recorded under GPL-3.0-or-later.

The [interface image generator](scripts/generate-interface-icons.js) and its
45 images are copyright 2026 CARLOS Contributors and licensed under
AGPL-3.0-or-later. Other images keep their original terms.

## Files That Cannot Hold a Notice

[`src/REUSE.toml`](src/REUSE.toml) also records the application files
(GPL-3.0-or-later) and test data (AGPL-3.0-or-later) made for CARLOS in 2026 that
cannot hold a notice of their own. The top-level [`REUSE.toml`](REUSE.toml) does
the same for repository settings and AI instructions, under AGPL-3.0-or-later.
A file that is not listed keeps its original terms.

## Test Directions From Other People

[`src/test/resources/prescript/sig/`](src/test/resources/prescript/sig/README.md)
holds prescription directions published by David Selby (doseminer), HL7 (FHIR),
Karystianis et al. 2016, McTaggart et al. 2018, NHS Digital, Kocabiyikoglu et al.
2022 (PxCorpus) and the U.S. Food and Drug Administration. The `REUSE.toml` of that
folder names the copyright and licence of each file. Its `README.md` gives credit
and says what was changed.

## Documentation

Unless a page or its annotation specifies another licence, pages, screenshots
and result tables added to `docs/` since February 2026 are under
[CC BY 4.0](LICENSES/CC-BY-4.0.txt), copyright CARLOS Contributors.
[`docs/REUSE.toml`](docs/REUSE.toml) lists them. An unlisted page with no notice
of its own keeps its original terms. The [DOM serialization
guide](docs/dom-serialization.md) carries the same AGPL-3.0-or-later licence
as the serializer. CARLOS-authored clean-room evidence in
`docs/security/cleanroom/` is under AGPL-3.0-or-later as recorded in
`docs/REUSE.toml`. This replaces the GPL-2.0-or-later statement in that folder's
`oneid-6440/README.md`, which cannot be edited because the clean-room check
protects it.

The Schedule Workspace's documentation is also under AGPL-3.0-or-later. The
pages in `docs/schedule-workspace/` say so themselves, and `docs/REUSE.toml`
records it for the screenshots in `docs/images/schedule-workspace/` and for the
plan in `docs/superpowers/plans/`.

Code samples keep the licence of the code they come from. Older documents keep
their original terms. Material from other organizations, including the Ministry
of Health publications linked from `docs/billing/README.md`, remains subject to
the owner's terms.

## Clean-room verification keys and certificates

The CARLOS licence excludes third-party keys and certificates in the
[ONE ID archive](docs/security/cleanroom/oneid-6440/seals/trust-roots/) and
[CI trust roots](scripts/ci/cleanroom/trust-roots/).

- CARLOS treats GitHub's archived web commit signing keys as
  [noncopyrightable key data](LICENSES/LicenseRef-Not-Copyrightable.txt).
- [The Sigstore Authors](https://github.com/sigstore/root-signing/blob/15b74e33246ce844e6d6cd03bb1dc8c3e4886969/COPYRIGHT.txt)
  distribute the [Rekor key](https://github.com/sigstore/root-signing/blob/15b74e33246ce844e6d6cd03bb1dc8c3e4886969/targets/rekor.pub)
  used in both copies of `rekor-pubkey.pem` under [Apache-2.0](LICENSES/Apache-2.0.txt).
- The CI copy of `tsa-root-ca.pem` contains only DigiCert Trusted Root G4.
  [DigiCert's terms](LICENSES/LicenseRef-DigiCert-Root-Certificates.txt) permit
  redistribution of complete DigiCert root certificates.
- The archived `tsa-root-ca.pem` also contains a [FreeTSA root](https://www.freetsa.org/freetsa_cps.html).
  Permission to redistribute that certificate remains unconfirmed.

## Trademark Notice

"OSCAR" is an official mark of McMaster University. Any references to
OSCAR in this codebase are for historical and descriptive purposes only and
do not imply endorsement by or affiliation with McMaster University.

## No Affiliation Disclaimer

CARLOS has no organizational affiliation with:
- McMaster University or the Department of Family Medicine
- OpenOSP organization
- Any other organization referenced in historical copyright notices

Listing OpenOSP under Copyright & Attribution above records that CARLOS
inherits code from the OpenO EMR fork and preserves its contributors'
attribution, as the GPL requires. It does not imply any endorsement by,
sponsorship from, or relationship with that organization.

The presence of copyright notices from these organizations reflects the
open-source heritage of the code and compliance with GPL requirements to
preserve attribution, not any current organizational relationship.

## In-Application Notices

Two authenticated pages present a user-facing summary of this file and must be
kept in step with it when contributors or lineage change:

- **About** — `src/main/webapp/WEB-INF/jsp/encounter/About.jsp`, route
  `/encounter/ViewAbout` (eChart, prescription, fax cover page, messenger)
- **Licence** — `src/main/webapp/WEB-INF/jsp/encounter/License.jsp`, route
  `/encounter/ViewLicense`

Those pages are summaries for clinicians, not a replacement for this file or for
the per-file copyright headers, which remain the authoritative attribution
record under the GPL.

## CARLOS JSTL subset

The [JSTL subset](third-party/jstl/) contains Apache-2.0 files from Jakarta Tags
API 3.0.2, GlassFish JSTL 3.0.1 and Apache TomEE 10.3.0. CARLOS added Jakarta
URI aliases. See [LICENSE](third-party/jstl/LICENSE) and [NOTICE](third-party/jstl/NOTICE),
also shipped in the JAR under META-INF.
