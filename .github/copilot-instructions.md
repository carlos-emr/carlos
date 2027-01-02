# CARLOS EMR - GitHub Copilot Instructions

> **Source of truth**: `CLAUDE.md` at repository root. Last synced: April 2026.
> **Specialized agents**: See `.github/agents/` for domain-specific guidance (security, backend, testing, database, frontend).
> **Path-specific rules**: See `.github/instructions/` for auto-applied rules on JSP, Controller, test, and SQL files.
> **Release policy**: `docs/release-process.md` is authoritative for branch targets, CalVer versions, snapshots, tags, hotfixes, and forward merges.
> Start normal work from and target `develop`. Start a supported-release fix from and target the oldest affected `release/YYYY.MM`, then forward-merge it into newer lines while preserving target version and SCM metadata. Target `main` only for current-train release preparation or a necessary, narrowly scoped release-infrastructure correction. Never tag a snapshot or move, delete, or reuse a release tag, and never edit a Flyway migration present in a published tag.

**PROJECT IDENTITY**: Always refer to this system as "CARLOS EMR" or "CARLOS" in user-facing displays and documentation.

## Core Context

**Domain**: Canadian healthcare EMR system with multi-jurisdictional compliance (BC, ON, generic)
**Stack**: Java 25, Spring 7.0.11 with Spring MVC, Hibernate 7.2.7, Maven 3, Tomcat 11.0, MariaDB/MySQL
**Architecture**: Multi-layered healthcare web application with complex medical database schema
**Regulatory**: HIPAA/PIPEDA compliance REQUIRED - PHI protection is CRITICAL

### Full Tech Stack (April 2026)

| Category | Technology | Version |
|----------|-----------|---------|
| Language | Java | 25 |
| Framework | Spring Framework | 7.0.11 |
| Security | Spring Security | 7.0.4 |
| Web | Spring MVC | 7.0.11 |
| ORM | Hibernate | 7.2.7 |
| Server | Apache Tomcat | 11.0 |
| Database | MariaDB/MySQL | - |
| CSRF | OWASP CSRFGuard | 4.5 (Jakarta) |
| XSS | OWASP Encoder | 1.4.0 (Jakarta) |
| FHIR DSTU3 | HAPI FHIR | 8.12.1 |
| Web Services | Apache CXF | 4.1.5 |
| Rules | Drools | 10.1.0 |
| Caching | Caffeine | 3.2.3 |
| UI | Bootstrap | 5.3.0 (CDN) |
| Testing | JUnit 5 + AssertJ + H2 | - |

## Essential Commands

```bash
# Build & Deploy
make clean                           # Clean project and remove deployed app
make install                         # Build and deploy without tests
make install --run-tests             # Build, test, and deploy (all tests)
make install --run-unit-tests        # Build and run only unit tests
make install --run-integration-tests # Build and run only integration tests

# Server & Database
server start/stop/restart            # Tomcat management
server log                           # Tail application logs
db-connect                           # Connect to MariaDB as root
debug-on / debug-off                 # Toggle DEBUG/INFO logging levels
```

## Package Namespace

**CRITICAL**: Use `io.github.carlos_emr.carlos.*` for ALL new code.

| Package | Location |
|---------|----------|
| DAOs | `io.github.carlos_emr.carlos.commn.dao.*` (note: "commn" NOT "common") |
| Forms DAOs | `io.github.carlos_emr.carlos.commn.dao.forms.*` |
| Models | `io.github.carlos_emr.carlos.commn.model.*` |
| ProviderDao (exception) | `io.github.carlos_emr.carlos.dao.ProviderDao` |
| Test Utilities | `org.oscarehr.common.dao.*` (backward compatibility) |
| Legacy (DO NOT USE for new code) | `org.oscarehr.*`, `oscar.*` |

## Critical Security Requirements

**MANDATORY for ALL code changes** -- see `carlos-security` agent for full details.

1. **OWASP Encoder** for ALL user input output
   - JSP (preferred): `${e:forHtml(value)}` with taglib `<%@ taglib uri="owasp.encoder.jakarta" prefix="e" %>`
   - Java: `Encode.forHtml(value)`
   - Context-specific variants: `forHtmlAttribute`, `forJavaScript`, `forCssString`, `forUri`, `forUriComponent`
2. **Parameterized queries ONLY** -- never string concatenation in SQL
3. **A declared right** on EVERY handler (`@RequiresPrivilege`, `@RequiresSignIn` or `@PublicPage`), and **`SecurityInfoManager.hasPrivilege()`** as the FIRST operation where the right is for one patient
4. **`PathValidationUtils`** for ALL file path operations with user input
5. **PHI must NEVER** be logged or exposed in error messages
6. **CSRF tokens** are auto-injected by CSRFGuard 4.5 -- no manual handling needed

## Web Pages (Spring MVC)

Read `docs/web-pages.md` before you add or change a page. See `carlos-backend` agent for the full template and the rules. Spring MVC replaced Struts.

```java
@Controller
public class ExampleController {
    private final ExampleService examples;

    public ExampleController(ExampleService examples) {
        this.examples = examples;
    }

    @GetMapping("/example/Examples")
    @RequiresPrivilege("_object")                             // MANDATORY: who may use it
    public String show(Model model) {
        model.addAttribute("examples", examples.all());
        return "example/examples";                            // /WEB-INF/jsp/example/examples.jsp
    }

    @PostMapping("/example/ExamplesSave")                     // a write never answers GET
    @RequiresPrivilege(value = "_object", level = SecurityInfoManager.WRITE)
    public String save(@ModelAttribute ExampleForm form, LoggedInInfo user) {
        examples.save(user, form);
        return "redirect:/example/Examples";
    }
}
```

- One object serves all requests: only `final` fields, set by the constructor.
- Each operation has its own address without extension. No parameter chooses an operation.
- A form class has exactly the fields of its form. Never use an entity.

## Spring Integration

```java
private final SomeManager someManager;

public ExampleService(SomeManager someManager) {
    this.someManager = someManager;
}
```

Do not add new `field = SpringUtils.getBean(...)` shims.

## Testing

See `carlos-testing` agent for the full test framework guide with all 13 integration pitfalls.

| Base Class | Type | Use When |
|-----------|------|----------|
| `CarlosTestBase` | Integration (H2 DB) | DAOs, Spring context, database queries |
| `CarlosUnitTestBase` | Unit (mocked) | Managers, business logic, no DB |

**BDD naming**: `should<Action>_<preposition><Condition>()` -- ONE underscore, camelCase, `should` prefix.

**Critical**: ALWAYS read the actual DAO/Manager interface before writing tests. Never invent methods.

## Healthcare Domain

**Core Modules**: PMmodule (case management), billing (BC/ON), prescription (ATC codes), lab (HL7), prevention (immunizations), demographic (HIN management)

**Standards**: HL7 v2/v3, FHIR R4, SNOMED CT, ICD-9/ICD-10, ATC codes, DICOM

**Provincial Systems**: Teleplan (BC MSP billing), MCEDT, DrugRef

## Database

See `carlos-database` agent for full schema patterns and migration details.

- **Migration format**: `update-YYYY-MM-DD-description.sql` in `database/mysql/updates/`
- **Audit trail required**: Every new or materially modified table must have `lastUpdateUser` + `lastUpdateDate`
- **Dual persistence**: HBM XML mappings + JPA annotations coexist

## Documentation Standards

- **JavaDoc**: Required on all public classes and methods
- **No @author tags**: Misleading after Bitbucket->GitHub migration
- **@since tags**: Use `git log --follow --format="%ai" <file> | tail -1`
- **Copyright**: New files use CARLOS header (`docs/copyright-header-carlos.md`). Never remove existing headers or change GPL versions.
- **Commits**: [Conventional Commits](https://www.conventionalcommits.org/) -- `feat:`, `fix:`, `chore:`, `update:`

## Code Maintenance

- **Active cleanup**: Project aggressively removes unused code/dependencies
- **Recently removed**: MyDrugRef, BORN integration, HealthSafety, legacy email notifications
- **Don't assume legacy features exist** -- check current codebase
- **Reduce attack surface** by removing unused functionality

## Issue Classification

Issues use GitHub Issue Types (org-level, single-select): Bug, Feature, Security, Documentation, Maintenance, Test, Performance, Research.

**Project Board Priority**:
- `1-Critical`: Active exploit vectors
- `2-High`: Security vulnerabilities, critical migration blockers
- `3-Medium`: Security hardening, feature work, migrations
- `4-Low`: Nice-to-have, minor improvements

## Specialized Agents

For detailed guidance on specific domains, invoke these agents:

| Agent | Domain |
|-------|--------|
| `carlos-security` | OWASP encoding, SecurityInfoManager, PathValidationUtils, CSRF, PHI |
| `carlos-backend` | Page controllers, Spring/Hibernate, Drools, REST/SOAP, fax |
| `carlos-testing` | JUnit 5, CarlosTestBase, BDD naming, 13 integration pitfalls |
| `carlos-database` | Schema, migrations, HQL, dual HBM/JPA, audit trails, DAO patterns |
| `carlos-frontend` | JSP OWASP EL, Bootstrap 5, jQuery migration, medical forms |

## Remember

1. **Security is NOT optional** -- every PR will be reviewed for security
2. **PHI protection is legally required** -- violations have serious consequences
3. **When in doubt, ask** -- better to clarify than introduce vulnerabilities
4. **Follow the patterns** -- existing secure code provides examples
5. **Test security cases** -- include security tests for all new features

This is a healthcare system handling sensitive patient data. Security is our top priority.
