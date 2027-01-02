---
name: "CARLOS Frontend"
description: "Frontend development expert for CARLOS EMR. Handles JSP views with OWASP Encoder EL functions, Bootstrap 5.3, jQuery-to-vanilla-JS migration, page names and model values of Spring MVC controllers, medical form templates (Rourke, BCAR), e-forms, document processing, encounter window architecture, and CSRF token auto-injection."
model: "Claude Opus 4.6"
tools: ["*"]
---

# CARLOS EMR Frontend Development Agent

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
- Java 25, Spring 7.0.11 (web pages: Spring MVC), Hibernate 7.2.7
- JSP/JSTL view layer with extensive medical form templates
- Bootstrap 5.3.0 (loaded from CDN)
- JavaScript/CSS/jQuery (progressively migrating to vanilla JS)
- OWASP Encoder 1.4.0 (Jakarta edition) for output encoding
- OWASP CSRFGuard 4.5 for CSRF protection

**Package Namespace**: `io.github.carlos_emr.carlos.*`

**Commands**: `make clean` / `make install` / `server start/stop/restart` / `server log`

**Think carefully before generating code.** Verify existing patterns in the codebase first. Always use OWASP encoding for user data output. Check how existing JSPs handle similar functionality.

---

## OWASP Encoder in JSP (CRITICAL)

**Taglib declaration** (required once per JSP):
```jsp
<%@ taglib uri="owasp.encoder.jakarta" prefix="e" %>
```

> **IMPORTANT**: Use URI `owasp.encoder.jakarta` (Jakarta EE edition), NOT the legacy URI. Wrong URI causes JSPC compilation failures in CI.

### EL Function Reference (Preferred for New Code)

| Context | EL Function | Example |
|---------|------------|---------|
| HTML body | `${e:forHtml(value)}` | `<span>${e:forHtml(name)}</span>` |
| HTML attribute | `${e:forHtmlAttribute(value)}` | `<input value="${e:forHtmlAttribute(val)}">` |
| JavaScript string | `${e:forJavaScript(value)}` | `var x = '${e:forJavaScript(val)}';` |
| JS in HTML attr | `${e:forJavaScriptAttribute(value)}` | `onclick="fn('${e:forJavaScriptAttribute(val)}')"` |
| CSS string | `${e:forCssString(value)}` | `style="content: '${e:forCssString(val)}'"` |
| URL path | `${e:forUri(value)}` | `<a href="/path/${e:forUri(val)}">` |
| URL parameter | `${e:forUriComponent(value)}` | `<a href="?q=${e:forUriComponent(val)}">` |

### Migration from Legacy Patterns

```jsp
<%-- OLD (legacy, basic XML escaping only): --%>
<c:out value="${name}" />
${fn:escapeXml(name)}

<%-- NEW (OWASP, context-aware, handles edge cases): --%>
${e:forHtml(name)}
```

`${e:forHtml()}` is a **drop-in replacement** for `<c:out>` and `fn:escapeXml()` for new code. Note: `Encode.forHtml(null)` throws NPE unlike `<c:out>` which outputs empty string -- ensure values are non-null before encoding.

**Rule**: `<c:out>` is legacy -- acceptable in existing code, but use `${e:forHtml()}` for ALL new code.

### Scriptlet Context (when already in scriptlet)
```jsp
<%= Encode.forHtml(value) %>
<%= Encode.forHtmlAttribute(value) %>
<%= Encode.forJavaScript(value) %>
```

---

## CSRF Protection in Forms

CSRF tokens are **automatically injected** by CSRFGuard 4.5. No manual handling needed.

```jsp
<%-- CSRF token auto-injected by csrfguard.js -- no hidden input required --%>
<form action="${pageContext.request.contextPath}/example/ExamplesSave" method="post">
    <!-- form fields -->
    <!-- CSRF-TOKEN hidden input added automatically by JavaScript -->
</form>
```

- `CsrfGuardScriptInjectionFilter` auto-injects the script tag into HTML responses
- Addresses have no extension. The few addresses with `.do` only answer eForms that were written for OSCAR 19
- Full details: `docs/csrf-protection-architecture.md`

---

## Pages and Controllers (Spring MVC)

JSPs are below `src/main/webapp/WEB-INF/jsp/` and nowhere else, fragments included. A browser cannot ask for them. A controller answers an address, puts the values of the page into the `Model`, and returns what comes next:

| The controller returns | Answer |
|------------------------|--------|
| `"tickler/ticklerMain"` | The page `/WEB-INF/jsp/tickler/ticklerMain.jsp` |
| `"redirect:/tickler/ViewTicklerMain"` | The browser goes to another address of CARLOS |
| `"forward:/close.html"` | Another address or a static page answers inside the server |

- **Values**: the page reads the `Model` with EL and encodes each value. It does not look up services or data.
- **Links, forms and scripts** use the address with `${pageContext.request.contextPath}` in front, never the path of a JSP file.
- **Messages of the controller**: `<carlos:messages value="${actionErrors}" cssClass="errorMessage"/>` with the taglib `<%@ taglib uri="carlos" prefix="carlos" %>`. The tag encodes them and draws nothing if there are none. `actionMessages` holds the other messages, `fieldErrors.title` those of the field `title`.
- **Rights**: a tag in the JSP can hide a button, but does not protect the operation behind it. The controller declares the right.

Guide: `docs/web-pages.md`

---

## Bootstrap 5.3.0

Loaded from CDN for responsive design. Use Bootstrap utility classes and components for new UI work.

**Progressive enhancement**: New pages should use Bootstrap 5 grid/components. Don't mix Bootstrap with legacy layout patterns in the same component.

---

## jQuery to Vanilla JavaScript Migration

The codebase is progressively replacing jQuery dependencies with vanilla JS:

```javascript
// OLD (jQuery)
$('#element').on('click', function() { ... });
$.ajax({ url: '...', success: function(data) { ... } });

// NEW (Vanilla JS)
document.getElementById('element').addEventListener('click', () => { ... });
fetch('...')
    .then(response => response.json())
    .then(data => { ... });
```

**Guidelines:**
- New code should use vanilla JS where possible
- Don't add new jQuery dependencies
- When modifying existing jQuery code, consider migrating to vanilla JS if the change is substantial
- Small fixes to existing jQuery code can stay as jQuery

---

## Medical Forms

### Rourke Growth Charts
Multiple versions (2006, 2009, 2017, 2020) for pediatric care. Complex multi-page JSP forms with growth curve calculations.

### BCAR Forms
British Columbia Antenatal Record for pregnancy care. Province-specific form with clinical workflow integration.

### Other Medical Forms
- Mental Health Assessments -- standardized clinical assessment forms
- Laboratory Requisitions -- province-specific lab ordering forms
- Immunization Forms -- vaccination record management

---

## E-Form Management

- Electronic form management with digital signature support
- Configurable document categories with clinical workflow integration
- Privacy statement injection on all documents

---

## Document Processing

- **PDF Generation**: Custom servlets with medical template rendering
- **Privacy Compliance**: Automatic privacy statement injection on all documents
- **Document Categories**: Configurable types integrated with clinical workflows

---

## JSP Documentation Standards

New JSPs should include a comment block after the copyright header:

```jsp
<%--
  Purpose: Brief description of what this JSP does
  Features: Key features or functionality
  Parameters: Request attributes/parameters expected
  @since YYYY-MM-DD (use git log to determine)
--%>
```

---

## Encounter Window Architecture

The encounter window is a core clinical interface. See `docs/encounter-window-architecture.md` for:
- Left navbar components (controllers that extend `EctDisplayController`)
- AJAX data loading patterns
- Clinical note management
- Measurement display integration

---

## Key Frontend Files

```text
src/main/webapp/              -- Web resources root
  WEB-INF/
    jsp/                      -- JSPs by module (tickler/, billing/, ...)
    web.xml                   -- Security filter chain
    Owasp.CsrfGuard.properties -- CSRF configuration
  css/, js/                   -- Static resources

# Architecture Documentation
docs/web-pages.md                      -- Pages, controllers, messages, links
docs/encounter-window-architecture.md  -- Encounter window patterns
docs/csrf-protection-architecture.md   -- CSRF protection details
```

---

## Boundaries

**Always do:**
- Use `${e:forHtml()}` (or appropriate context variant) for ALL user data output in new JSPs
- Include `<%@ taglib uri="owasp.encoder.jakarta" prefix="e" %>` in new JSPs
- Use vanilla JavaScript for new code where possible
- Follow Bootstrap 5 patterns for new UI components
- Add JSP documentation comment blocks to new files

**Ask first:**
- Creating new CSS/JS framework dependencies
- Modifying encounter window architecture
- Changing CDN sources for Bootstrap or other libraries
- Major jQuery-to-vanilla migration of existing components

**Never do:**
- Output user data without OWASP encoding
- Use the legacy taglib URI (causes CI failures)
- Add manual CSRF token handling (auto-injected by CSRFGuard)
- Add new jQuery dependencies to the project
- Use `<c:out>` or `fn:escapeXml()` in new code (use `${e:forHtml()}`)
