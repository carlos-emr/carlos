<!--
  SPDX-License-Identifier: GPL-3.0-or-later
  Copyright (c) 2025. Magenta Health. All Rights Reserved.

  This software is published under the GPL GNU General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU General Public License
  as published by the Free Software Foundation; either version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU General Public License for more details.

  You should have received a copy of the GNU General Public License
  along with this program; if not, write to the Free Software
  Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.

  This software was written for
  Magenta Health
  Toronto, Ontario, Canada

  Modifications by CARLOS Contributors, 2026.
-->

# CARLOS EMR Documentation

## Overview

This directory contains technical documentation for CARLOS EMR (Clinical Assisting Recording Ledger Open Source). CARLOS is a Canadian healthcare electronic medical records system with multi-jurisdictional compliance.

## Documentation Structure

### 📁 Core Documentation

| Category | Documents | Description |
|----------|-----------|-------------|
| **Web architecture** | [CARLOS MVC standard](architecture/mvc.md) and [layer names](architecture/layer-names.md) | Struts, Spring, DTOs, JSPs and compatibility checks |
| **Installation & Deployment** | [Installing CARLOS (.deb packages)](install-deb.md)<br>[carlos-ctl administration reference](https://github.com/carlos-emr/carlos-ctl/blob/main/docs/carlos-ctl.md) (its own repository and package)<br>[Importing an OSCAR 19 clinic (.deb)](o19-import-deb.md)<br>[Stored times of day](stored-times-of-day.md) | Single-server production install on Ubuntu 26.04: packages, an illustrated installer walkthrough, quickstart, day-two administration, troubleshooting, backups, TLS — plus the post-install configuration and `carlos-ctl` verb reference. Development environments use the [devcontainer](../.devcontainer/README.md); a container-based deployment is under development at [carlos-podman](https://github.com/carlos-emr/carlos-podman) |
| **Migration** | [OSCAR 19 → CARLOS Migration Plan](oscar19-to-carlos-migration-plan.md)<br>[Importing an OSCAR 19 clinic (.deb)](o19-import-deb.md)<br>[OSCAR 19 importer — review ledger](o19-review-ledger.md)<br>[OSCAR 19 capacity and package recovery](oscar19-capacity-recovery.md)<br>[Jasypt → Spring Crypto](migration/jasypt-to-spring-crypto.md) | Design and operational spec plus the operator runbook for the experimental OSCAR 19 clinic import, the per-finding audit record of the review behind it, and the credential-encryption migration |
| **CDS Import** | [CDS documentation index](cds-import.md)<br>[Architecture and framework integration](cds-import-architecture.md)<br>[Operator guide](cds-import-operator-guide.md)<br>[Recovery runbook](cds-import-recovery-runbook.md)<br>[JDK XML providers and schema metadata](cds-xml-providers.md) | Shared web/CLI import, clinical normalization, CARLOS DAO composition, durable jobs, reporting, recovery, bounded-resource design and verification gates |
| **Testing** | [Release verification guide (testing/)](testing/release-2026.08-verification.md)<br> [📂 test/](test/)<br>[📂 ui-tests/](ui-tests/)<br>[eForm PDF Render Smoke Test](ui-tests/eform-pdf-render-smoke-test.md) | Modern test framework docs, browser-backed UI testing, and the eForm PDF smoke runbook |
| **Architecture** | [Struts Actions Summary](struts-actions-summary.md)<br>[Struts Actions Detailed](struts-actions-detailed.md)<br>[Struts Web Endpoints](struts-web-endpoints.md)<br>[Integrator System Architecture](integrator-system-architecture.md)<br>[Raw JDBC Accessor Retirement](architecture/raw-jdbc-retirement.md)<br>[Report Persistence Boundaries](report-query-boundaries.md) | System architecture, action mappings, and current endpoint/JSP routing rules |
| **Security** | [Password System](Password_System.md)<br>[Safe object diagnostics](security-object-diagnostics.md)<br>[CARLOS XML tree](xml-tree.md)<br>[JDOM2 removal](jdom2-maintenance.md) | Authentication, safe diagnostic strings, secure XML parsing and the XML tree, and dependency maintenance safeguards |
| **APIs** | [API Collections Index](api-collections-index.md) | REST API documentation and collections |
| **Development** | [Release Process](release-process.md)<br>[DS Guideline](dsGuideline.md)<br>[Copyright Header (Magenta)](copyright-header-magenta.md) | Branching, releases, and development standards |

### 🧪 Testing Documentation

The modern test framework documentation has its own dedicated directory with comprehensive guides:

**[📂 test/README.md](test/README.md)** - Start here for all testing documentation

Key testing resources:

- [eChart note body projection](echart-note-body-projection.md) — selected fields, paired HTTP measurements and the decision for #7771.
- [Test-only release issue follow-up](ui-tests/test-only-release-issues.md) — per-ticket harness repairs, validation scope, and outstanding packaged acceptance for release 2026.08.
- Modern Test Framework Guide (JUnit 5)
- Test Writing Best Practices
- Unit Testing Strategy
- BDD Naming Conventions
- Multi-file Test Architecture

### 🏥 Healthcare Modules

The [Legacy Query Helper Migration](architecture/legacy-query-helper-migration.md)
records the staged persistence migration and module follow-ups.

| Document | Description |
|----------|-------------|
| [ChartSpace](chartspace/README.md) | [Configure a layout](chartspace/configuration.md), [build a widget](chartspace/widgets.md) or [trace a chart request](chartspace/design.md) |
| [Schedule Workspace](schedule-workspace/README.md) | [Turn on the opt-in calendar schedule](schedule-workspace/README.md#turn-it-on) or [trace a schedule request](schedule-workspace/design.md) |
| [Spreadsheet exports](spreadsheet-exports.md) | BC billing CSV and Dx Research XLSX column contracts, compatibility changes, and failure behavior |
| [MyDrugref](MyDrugref.md) | Drug reference system documentation |
| [Ontario eReferral and eConsult workqueue](ereferral-workqueue.md) | Where to find the workqueue, what it lists, where new referrals are created and how long a partner can report back |
| [Ontario specifications in 2026.08](ontario-specification-status.md)<br>[OLIS in 2026.08](olis-release-scope.md) | Rows of the HRM, OLIS and eReferral traceability matrices that read differently in this release, and which parts of OLIS are offered |
| [SIG parser guide](sig-parser.md) | How CARLOS reads prescription directions and works out the quantity: examples, messages and abbreviations for prescribers; stages, rules and tests for developers |
| [Prescribing quantities](rx/prescribing-quantities.md) | How to check calculated quantities, enter manual dispensing amounts and resolve unclear eye-drop directions |
| [Prescription quantity calculation](rx/prescribing-quantity-calculation.md) | How prescription cards and the full-page editor parse directions, calculate quantities and validate saves |
| [Form Resources README](README-form-resources.md) | Medical forms and resources |
| [eForm chrome styling](eform-chrome-bootstrap-scope.md) | Why the eForm toolbar, alert and picker use a scoped Bootstrap copy, and the rule against global stylesheets on eForm pages |
| [OSCAR 19 eForms in CARLOS](eform-oscar19-compatibility.md) | How an eForm written for OSCAR 19 runs unchanged: where the Rourke Baby Record comes from, the OSCAR 19 addresses CARLOS still answers, the notice pages, and what is not covered |

### 🔧 Technical References

| Document | Description |
|----------|-------------|
| [Runtime Directories](runtime-directories.md) | Required filesystem directories and permissions |
| [Login page customization](CustomizeLoginPage.md) | Clinic and support contact details, logos and the acceptable use agreement |
| [Historical OSCAR audit requirements](AuditRequirements.md) | Background on the Infoway, OntarioMD, CPSO and OLIS requirements that informed the audit trail. Check current specifications before using these for compliance. |
| Interior Health Physician Office Integration (IHAPOI) | The historical HL7 specifications are LAB v2.0, OE Dept. v2.0 and RAD v2.1. See Interior Health’s [Clinical Data Exchange Service](https://www.interiorhealth.ca/information-for/medical-staff/e-access-virtual-care-meditech-and-mfa/clinical-data-exchange-service) for EMR connections and [Electronic Results Distribution](https://www.interiorhealth.ca/information-for/medical-staff/electronic-results-distribution) for delivery settings. |
| [Response-filter lifecycle](response-filter-lifecycle.md) | Response capture ownership, nested forwards, error sanitization, and the Tomcat compatibility contract |
| [Resources Directory](resources-directory.md) | Application resources structure |
| [Container-provided Jakarta APIs](container-provided-apis.md) | Which web-tier Jakarta APIs Tomcat 11 supplies (`provided`), why JSTL still ships in the WAR, and the checks that hold it |
| [Dependency footprint replacements](dependency-footprint-5472.md) | Report, chart, browser and table dependency replacements, output differences and validation (#5472) |
| [JAXB provider compatibility](jaxb-provider-compatibility.md) | Glassfish JAXB, preserved MOXy XML/JSON contracts, published SOAP schemas, and compatibility evidence |
| [JasperReports and OpenPDF 3](jasperreports-openpdf3.md) | Shared PDF dependencies, stock OpenPDF and Brotli decisions, and report-export compatibility checks (#5471) |
| [JDK equivalents audit](jdk-equivalents-audit.md) | Behaviour-preserving Commons replacements, compatibility coverage and retained legacy semantics (#5483) |
| [Library conventions for new code](architecture/library-conventions.md) | Preferred JDK and library APIs, HTTP-client decision, and legacy compatibility boundaries (#5485) |
| [GitHub Issue Management](github-issue-management.md) | Issue tracking and workflow |
| [Database Schema Management](database-schema-management.md) | Flyway baseline, forward migrations, where migrations run |
| [Persistence priorities for 2026.08](architecture/persistence-priorities.md) | Release holds, tagged migration checks, form and DAO migration order, deferred schema work |
| [MariaDB JDBC connector](mariadb-connector-migration.md) | Connector migration, legacy configuration compatibility, packaging and physical database validation |
| [Database Index Review (2026-09-04)](database-index-review-2026-09-04.md) | Index state vs. DAO query patterns; rationale for the V1.0.18/V1.0.19 index migrations |
| [MCEDT and health number validation tests](Testing_Exclusion_of_MCEDT_and_HinValidator_tests.md) | Running the offline Ontario SOAP checks and understanding the former JUnit 4 exclusions |

## Quick Links

### For Developers

1. **Branches and Releases**: Follow the [Release Process](release-process.md)
2. **Writing Tests**: Start with [test/README.md](test/README.md)
3. **Struts Migration**: Review [Struts Actions Summary](struts-actions-summary.md)
4. **New Pages and JSP Routing**: Review [Struts Web Endpoints](struts-web-endpoints.md)
5. **APIs**: Check [API Collections Index](api-collections-index.md)
6. **Security**: Understand [Password System](Password_System.md)

### For New Team Members

1. Read the main project context: [CLAUDE.md](../CLAUDE.md)
2. Follow the branch and release policy: [Release Process](release-process.md).
   Read the [2026.08 release notes](release-notes-2026.08.md), the
   [corrections from the review](release-2026.08-review-corrections.md) and the
   [startup encryption key guide](startup-encryption-key.md) before deploying.
3. Review development guidelines: [DS Guideline](dsGuideline.md)
4. Understand the test framework: [test/](test/)
5. Study the architecture: [Struts Actions](struts-actions-summary.md)
6. Read the endpoint conventions: [Struts Web Endpoints](struts-web-endpoints.md)

## Project Context

**CARLOS EMR** is a Canadian healthcare EMR system with:
- Multi-jurisdictional compliance (BC, ON, generic)
- Java 25, Spring 7.0.11, Struts 7.5.1, Hibernate 7.2.7, Maven 3, Tomcat 11.0, MariaDB/MySQL
- HIPAA/PIPEDA compliance for PHI protection
- Comprehensive medical modules (billing, prescriptions, labs, etc.)

## Documentation Standards

When adding new documentation:

1. **Use Markdown**: All documentation should be in Markdown format
2. **Include Headers**: Start with clear copyright headers where applicable
3. **Be Specific**: Use concrete examples from the actual codebase
4. **Stay Current**: Update documentation when code changes
5. **Cross-Reference**: Link to related documentation

## Contributing to Documentation

### Adding New Documents

1. Place in appropriate category or create new subdirectory
2. Update this README with the new document
3. Include clear purpose and audience at document start
4. Use consistent formatting with existing docs

### Updating Existing Documents

1. Verify changes against current code
2. Update last modified dates where present
3. Ensure examples still compile and run
4. Update cross-references if needed

## Support

For questions about documentation:
1. Check the main project file: [CLAUDE.md](../CLAUDE.md)
2. Review related documentation in this directory
3. Consult the test framework guides in [test/](test/)

## Licence

Documentation added since February 2026 is under [CC BY 4.0](../LICENSES/CC-BY-4.0.txt), copyright
CARLOS Contributors. Code samples keep the licence of the code they come from. Older documents and
material from other organizations keep their own terms. [`REUSE.toml`](REUSE.toml) lists what is covered;
a page that is not listed and has no notice of its own keeps its original terms.

---

*Last Updated: April 2026*
