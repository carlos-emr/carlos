# eForm Library: which editor the Edit pencil opens

Issue [#3166](https://github.com/carlos-emr/carlos/issues/3166) made the **Visual eForm Editor** the
default editor in **Administration ▸ Forms/eForms ▸ Manage eForms**, while keeping the **HTML source
editor** for every form the visual editor cannot change safely.

## Why it is not "visual for everything"

The visual editor does not edit a template's markup in place. It rebuilds the page from its own
widgets and regenerates every script when it saves. A form it produced round-trips. A hand-written
form, a form imported from another EMR or oscargalaxy.org, or a form with custom JavaScript loses that
code on the first visual save, and nobody can reliably prove arbitrary JavaScript is safe to drop.
So the visual editor is the default only for forms it can be shown to own.

## The rule

`EFormEditorResolver.resolve(formHtml)` classifies each template when the library lists it
(`EFormUtil.listEFormsWithEditor`):

| Kind | How it is recognised | Pencil opens | Also on the row |
|---|---|---|---|
| `VISUAL` | the marker the visual editor stamps on every save, `<meta name='carlos-eform-editor' content='visual' data-fingerprint='…'>`, **and** a fingerprint that still matches the rest of the markup | Visual eForm Editor, pre-loaded | **Edit HTML source (Advanced)** (`fa-code`) |
| `CONVERTIBLE` | a marker whose fingerprint no longer matches (changed outside the editor since), a form the editor saved before the marker existed (`<div id="eform_container">` opening with `<form id="inputForm">`), or the eForm Generator's page structure (`id="page1"` and an `id="BGImage…"` image) | HTML source editor (unchanged) | **Open in Visual eForm Editor** (`fa-object-group`), which warns that scripts are not kept |
| `HTML` | anything else, including blank markup | HTML source editor (unchanged) | nothing |

Both editors require [library write access](eform-library-privilege.md). Users with that access can open
the HTML editor (`/eform/efmformmanageredit?fid=<id>`) from every library row. Opening an existing
template in the visual editor also requires clinical eForm read access.

### Why a fingerprint

A marker alone says "the visual editor saved this once". It does not say nobody changed the form
since: a clinic that adds a custom script in the HTML editor would keep the marker, and the next visual
save would silently regenerate the script away. So the editor stamps the marker **last**, over the
finished markup, with a fingerprint of everything else: 32-bit FNV-1a over the UTF-16 code units of the
markup without the marker tag, as eight hex digits (`EFormEditorResolver.fingerprint` in Java,
`eformFingerprint` in the editor). Any later change outside the editor, even line endings, no longer
matches, and the form drops to `CONVERTIBLE`: still one click from the visual editor, but no longer the
default, and the editor warns before converting it. Saving it visually again re-stamps it. The
fingerprint detects change; it is not a security control.

The marker is matched only in the exact form the editor writes; a re-quoted or hand-copied tag is not
proof. Forms the editor saved before #3166 have no marker and are `CONVERTIBLE` until their first visual
save, rather than being trusted on structure alone.

The same check runs in the browser as `isVisualEditorAuthored()` in `visualEformEditor.jsp`, which is
what decides whether the editor shows the "converted" warning. Keep the two in step:
`scripts/eform-visual-editor-routing.test.js` runs the JavaScript against reference values the Java
unit test also asserts, and `VisualEFormEditorDefaultEditRegressionTest` pins the shared constants and
that the marker is stamped after the last rewrite of the source.

## Opening a form in the visual editor

- `/eform/visualEformEditor` opens blank, to create a new eForm (the **Create eForm** menu still opens
  it in a new tab).
- `/eform/visualEformEditor?fid=<id>` opens that form pre-loaded. `ViewVisualEFormEditorController`
  requires [library write access](eform-library-privilege.md) and `_eform` read for a pre-load.
  It accepts GET/HEAD, answers **400** for an invalid ID and **404** for a missing or deleted
  template, and hands the JSP only the parsed integer. Loading through `/ws/rs/eform` requires
  `_eform` read. Saving through that service requires library write access.
- Saving a pre-loaded form updates it (`PUT /ws/rs/eform/<fid>/json`); it never creates a copy.
- The editor attaches itself to a stored form only after that form converted onto the canvas. A
  refused conversion ("unable to convert … lacks any recognisable background images / page
  structure") changes nothing on the page, so **Update Eform** cannot overwrite the stored form with
  an unrelated canvas. This also fixes the in-page **Load Existing E-form** button, which used to
  attach the id even when the conversion was refused. A conversion that fails part-way detaches the
  editor instead of leaving it attached to the previous form; a load that answers after a newer one
  is ignored; and saving is refused while a stored form is still loading, since it would create a copy.
- An `#inputForm` without the editor's `.page_container` pages is refused like any other form the
  editor cannot convert.
- Once attached, a banner names the form (`#<fid>`) and links to its HTML source. A converted form
  (one the editor did not write) also gets a warning dialog and a banner note that saving replaces its
  scripts.

## Inside the Administration panel

The HTML editor is injected into the panel as an AJAX fragment. The visual editor cannot be: it is a
full page with its own jQuery UI, globals and keyboard handlers. Inside the panel its links are
therefore framed in the panel's `#myFrame`, through the shell's own loader `carlosOpenInAdminFrame()`
(`administration/leftNav.jspf`, also used by the `.xlink` sections). The click handler lives in
`eform/efmFooter.jspf`. Opened standalone, the same link navigates the same tab, as the HTML editor
does.

## Not covered here

- Developer-locked forms (Rourke, Ontario lab requisition, Rich Text Letter), discussed on #3166, are
  a separate change. Today they fall in the `HTML` kind because they have no visual-editor structure.
- Direct REST updates through `PUT /ws/rs/eform/<fid>/json` without `baseFingerprint` (and the HTML
  source editor) remain last-save-wins. Visual editor updates send `baseFormName` and
  `baseFingerprint` on both `PUT /ws/rs/eform/<fid>/json` and `PUT /ws/rs/eform/<fid>/pdf-pages`
  and use the row-locked check described below.

## Tests

- `EFormEditorResolverUnitTest`, `ViewVisualEFormEditorControllerUnitTest`, `EFormUtilIntegrationTest`,
  `VisualEFormEditorDefaultEditRegressionTest`
- `scripts/eform-visual-editor-routing.test.js` (`node --test`)
- `scripts/eform-visual-editor-default-edit-playwright-checks.js`
  (`npm run test:eform-visual-editor-default-edit-playwright`)

## Import a blank PDF in the Visual eForm Editor

1. Open **Page Setup** and choose **Import PDF**. Use a blank template. A filled or flattened scan can
   contain patient information in its pixels. Review every page before saving it to the shared library.
2. **PDF fields first** keeps embedded form controls and looks for additional blank lines and boxes.
   **Visual detection** uses lines and boxes alone. **Background only** adds the page images for manual
   editing. The editor uses the empty first page when available and otherwise appends pages.
3. Review the highlighted areas, exclude unwanted suggestions, and edit the generated names and
   oscarDB tags. Names must be unique, start with `pdf_` and fit within 30 characters including
   the prefix and any suffix.
   Verify each tag against the intended person and date format. Separate birth-date boxes can use
   `dob_year`, `dob_month` and `dob_day` when available in the site's catalogue. Selecting one of
   these tags removes the full-date calendar. Check whether a field refers to a relative, dependent
   or policyholder. Leave those fields and health-card issue and expiry dates untagged unless you
   have an appropriate tag. Signatures require opt-in.
4. Choose **Apply** to add editable widgets. **Undo last batch** reverses the last application before
   saving. For an existing background, select a page or all pages and use **Detect missing fields**.
   **Auto-tag untagged fields** proposes tags from existing text field names without replacing set tags.
   Choose tags manually for `pdf_` names that reach the 30-character limit. A shortened name can
   omit details such as “of spouse” or “expiry date”.
5. Save the template, reopen it, and check the layout and print preview. Pages of different shapes fit
   proportionally inside the common editor page size. Check the margins on landscape pages.

For earlier PDF imports, compare the saved tags with the original PDF. A generic field name can
hide who the field belongs to or which part of a date it needs. Correct any misplaced tags before
using the template. Re-saving in the editor with PDF import enabled removes calendars from fields
already tagged with a single birth-date part. Existing tags stay as assigned.

PDF parsing and English OCR run in the browser using local assets. The PDF stays on the workstation.
Saving sends the template HTML and rendered PNG backgrounds to CARLOS EMR. Only use unencrypted PDFs
up to 20 MiB. XFA-only forms are unsupported. Save at most 20 new pages and about 9 MiB of PNG data
at a time. OCR has 60 seconds per page, including the time to load its language data. If it
times out or misses a label, place or tag the field manually. For a large scan, import smaller sections.

Administrators can disable import with `eform.pdf_import.enabled=false`. Existing templates continue
to use the ordinary eForm image directory. Saves run asynchronously with an in-flight lock so large
page batches do not freeze the editor tab. Saves with new pages use `POST /ws/rs/eform/pdf-pages`
or `PUT /ws/rs/eform/{id}/pdf-pages` and require library write access; subsequent visual edits
without new pages use `PUT /ws/rs/eform/{id}/json`. On any visual editor update, the editor sends
the original library name (`baseFormName`) and HTML fingerprint (`baseFingerprint`), and the server
checks both against the active template under a row lock. If someone else renamed or edited it,
reopen the current version before applying changes again. Retrying an identical create or update
save after a lost response is safe and reuses the published template and page images.

### Background recovery

The Image Library prevents replacement of generated page images. It also blocks deletion while
any template or saved patient form still uses the image, including retired versions. Newly
generated pages embed the server UTC date (`pdf-YYYYMMDD-<32 hex digits>.png`, with legacy
`pdf-<32 hex digits>.png` still recognized) so deletion checks bound the `eform_data` lookup to
the existing `form_date` index (plus any null-dated legacy rows) and refuse synchronous deletion
if more than 10,000 filed forms exist in that window. To change a reviewed background, import its
replacement in the editor.
Normal save failures roll back newly published files. A process interruption can leave unreferenced
pages behind. After recovery, a library administrator can compare the image list with the affected
save and remove confirmed, unused `pdf-YYYYMMDD-<32 hex digits>.png` (or legacy
`pdf-<32 hex digits>.png`) pages through the Image Library. Check for an interrupted save waiting
to retry first. Do not remove files directly from shared storage.
