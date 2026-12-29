# Patient Letter Templates

How CARLOS manages, validates, and prints clinic patient letters safely as canonical UTF-8 HTML
documents instead of compiled JasperReports (`.jrxml`) programs.

---

## Authoring

### Starting from the starter template

Reporting administrators download the starter template from **Manage Letters > Download the starter template** (`/report/DownloadLetter?starter=true`), stored at
`src/main/resources/patient-letter-templates/starter-letter.html`:

```html
<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<title>Clinic letter</title>
<style>
body { font-size: 12pt; line-height: 1.4; }
.letterhead { border-bottom: 1px solid #444444; padding-bottom: 8px; margin-bottom: 24px; }
.address { margin-bottom: 24px; }
.signature { margin-top: 48px; }
</style>
</head>
<body>
<div class="letterhead"><strong>${clinic_name}</strong><br>${clinic_addressLineFull}<br>${clinic_phone}</div>
<p>${today}</p>
<div class="address">${first_last_name}<br>${addressline}</div>
<p>Dear ${patient_nameF},</p>
<p>Our records show that it is time to book your next visit. Please call the clinic at ${clinic_phone}.</p>
<p data-carlos-if="next_appt_date">Your next appointment is on ${next_appt_date}.</p>
<p data-carlos-unless="next_appt_date">You have no appointment booked.</p>
<p class="signature">Sincerely,<br>${doctor}</p>
</body>
</html>
```

### Placeholders (`${token}`)

- Write placeholders in body text as `${name}`, matching `[A-Za-z_][A-Za-z0-9_-]{0,63}`.
- Valid names come dynamically from `PatientLetterTokenLoader.knownTokens()`, which reads every non-JSON `<ap-name>` configured in eForms (`EFormLoader`, backed by `src/main/resources/oscar/eform/apconfig.xml`).
- **Manage Letters** displays every currently allowed `${token}` under **Placeholders you can use**.
- Values are substituted strictly as DOM text nodes (`PatientLetterHtmlComposer`), so HTML special characters in patient fields never become markup or re-expand placeholders.
- Line breaks inside resolved values become `<br>` elements; missing or null values become empty strings.
- Placeholders must stay in body text nodes without split formatting tags across `${...}` and must not appear inside attribute values or `<style>` stylesheets.

### Conditional blocks

- `data-carlos-if="token"` retains the element and its children only when `token` resolves to a non-blank value for the patient; otherwise the element is removed before rendering.
- `data-carlos-unless="token"` retains the element and its children only when `token` resolves to null or blank.
- Conditional attributes are allowed only on body content elements (not `html`, `head`, `title`, `meta`, `style`, or `body`) and must reference a known token name. Both conditions may be present on the same element.
- **Preview** (`report/PreviewLetter?reportID=...`) keeps all conditional blocks visible and displays each placeholder literally as `[token]`.

### Allowed HTML elements and attributes

`PatientLetterTemplateVocabulary` enforces a default-deny allowlist on every tag and attribute:

- **Document wrapper elements**: `html`, `head`, `title` (dropped from canonical output), `meta` (canonicalized as `<meta charset="utf-8">`), `style`, `body`
- **Global attributes (all elements)**: `class` (at most 8 space-separated identifiers), `id`, `lang`, `dir` (`ltr` or `rtl`), `style`
- **Condition attributes (body content elements only)**: `data-carlos-if`, `data-carlos-unless`
- **Block & section elements**: `div`, `p`, `h1`, `h2`, `h3`, `h4`, `h5`, `h6` (optional `align`: `left`, `center`, `right`, `justify`); `blockquote`, `pre`, `address`, `br`, `hr`
- **Inline text elements**: `span`, `strong`, `b`, `em`, `i`, `u`, `s`, `sub`, `sup`, `small`
- **Lists**: `ul`, `li`; `ol` (`start` `1..9999`, `type` `1|a|A|i|I`)
- **Tables**: `table` (`border`, `cellpadding`, `cellspacing` `0..99`; `width` `0..9999` or `%`; `align`), `caption`, `colgroup` & `col` (`span` `1..100`, `width`), `thead`, `tbody`, `tfoot`, `tr` (`align`, `valign`: `top|middle|bottom|baseline`), `th` & `td` (`colspan`, `rowspan` `1..100`; `width`, `height`, `align`, `valign`)
- **Images**: `img` (`src`, `alt` up to 200 chars, `width`, `height`)

Disallowed features (refused at upload): scripts, forms/inputs, iframes/objects/embeds, links/anchors (`<a>`), `<link>`, `<base>`, `<svg>`, event handlers (`on*`), `url(...)` in CSS, `@`-rules, and any external URLs.

### Allowed CSS properties and selectors

`PatientLetterCss` allows CSS 2.1 declarations in `style` attributes and `<style>` blocks:

- **Selectors**: Element names (allowed body elements or `*`), `.class`, `#id`, up to 4 qualifiers per compound selector, up to 6 compound selectors combined via whitespace or `>`. Closed `/* ... */` comments are stripped; unclosed comments, backslashes, `@`-rules, `<`, and `$` are refused.
- **Typography & color**: `color`, `background-color`, `font`, `font-family`, `font-size`, `font-style`, `font-weight`, `font-variant`, `line-height`, `letter-spacing`, `word-spacing`, `text-align`, `text-decoration`, `text-indent`, `text-transform`, `vertical-align`, `white-space`, `direction`
- **Spacing, sizing, borders & layout**: `margin`, `margin-top`, `margin-right`, `margin-bottom`, `margin-left`, `padding`, `padding-top`, `padding-right`, `padding-bottom`, `padding-left`, `border`, `border-top`, `border-right`, `border-bottom`, `border-left`, `border-width`, `border-style`, `border-color`, `border-top-width`, `border-right-width`, `border-bottom-width`, `border-left-width`, `border-top-style`, `border-right-style`, `border-bottom-style`, `border-left-style`, `border-top-color`, `border-right-color`, `border-bottom-color`, `border-left-color`, `border-collapse`, `border-spacing`, `width`, `height`, `min-width`, `max-width`, `min-height`, `max-height`, `display` (`block|inline|inline-block|table|table-row|table-cell|list-item`), `float`, `clear`, `position` (`static|relative|absolute`), `top`, `right`, `bottom`, `left`
- **Lists, tables & pagination**: `page-break-before`, `page-break-after`, `page-break-inside`, `list-style-type`, `list-style-position`, `table-layout`, `caption-side`, `empty-cells`, `orphans`, `widows`

### Embedding a clinic logo

External image URLs are never fetched. To embed a logo, encode a raster PNG, JPEG, or GIF (up to 256 KiB decoded) as a `data:` URI in `<img src="data:image/png;base64,...">`:

`PatientLetterImage` decodes the base64 payload, checks the file magic bytes match `png`, `jpeg`, or `gif`, rejects unpadded/empty/oversized images, and re-encodes the URI canonically.

### Page layout and font behavior

`PatientLetterPdfService` prints letters through `HtmlPdfRenderService` (`HtmlPdfRenderSource.PATIENT_LETTER`). Output properties are fixed by the central HTML-to-PDF renderer (property `H8` in `docs/html-pdf-rendering.md`): US Letter (`8.5 x 11 in`), 10 mm margins, automatic scaling to fit width, and bundled DejaVu Sans (with WenQuanYi Micro Hei and Symbola fallbacks) regardless of `font-family` or `@page` CSS rules.

### Resource limits

| Limit | Cap |
|---|---|
| Uploaded HTML size | 1 MiB (`1,048,576` bytes UTF-8) |
| Rendered elements / DOM depth | 5,000 elements / depth 60 |
| Body text length | 200,000 characters |
| Attribute value / `alt` text / class count | 1,024 chars / 200 chars / 8 classes per element |
| Placeholders / conditional attributes | 500 placeholders / 100 conditions |
| Stylesheets | 50,000 chars / 500 rules / 200 chars per declaration value |
| Embedded images | 8 images / 256 KiB (`262,144` bytes) each |
| Reported problems per refused upload | Up to 20 (`PatientLetterTemplateException.MAX_REPORTED_PROBLEMS`) |
| PDF length & preview retry | 20 pages per letter (`PatientLetterPdfService.MAX_PAGES_PER_LETTER`); 3 tries for transient memory pressure |

### Re-creating a legacy `.jrxml` letter

Existing `.jrxml` rows in `report_letters` remain downloadable from **Manage Letters**, display the **Needs replacement** badge with no **Preview** action, are excluded from the **Generate Letters** template list, and are never compiled:

1. Download the old `.jrxml` from **Manage Letters** (stored as `.jrxml`) so you can read its text and layout.
2. Download the starter HTML template (**Download the starter template**).
3. Copy the letter wording into HTML using allowed elements, CSS rules, and `${token}` placeholders from the **Placeholders you can use** list.
4. Upload the HTML file with a new name in **Manage Letters**, verify its layout with **Preview**, and delete the old `.jrxml` entry.

---

## Refusals

When an uploaded template is rejected, `ManagePatientLettersController` responds with HTTP `400` (`503` on transient renderer memory busyness), stores nothing, and lists every problem (`PatientLetterTemplateException.Problem`) in `#letterUploadFailed`:

| `Reason` | UI Message Key & Text (`oscarResources`) | What to change |
|---|---|---|
| `LEGACY_FORMAT` | `report.ManageLetters.refused.legacyFormat` — JasperReports (`.jrxml`) letter templates are no longer accepted. Re-create the letter as an HTML template, starting from the starter template on this page. | Re-author the letter as HTML starting from `starter-letter.html`. |
| `NOT_HTML` | `report.ManageLetters.refused.notATemplate` — The file is not an HTML letter template saved as UTF-8 text. | Ensure the upload is non-empty valid UTF-8 HTML containing markup (no control bytes or binary files). |
| `TOO_LARGE`, `TOO_COMPLEX` | `report.ManageLetters.refused.tooLarge` — The template is too large or too complex. Letter templates are limited to 1 MB. | Keep the file under 1 MiB and within element, depth, text, placeholder, and condition caps. |
| `UNSUPPORTED_ELEMENT`, `UNSUPPORTED_ATTRIBUTE`, `UNSUPPORTED_VALUE` | `report.ManageLetters.refused.unsupportedContent` — Letter templates cannot use `{0}`. | Remove the named tag/attribute (e.g. `script`, `a`, `on*`, invalid `align`/`colspan`) or pick an allowed HTML element/attribute. |
| `UNSUPPORTED_STYLE` | `report.ManageLetters.refused.unsupportedStyle` — This style is not supported in letter templates: `{0}` | Remove unsupported CSS properties (e.g. `background-image`), `url()`, comments, `@`-rules, or unrecognized selectors. |
| `UNSUPPORTED_IMAGE` | `report.ManageLetters.refused.unsupportedImage` — Pictures must be embedded PNG, JPEG or GIF images of at most 256 KB each. | Embed valid base64 PNG/JPEG/GIF data URIs (`<= 256 KiB` each, max 8 per letter). |
| `UNKNOWN_PLACEHOLDER` | `report.ManageLetters.refused.unknownPlaceholder` — `{0}` is not a CARLOS placeholder. Check it against the placeholder list on this page. | Replace `{0}` with an exact token name listed on **Manage Letters**. |
| `MALFORMED_PLACEHOLDER` | `report.ManageLetters.refused.malformedPlaceholder` — A placeholder is incomplete, or is used where it cannot be. Write it as `${name}` in the text of the letter, with no change of formatting inside it. | Write `${name}` cleanly inside body text without HTML tags inside the braces or `${...}` inside attributes/CSS. |
| `CANNOT_PRINT` | `report.ManageLetters.refused.cannotPrint` — CARLOS could not print this template as written. Simplify its layout and try again. | Simplify complex tables/layouts, verify valid image/CSS rendering, or reduce page count to `<= 20`. |

---

## Security boundary

### Five defense-in-depth layers

1. **Privilege separation (`PatientLetterTemplateAccess`)**: Listing (`ViewManageLettersController`), uploading (`ManagePatientLettersController`), previewing (`PreviewPatientLetterController`), downloading (`DownloadPatientLettersController`), and archiving (`DeletePatientLettersController`) letter templates require `_admin` write or `_admin.reporting` write. Clinical letter generation (`GeneratePatientLettersController`, `GenerateEnvelopesController`) requires `_report` read.
2. **No JasperReports in patient letters (`PatientLetterArchitectureUnitTest`)**: No class in `io.github.carlos_emr.carlos.report.letter`, `PatientLetterBatchService`, `ManageLetters`, or any `*PatientLetter*Controller` / `ViewManageLettersController` may reference `net.sf.jasperreports`. Stored `.jrxml` rows are never compiled or passed to JasperReports.
3. **Default-deny parser and re-parse on every use (`PatientLetterTemplateParser`)**: Strips an optional leading UTF-8 BOM, rejects control characters and invalid UTF-8, checks elements/attributes (`PatientLetterTemplateVocabulary`), CSS (`PatientLetterCss`), raster `data:` URIs (`PatientLetterImage`), placeholders, and conditions into a brand-new canonical DOM. Only canonical UTF-8 HTML is persisted on upload, and stored database bytes are re-parsed cleanly before every preview (`PreviewPatientLetterController`) or batch generation (`PatientLetterBatchService`).
4. **Text-node-only patient substitution (`PatientLetterHtmlComposer`)**: Evaluates `data-carlos-if` / `data-carlos-unless` structurally and replaces `${token}` values only with jsoup `TextNode` instances (and `<br>` for newlines). Values never participate in HTML parsing or placeholder re-expansion.
5. **Isolated PDF printing and sandboxed downloads (`PatientLetterPdfService`, `DownloadPatientLettersController`)**:
   - `PatientLetterPdfService` invokes `HtmlPdfRenderService` using a fresh owner-only (`rwx------`) empty temp directory as both `baseDirectory` and the only `allowedDirectories` entry, refuses any non-`INFO` degradation (such as `SAFE_MODE`, `TEXT_ONLY`, `IMAGE_UNAVAILABLE`, `FALLBACK_FONT_UNAVAILABLE`), retries `IMAGES_OMITTED_FOR_MEMORY` up to 3 attempts before failing cleanly (`BUSY`), verifies `%PDF`, enforces `<= 20` pages, and deletes the temporary directory in `finally`.
   - `DownloadPatientLettersController` never serves templates inline as active HTML documents (`application/octet-stream`, `Content-Disposition: attachment; filename="letter-template-<id>.html"` or `.jrxml` / `-starter.html`, `X-Content-Type-Options: nosniff`, `Content-Security-Policy: sandbox; default-src 'none'`). `PreviewPatientLetterController` streams inline `application/pdf` with `nosniff`.

### Why `.jrxml` was retired rather than restricted (JasperReports 7.1.0 facts)

1. The `net.sf.jasperreports.classfilter.enabled` property sometimes cited in security reports does not exist in JasperReports 7.1.0; the real properties are `net.sf.jasperreports.report.class.filter.enabled` and `net.sf.jasperreports.report.class.whitelist.*`.
2. JasperReports' class filter is only reliable JVM-wide because compiled evaluator classes are cached across contexts; an unfiltered template cached first bypasses later context-scoped filtering, and enabling it JVM-wide affects all built-in Jasper reports.
3. `jasper.reports.compile.class.path` does not restrict application class visibility because CARLOS builds the JDK compiler class path from the web application class loader. Report expressions can call application code.
4. Legacy pre-JR7 `.jrxml` templates cannot even be loaded by JasperReports 7 (`Unable to load report`); any migrated letter requires re-authoring for JasperReports 7 regardless.
5. Only a single bare parameter expression is evaluated without compiling Java code; normal expressions (including string concatenation) invoke the Java compiler.
6. JasperReports' simple-text expression mode re-expands placeholders inside supplied values, causing infinite recursion / `StackOverflowError` on crafted patient text.
7. Blocking compilation alone does not prevent `<image>` expressions from reading local files from disk via path, even under restrictive report context properties.
8. JRXML parsing accepts element properties written as child XML tags (`<scriptletClass>...</scriptletClass>`), allowing attribute-only XML allowlists to be bypassed.

### Architectural boundary rule

Nothing outside `io.github.carlos_emr.carlos.report.letter` renders or composes patient letter templates. `PatientLetterPdfService` is the sole caller for `HtmlPdfRenderSource.PATIENT_LETTER`, keeping authorization, validation, text substitution, and isolated printing in one audited pipeline.
