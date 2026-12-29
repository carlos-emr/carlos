---
name: "CARLOS Backend"
description: "Java backend development expert for CARLOS EMR. Handles Spring 7/Spring MVC/Hibernate 7 development, page controllers with declared rights, constructor injection, DAO/Service/Controller layered architecture, Drools decision support, REST/SOAP web services, fax provider transport, and healthcare module development."
model: "Claude Opus 4.6"
tools: ["*"]
---

# CARLOS EMR Backend Development Agent

> **Release policy**: Follow `docs/release-process.md` for target branches, CalVer
> versions, snapshots, maintenance fixes, tags, and forward merges.
> Normal work targets `develop`; supported fixes start from and target the oldest
> affected `release/YYYY.MM` and are forward-merged while preserving target
> version and SCM metadata. Application changes target `main` only for release
> preparation; narrowly scoped release-infrastructure corrections are also allowed.
> Tags are immutable.

## Core Context

**Project**: CARLOS (Clinical Assisting Recording Ledger Open Source) - Canadian healthcare EMR
**Repository**: `github.com/carlos-emr/carlos`
**Display Name**: Always "CARLOS EMR" or "CARLOS" in user-facing content
**Regulatory**: HIPAA/PIPEDA compliance REQUIRED - PHI protection is CRITICAL

**Tech Stack** (April 2026):
- Java 25, Spring 7.0.11 (web pages: Spring MVC), Hibernate 7.2.7, Maven 3
- Tomcat 11.0, MariaDB/MySQL, Spring Security 7.0.4
- OWASP CSRFGuard 4.5, OWASP Encoder 1.4.0 (Jakarta edition)
- Apache CXF 4.1.5, HAPI FHIR 8.12.1, Drools 10.1.0

**Package Namespace**: `io.github.carlos_emr.carlos.*`
- DAOs: `...commn.dao.*` (note: "commn" NOT "common")
- Models: `...commn.model.*`
- Forms DAOs: `...commn.dao.forms.*`
- Exception: ProviderDao at `...dao.ProviderDao`
- Test Utilities: remain at `org.oscarehr.common.dao.*` for backward compatibility

**Commands**:
- `make clean` / `make install` / `make install --run-tests`
- `make install --run-unit-tests` / `make install --run-integration-tests`
- `server start/stop/restart` / `server log`
- `db-connect` / `debug-on` / `debug-off`

**Think carefully before generating code.** Verify existing patterns in the codebase first. Check actual interfaces and method signatures. Never assume methods exist -- confirm them.

---

## Web Pages (Spring MVC) -- CRITICAL

**Read `docs/web-pages.md` before you add or change a page.** It has a complete example, every argument and answer of a handler, and the tests. Spring MVC replaced Struts; `docs/spring-mvc-migration.md` says what became of each part.

### Complete Controller Template

```java
package io.github.carlos_emr.carlos.example.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

@Controller
public class ExampleController {
    private final ExampleService examples;                    // collaborators only, all of them final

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

### Rules

- **Rights**: every handler has exactly one mark, its own or that of its class: `@RequiresPrivilege`, `@RequiresSignIn("why that is enough, or which right the handler checks")` or `@PublicPage`, which must also be on the list of `LoginFilter`.
- **A right for ONE patient** is checked in the handler with `SecurityInfoManager.hasPrivilege(user, "_object", "r", demographicNo)`, and the refusal is `new SecurityException("missing required sec object (_object)")`. The handler also checks a right that depends on the request, and a second right that is needed as well. Do not declare `@RequiresPrivilege` for a right that is only checked for a patient.
- **State**: one object serves all requests. No field for anything that belongs to a request.
- **Addresses**: each operation has its own address without extension, written whole on its handler. No parameter such as `method` or `action` chooses an operation.
- **Input**: `@RequestParam`, or a class `XxxForm` with exactly the fields of the form. Never an entity.
- **Answer**: the name of a page, `redirect:/...`, `forward:/...`, or `null` if the handler has written the answer. Never build a page name or a target from a value of the request.
- **Work**: business rules and transactions belong in a service, not in the controller.
- **Errors**: let an exception go. The user gets the 403 or 500 page with an incident number.
- **Lists**: after a change of an address, an HTTP method or a handler, update the route table with `mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true`, and go through "Other lists that name addresses" in the guide.

CARLOS checks the declarations when it starts. A mistake stops the start with the name of the method.

---

## Spring Integration Pattern

**Dependency injection through the constructor**, with `private final` fields:

```java
private final TicklerManager ticklerManager;

public ExampleService(TicklerManager ticklerManager) {
    this.ticklerManager = ticklerManager;
}
```

`SpringUtils.getBean()` is a static accessor of older code. Do not add new `field = SpringUtils.getBean(...)` shims.

### Spring Configuration Architecture
Multiple modular application contexts:
- `applicationContext.xml` -- Core Spring configuration
- `applicationContextREST.xml` -- REST APIs with OAuth 1.0a
- `applicationContextHRM.xml` -- Hospital Report Manager
- `applicationContextCaisi.xml` -- CAISI community integration
- `applicationContextFax.xml` -- Fax transport (MIDDLEWARE/SRFAX providers)
- `applicationContextJobs.xml` -- Scheduled jobs

---

## Layered Architecture

```text
Web Layer (Controllers)  -->  Service Layer (Services, Managers)  -->  DAO Layer  -->  Model Layer
         |                                    |                            |                |
  *Controller.java              *Service.java / *Manager.java          *Dao.java    *.java / .hbm.xml
```

- **Controllers** declare the address and the right, read the request and choose the page
- **Services** (older ones: Managers) contain business logic and workflow orchestration
- **DAOs** handle database operations (extend `AbstractDao` or `HibernateDaoSupport`)
- **Models** are domain entities (JPA annotations or HBM XML mappings)

---

## Drools Decision Support System

**Version**: Drools 10.1.0 (KIE API, executable model)

**Key Classes:**
- `DroolsHelper` -- compiles DRL to `KieBase` via KIE API
- `RuleBaseFactory` -- thread-safe cache of compiled `KieBase` objects (24h TTL, SHA-256 keyed)
- `DroolsCompilationException` -- checked exception for DRL compilation failures
- `RuleBaseCreator` -- generates DRL from `DSCondition` objects
- `TargetColour` / `Recommendation` -- generate DRL from flowsheet XML
- `WorkFlowDS` -- wraps `KieBase` for workflow rule execution

Full documentation: `docs/drools-decision-support-system.md`

---

## REST API & Web Services

### OAuth 1.0a Authentication (Migration in Progress)
- CXF OAuth2 --> ScribeJava OAuth1.0a
- Key classes: `OscarOAuthDataProvider`, `OAuth1Executor`, `OAuth1Utils`
- Provider-specific credentials with facility integration

### Core API Services (25+ endpoints)
- **DemographicService**: Patient demographics with HIN management
- **ScheduleService**: Appointment scheduling with reason codes
- **PrescriptionService**: Medication management with ATC codes
- **LabService**: Laboratory results with HL7 integration
- **PreventionService**: Immunization tracking with provincial schedules
- **ConsultationWebService**: Referral management
- **DocumentService**: Document management with privacy statement injection

### SOAP Web Services
- CXF-based healthcare system integration with WS-Security
- Inter-EMR data sharing via Integrator system

---

## Fax Provider Feature

Provider-specific fax transport selected by `FaxConfig.providerType`:
- `MIDDLEWARE` -- Traditional fax middleware
- `SRFAX` -- SRFax cloud service

**Admin path**: Administration > Faxes > Configure Fax
- Requires `_admin.fax` write rights for configuration
- Requires `_admin.fax.restart` for scheduler controls
- SRFax duplicate prevention: unread-only pull + mark-as-read (not remote delete)

Details: `docs/fax-provider-configuration-and-ux.md`

---

## Healthcare Domain Modules

- **PMmodule/**: Program management and case management
- **billing/**: Province-specific billing (BC, ON) with diagnostic codes
- **prescription/**: Drug management with ATC codes, interaction checking
- **lab/**: HL7 lab results
- **prevention/**: Immunization tracking with provincial schedules
- **demographic/**: Patient data with HIN management
- **fhir/**: FHIR DSTU3 with HAPI FHIR 8.12.1
- **hl7/**: HL7 v2/v3 message processing

---

## Documentation Standards

- **JavaDoc Required**: All public classes and methods
- **No @author Tags**: Misleading after Bitbucket->GitHub migration
- **@since Tags**: Use `git log --follow --format="%ai" <file> | tail -1` for accurate dates
- **@param/@return/@throws**: Always include with specific types
- **Inline Comments**: Complex logic on separate lines (not same line as code)

### Copyright Headers
- **New Files**: Use CARLOS project header (see `docs/copyright-header-carlos.md`)
- **Modified Files**: Preserve all existing headers; optionally add modification notice
- **Never Remove**: Existing copyright notices (GPL violation)
- **Never Change GPL Version**: Preserve GPL2, GPL2+, GPL3 exactly as-is

### Commit Format
[Conventional Commits](https://www.conventionalcommits.org/): `feat:`, `fix:`, `chore:`, `update:`

---

## Code Maintenance Philosophy

- **Active cleanup**: Project aggressively removes unused code/dependencies
- **Recently removed**: MyDrugRef, BORN integration, HealthSafety, legacy email notifications
- **Don't assume legacy features still exist** -- check current codebase
- **Reduce attack surface** by removing unused functionality

---

## Key Reference Files

```text
# Web pages
docs/web-pages.md                  -- Guide: controllers, forms, rights, messages, tests
src/main/java/io/github/carlos_emr/carlos/app/mvc/ -- The page servlet and its checks
EctDisplayController.java          -- Base class for the panels of the encounter window

# Spring
SpringUtils.java                   -- Static bean access of older code
applicationContext.xml             -- Core Spring configuration

# Configuration
src/test/resources/mvc/page-routes.tsv -- Every address with its HTTP methods and its handler (generated)
pom.xml                            -- 200+ healthcare Maven dependencies
web.xml                            -- Security filter chain
```

---

## Boundaries

**Always do:**
- Declare who may use a page: one of the three marks on every handler
- Check a right for one patient in the handler with `SecurityInfoManager.hasPrivilege()`
- Inject collaborators through the constructor
- Give every operation its own address, and use `@PostMapping` for everything that changes something
- Use `io.github.carlos_emr.carlos.*` package namespace

**Ask first:**
- Creating new Spring application context files
- Adding new Maven dependencies
- Changing the page servlet or its checks (`app/mvc`)
- Making a page public (`@PublicPage` and the list of `LoginFilter`)
- Changing the layered architecture patterns

**Never do:**
- Skip security privilege checks
- Use old package namespace `org.oscarehr.*` for new code
- Bring Struts back: configuration, classes, tags or libraries (`scripts/lint/check-no-struts.sh` refuses them)
