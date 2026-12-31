# CARLOS EMR — Internationalization (i18n) Standards

This document defines the i18n conventions and patterns for all JSP files in CARLOS EMR.
Follow these standards when adding new pages, refactoring existing JSPs, or resolving
i18n coverage gaps identified by the audit tooling.

**Related documents:**
- [I18N-CONVERSION-CHECKLIST.md](I18N-CONVERSION-CHECKLIST.md) — per-file conversion checklist
- [Pages that only draw](architecture/pages.md) — the standard for a page

---

## Table of Contents

1. [Key Naming Convention](#key-naming-convention)
2. [Global Namespace Rules](#global-namespace-rules)
3. [Bundle Declaration Rule](#bundle-declaration-rule)
4. [HTML lang Attribute](#html-lang-attribute)
5. [Message Usage Patterns](#message-usage-patterns)
6. [Multiline and Parameterized Messages](#multiline-and-parameterized-messages)
7. [JavaScript i18n Pattern](#javascript-i18n-pattern)
8. [UTF-8 Encoding Requirements (Java 25)](#utf-8-encoding-requirements-java-25)
9. [CI Validation](#ci-validation)
10. [Domain Priority Order](#domain-priority-order)

---

## Key Naming Convention

All i18n keys follow a three-segment dot-notation pattern:

```
<domain>.<jspFilename>.<elementDescription>
```

| Segment | Rule | Example |
|---------|------|---------|
| `domain` | Matches the JSP directory name | `admin`, `demographic`, `tickler` |
| `jspFilename` | Matches the JSP file name (camelCase, no extension) | `addPatient`, `billingSettings` |
| `elementDescription` | Semantic description of the UI element | `title`, `labelFirstName`, `btnSave` |

### Element Description Vocabulary

Use these consistent prefixes for element descriptions:

| Prefix | Use for |
|--------|---------|
| `title` | `<title>` tag and `<h1>`/`<h2>` page headings |
| `label*` | `<label>` elements (e.g., `labelFirstName`, `labelDOB`) |
| `btn*` | Button and submit input text (e.g., `btnSave`, `btnSearch`, `btnDelete`) |
| `msg*` | User-facing messages, errors, confirmations (e.g., `msgSuccess`, `msgValidationError`) |
| `th*` | Table column headings (e.g., `thPatientName`, `thDate`) |
| `td*` | Table cell labels (only when static and not a heading) |
| `opt*` | `<option>` element text (e.g., `optMale`, `optFemale`) |
| `tooltip*` | `title` attribute tooltip text |
| `placeholder*` | `placeholder` attribute text |
| `section*` | Section headings within a page |
| `tab*` | Tab labels in a tabbed interface |
| `link*` | Hyperlink text |

### Examples

```properties
# admin/configureFax.jsp
admin.configureFax.title=Configure Fax Settings
admin.configureFax.labelProvider=Fax Provider
admin.configureFax.labelPhoneNumber=Fax Number
admin.configureFax.btnSave=Save Configuration
admin.configureFax.msgSaveSuccess=Fax settings saved successfully.
admin.configureFax.msgTestFailed=Test fax failed. Check credentials and try again.

# demographic/demographicSearch.jsp
demographic.demographicSearch.title=Patient Search
demographic.demographicSearch.labelLastName=Last Name
demographic.demographicSearch.labelFirstName=First Name
demographic.demographicSearch.btnSearch=Search
demographic.demographicSearch.thPatientName=Patient Name
demographic.demographicSearch.thDOB=Date of Birth
demographic.demographicSearch.msgNoResults=No patients found matching the search criteria.
```

### WEB-INF/jsp Subdirectory Files

For JSPs under `WEB-INF/jsp/<subdomain>/`, include the subdomain as part of the domain segment:

```properties
# WEB-INF/jsp/tickler/ticklerList.jsp
tickler.ticklerList.title=Tickler List
```

---

## Global Namespace Rules

Use `global.*` keys for values that appear **5 or more times across different JSP files**.
This prevents key proliferation and ensures consistent wording throughout the UI.

### When to Use global.* Keys

- A button label like "Save" or "Cancel" that appears on dozens of pages
- Common error messages that are domain-independent
- Province names, status values, or other reference data
- Navigation labels used in the top menu

### When NOT to Use global.* Keys

- A button whose label may need to differ by context (e.g., "Save Patient" vs "Save")
- Domain-specific messages where the precise wording matters

### Existing global.* Keys (Reference)

These keys already exist in all locale files. Use them instead of creating duplicates:

**Buttons:**
```properties
global.btnSave=Save
global.btnCancel=Cancel
global.btnClose=Close
global.btnDelete=Delete
global.btnAdd=Add
global.btnBack=Back
global.btnSubmit=Submit
global.btnConfirm=Confirm
global.btnContinue=Continue
global.btnExit=Exit
global.btnExport=Export
global.btnLogout=Log Out
global.btnPrint=Print
global.btnRestore=Restore
```

**Messages:**
```properties
global.error=Error
global.msgSomethingWrong=CARLOS has encountered an unexpected error
global.msgInputKeyword=You forgot to input a keyword!
```

**Status / Common:**
```properties
global.normal=Normal
global.abnormal=Abnormal
global.today=<u>T</u>oday
global.year=Year
global.day=Day
global.default=default
global.hello=Hello
global.disclaimer=Disclaimer
```

**Gender (added 2026):**
```properties
global.gender.male=Male
global.gender.female=Female
global.gender.other=Other
global.gender.intersex=Intersex
global.gender.undisclosed=Undisclosed
```

**Provinces/Territories:**
```properties
global.BC=British Columbia
global.Ontario=Ontario
global.Alberta=Alberta
global.Quebec=Quebec
# ... (full list in oscarResources_en.properties)
```

**JavaScript:**
```properties
global.javascript.calendar=en
```

---

## Bundle Declaration Rule

### Single Declaration Per File

Place **one** `<fmt:setBundle>` declaration per JSP, immediately after the taglib declarations
and before `<!DOCTYPE html>`. Do **not** repeat it inline before each `fmt:message`.

```jsp
<%-- Copyright header --%>
<%@ page import="..." %>

<%-- Taglib declarations --%>
<%@ taglib uri="jakarta.tags.fmt"   prefix="fmt" %>
<%@ taglib uri="jakarta.tags.core"  prefix="c" %>
<%@ taglib uri="carlos" prefix="carlos" %>

<%-- i18n bundle — SINGLE declaration, placed here, before DOCTYPE --%>
<fmt:setBundle basename="oscarResources"/>

<!DOCTYPE html>
<html lang="${pageContext.response.locale.language}">
```

### Legacy Pattern to Avoid

The following **inline** pattern must be avoided in new code and should be cleaned up
during conversion. It causes the bundle to be re-loaded on every message lookup:

```jsp
<%-- WRONG: repeated inline bundle setup --%>
<fmt:setBundle basename="oscarResources"/><fmt:message key="admin.foo.title"/>
<fmt:setBundle basename="oscarResources"/><fmt:message key="admin.foo.labelBar"/>
<fmt:setBundle basename="oscarResources"/><fmt:message key="global.btnSave"/>
```

The audit script (`scripts/audit-i18n-coverage.sh`) reports the legacy bundle count
per file in the `legacy_bundle_count` column of the CSV output.

---

## HTML lang Attribute

Always use the **dynamic** locale of the response, not a hardcoded `"en"`. It is the language that the texts of the page
are in. The locale of the request is the first language of the browser, also if CARLOS has no texts in it:

```jsp
<%-- CORRECT: dynamic locale --%>
<html lang="${pageContext.response.locale.language}">

<%-- WRONG: hardcoded to English --%>
<html lang="en">
```

This ensures screen readers and browser translation tools receive the correct language
signal when a user's session locale is French, Spanish, Polish, or Portuguese.

---

## Message Usage Patterns

### Basic Usage (preferred in HTML body)

```jsp
<fmt:message key="admin.configureFax.title"/>
```

### In Attribute Values

For text inside HTML attributes, use `fmt:message` with `var` to capture then encode:

```jsp
<%-- Capture the message into a variable first --%>
<fmt:message key="admin.configureFax.tooltipHelp" var="tooltipText"/>
<button title="${carlos:forHtmlAttribute(tooltipText)}">?</button>
```

Alternatively, use the scriptlet form only when inside a scriptlet-heavy legacy block:

```jsp
<input placeholder="<%= SafeEncode.forHtmlAttribute(oscarResources.getString("admin.configureFax.placeholder")) %>">
```

### In JavaScript Strings — DO NOT use fmt:message

Do **not** use `fmt:message` inside `<script>` blocks. Use the JavaScript i18n
pattern described in the next section instead.

---

## Multiline and Parameterized Messages

### Split Keys for Multiline Content

For messages spanning multiple lines in the UI, create numbered key variants:

```properties
# oscarResources_en.properties
admin.configureFax.instructionLine1=Configure the fax provider below.
admin.configureFax.instructionLine2=Changes take effect after restarting the fax scheduler.
```

```jsp
<p><fmt:message key="admin.configureFax.instructionLine1"/></p>
<p><fmt:message key="admin.configureFax.instructionLine2"/></p>
```

### Dynamic Parameters with fmt:param

For messages containing dynamic values (names, counts, dates), use `fmt:param`:

```properties
# Properties file — use {0}, {1}, {2} as placeholders
tickler.ticklerList.msgFoundCount=Found {0} ticklers for {1}.
```

```jsp
<fmt:message key="tickler.ticklerList.msgFoundCount" var="found">
    <fmt:param value="${ticklerCount}"/>
    <fmt:param value="${providerName}"/>
</fmt:message>
<carlos:encode value="${found}"/>
```

Encode the whole sentence, as here. A number that is encoded before it goes into the sentence is a text, and loses the
separators of its thousands. Only if the text in the bundle has tags of its own, encode each value instead:
`<fmt:param value="${carlos:forHtml(providerName)}"/>`.

### Apostrophes

How an apostrophe is written depends on the code that shows the message, not on the message itself:

| Shown by | Write | Because |
|----------|-------|---------|
| `fmt:message` without `fmt:param`, `ResourceBundle.getString`, `LocaleUtils.getMessage` | `l'application` | the text is shown as typed |
| `fmt:message` with `fmt:param`, `PageMessages` in a controller (also without arguments), `MessageFormat` | `l''application` | the formatter drops a single apostrophe and shows every value after it as `{0}` |

A message that is shown both ways must do without an apostrophe. `MessageApostropheUnitTest` reads the
callers and checks all five bundles.

---

## JavaScript i18n Pattern

Never embed hardcoded English strings in `<script>` blocks. Use one of the two
approved patterns below.

### Pattern A: i18n Object (recommended for multiple strings)

Pre-compute all JavaScript-facing strings server-side as a single `var i18n = {}`
object. This keeps all translations in one place and avoids scattered inline scriptlets.

```jsp
<%@ page import="java.util.ResourceBundle" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    // Load the locale-appropriate resource bundle once
    java.util.ResourceBundle oscarResources =
        java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
%>

<script>
    // Pre-computed i18n strings, safely encoded for JavaScript embedding.
    // SafeEncode.forJavaScript() prevents XSS and broken JS string literals.
    var i18n = {
        msgSaveSuccess:    '<%= SafeEncode.forJavaScript(oscarResources.getString("admin.configureFax.msgSaveSuccess")) %>',
        msgTestFailed:     '<%= SafeEncode.forJavaScript(oscarResources.getString("admin.configureFax.msgTestFailed")) %>',
        btnCancel:         '<%= SafeEncode.forJavaScript(oscarResources.getString("global.btnCancel")) %>',
        msgConfirmDelete:  '<%= SafeEncode.forJavaScript(oscarResources.getString("admin.configureFax.msgConfirmDelete")) %>'
    };
</script>
```

Usage in JavaScript:
```javascript
if (!confirm(i18n.msgConfirmDelete)) return;
alert(i18n.msgSaveSuccess);
```

### Pattern B: Individual Constants (for small numbers of strings, ≤3)

When a file needs only one or two translated strings:

```jsp
<%@ page import="java.util.ResourceBundle" %>
<%@ page import="io.github.carlos_emr.carlos.utility.SafeEncode" %>

<%
    java.util.ResourceBundle oscarBundle =
        java.util.ResourceBundle.getBundle("oscarResources", request.getLocale());
%>

<script>
    const i18nSaveError = '<%= SafeEncode.forJavaScript(oscarBundle.getString("tickler.ticklerAdd.errorSaveFailed")) %>';
    const i18nNetworkError = '<%= SafeEncode.forJavaScript(oscarBundle.getString("tickler.ticklerAdd.errorNetworkFailed")) %>';
</script>
```

### Security Requirement

**Always** use `SafeEncode.forJavaScript()` (from `io.github.carlos_emr.carlos.utility.SafeEncode`, the null-safe wrapper over OWASP `Encode`) when embedding
strings into JavaScript. Never use `${someVar}` directly inside `<script>` blocks.

| Context | Correct encoding |
|---------|-----------------|
| JS string literal | `SafeEncode.forJavaScript(value)` |
| JS in HTML event attribute | `SafeEncode.forJavaScriptAttribute(value)` |

### Reference Implementations

- [`demographic/demographiceditdemographic.jsp`](../src/main/webapp/WEB-INF/jsp/demographic/demographiceditdemographic.jsp) — Pattern A (`var i18n = {}` object)
- [`tickler/ticklerAdd.jsp`](../src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp) — Pattern B (individual constants) + `alert()` i18n

---

## UTF-8 Encoding Requirements (Java 25)

Since Java 9, `ResourceBundle.getBundle()` (the mechanism behind JSP `<fmt:message>`
tags) reads `.properties` files as UTF-8, while `Properties.load(InputStream)` still
reads them as ISO 8859-1. CARLOS keeps every `oscarResources_*.properties` file
**ASCII only**, so both readers see exactly the same text. ASCII is a subset of UTF-8,
so the files also pass the `i18n-encoding` UTF-8 check.

### Encoding Rules

1. `oscarResources_*.properties` files contain **ASCII only**: no byte above `0x7F`.
2. Write every accented letter, typographic quote or other non-ASCII character as a
   lowercase `\uXXXX` escape: `\u00e9`, not `é`. A character outside the Basic
   Multilingual Plane (an emoji, for example) takes two escapes, its UTF-16 surrogate
   pair: 😀 is `\ud83d\ude00`.
3. The bundle-parse test's `shouldKeepPropertiesSourceFiles_asciiOnly`
   (`src/test/java/io/github/carlos_emr/carlos/i18n/OscarResourcesBundleParse*Test.java`)
   enforces this for the five locale files (`en`, `es`, `fr`, `pl`, `pt_BR`): a raw
   non-ASCII character in any of them fails the build. A new locale must be added to
   that test's `LOCALES` list along with its bundle.
4. Escapes are hard to proofread, so a PR that adds or changes translations includes
   its back-translation table with the text written out normally. That table is where
   reviewers read the translation.

### Escape Examples

| Character | Write it as |
|-----------|-------------|
| é (e acute) | `\u00e9` |
| à (a grave) | `\u00e0` |
| ç (c cedilla) | `\u00e7` |
| ó (o acute) | `\u00f3` |
| ñ (n tilde) | `\u00f1` |
| ł (l with stroke) | `\u0142` |
| ’ (right single quote) | `\u2019` |
| non-breaking space (French, before `:` `;` `!` `?`) | `\u00a0` |
| 😀 (outside the BMP: a surrogate pair) | `\ud83d\ude00` |

To check the files before committing (no output means they are ASCII only; works with
GNU and BSD/macOS `grep`):

```bash
LC_ALL=C grep -n '[^[:print:][:space:]]' src/main/resources/oscarResources_*.properties
```

`./scripts/check-i18n-properties.sh` runs the same check in its encoding section.

### Validation

Run the encoding check script before committing any properties file changes:

```bash
./scripts/check-i18n-properties.sh
```

The `UTF-8 Encoding Compliance` section of the report flags files that are not valid
UTF-8 or that hold a raw non-ASCII character. In CI, the bundle-parse test enforces the
ASCII-only rule.

---

## CI Validation

### Workflow Location

The i18n validation workflow lives at
[.github/workflows/i18n-validation-workflow.yml](../.github/workflows/i18n-validation-workflow.yml)
and is already active in this repository.

If you need the same checks in another repository or fork, copy that workflow file
into `.github/workflows/`.

### What the CI Checks Validate

The workflow runs on every PR that touches `.properties` files or JSPs and enforces:

| Job | What it checks | What fails |
|-----|---------------|-----------|
| **`i18n-key-parity`** | Full properties sync across all 5 locales | Any missing or orphaned keys |
| **`i18n-new-key-parity`** | New English keys in the PR diff have matching entries in all locales | Keys added to English only |
| **`i18n-encoding`** | All `.properties` files are valid UTF-8 | Files with invalid UTF-8 encoding |
| **`i18n-jsp-bundle`** | Changed JSPs using `fmt:message` have `fmt:setBundle`; no hardcoded `lang="en"` | Missing bundle declaration or static lang |

### How to Fix Each Failure

**Key parity failure** — You added keys to `oscarResources_en.properties` but not to
all other locales:
```properties
# Add to oscarResources_es.properties, _fr, _pl, _pt_BR:
# TODO: translate
admin.newFeature.btnActivate=Activate
```

**Encoding violation** — A `.properties` file is not valid UTF-8:
```bash
# Validate UTF-8 encoding
iconv -f UTF-8 -t UTF-8 src/main/resources/oscarResources_fr.properties >/dev/null
# Fix: ensure your editor/IDE is configured to save the file as UTF-8
```

**Missing fmt:setBundle** — A new or modified JSP uses `fmt:message` without a bundle:
```jsp
<%-- Add after taglib declarations, before <!DOCTYPE> --%>
<fmt:setBundle basename="oscarResources"/>
```

**Hardcoded lang="en"** — A JSP has a static language attribute:
```jsp
<%-- Change from: --%>
<html lang="en">
<%-- To: --%>
<html lang="${pageContext.response.locale.language}">
```

### Running Validation Locally

Run these before pushing any `.properties` or JSP changes:

```bash
# Check all locale files for missing/orphaned keys and encoding issues
./scripts/check-i18n-properties.sh

# Full JSP i18n coverage audit (writes i18n-coverage-report.csv)
./scripts/audit-i18n-coverage.sh

# Quick check of a specific file
awk -F',' '$1 ~ /configureFax/' i18n-coverage-report.csv
```

---

## Domain Priority Order

When planning i18n conversion work, address domains in this order based on clinical
impact and user frequency:

| Priority | Domains | Rationale |
|----------|---------|-----------|
| **1 — Highest** | `admin/`, `provider/`, `demographic/` | Core administrative and patient-facing workflows used daily |
| **2 — High** | `appointment/`, `tickler/`, `schedule/` | Scheduling and task management used throughout the day |
| **3 — Medium** | `billing/`, `encounter/`, `casemgmt/` | Clinical documentation and billing, touched per-encounter |
| **4 — Lower** | `oscarReport/`, `report/`, `oscarResearch/` | Reporting tools, used periodically |
| **5 — Specialized** | `form/` | Clinical forms requiring domain expert translation review |

Within each domain, convert files with `category=none` first (no existing i18n), then
files with `category=partial` (incomplete coverage). Use the audit report CSV to track:

```bash
# List all "none" files in the admin domain, sorted by hardcoded string count
awk -F',' '$2=="admin" && $3=="none" {print $5, $1}' i18n-coverage-report.csv | sort -rn
```
