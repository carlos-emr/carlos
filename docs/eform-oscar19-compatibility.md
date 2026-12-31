# OSCAR 19 eForms in CARLOS

A clinic's eForms are its own data: HTML and script written for OSCAR 19, stored in
the database and the eForm image library, and imported unchanged. CARLOS does not
edit them. Where such a form asks for something by its OSCAR 19 name, CARLOS answers
on the server. This page lists those answers and where each one is decided, using the
Rourke Baby Record 2014 eForm as the worked example.

## Installing the Rourke form

The Rourke Baby Record is licensed work, so CARLOS does not contain it. The files are in
`legacy-eforms/` of [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke).
Either of these works on a fresh CARLOS; a clinic migrated from OSCAR 19 already has
the form and its files.

- **Import tab.** Administration > Forms/eForms > Import, with `rbr2014.zip`.
  This registers the form (its April 2016 HTML) and puts its script, images, chart
  PDFs and chart layouts in the eForm image library in one step.
- **SQL plus files.** `sudo carlos-ctl db < RourkeEform.sql` loads the later
  "2020 v6" HTML. Upload the supporting files from `rbr2014.zip` or import the ZIP
  before loading the SQL.

The Nipissing (NDDS) follow-up forms in `release/ndss.sql` also need the clinic's
licensed images, stylesheet and script in the eForm image library. CARLOS does
not include these files. See `release/README.md` for the assets each eForm needs.

`EFormReleaseBundleUnitTest` imports a synthetic package of the same shape and reads the
shipped SQL, so SQL that stops being loadable fails the build. An archive whose
`eform.properties` names an HTML file it does not hold is refused before anything is
registered or published, and the Import tab says which form and which file
(`EFormImportHtmlMissingException`, `eform.importHtmlMissing`).

## What a form asks for, and who answers

| The form asks for | Answered by |
|---|---|
| `../eform/efmOpenEformByName.do?eform_name=…` after Sign & Save | `OpenEFormByNameController` |
| `../eform/efmPrintPDF.do?submit=graph` (growth chart buttons) | `PrintPDFController`, then `EFormPDFServlet` |
| A page by its OSCAR 19 `.jsp` address | `LegacyPageRedirectFilter` |
| `../js/jquery-1.9.1.min.js`, `../share/javascript/prototype.js` | `EForm` script aliases: current jQuery with `jquery-compat.js`, and `prototype-compat.js` |
| `<familyhistory>`, `<riskfactors>`, `<tickler>` in its save template | `EFormUtil.writeEformTemplate` |

## A request CARLOS cannot meet gets a page, not a bare status

A form opens follow-up forms and charts in the clinician's window, usually straight
after a save. A bare 404 or 500 there reads as "my save failed". `EFormNotice`
renders `/WEB-INF/jsp/eform/efmNotice.jsp` with the failing status kept, and says in
the clinician's language what was asked for, why it was not done, and what to do.

| Case | Status | Decided in |
|---|---|---|
| Follow-up form of that name is not installed | 404 | `OpenEFormByNameController` |
| No form name, or no patient, on the request | 400 | `OpenEFormByNameController` |
| Chart PDF or layout file is not in the image library | 404 | `EFormPDFServlet` |
| Patient's record has no complete date of birth | 409 | `EFormPrintPDFUtil.getFrmRourkeGraph` |
| Form could not choose the boys' or the girls' chart | 409 | `EFormPrintPDFUtil.getFrmRourkeGraph` |
| Graph type other than `LENGTH` or `HEAD_CIRC` | 400 | `EFormPrintPDFUtil.getFrmRourkeGraph` |
| Patient is not on file | 404 | `EFormPrintPDFUtil.getFrmRourkeGraph` |

The notice names a form or a file, never a patient. The name can come straight from a
link (`eform_name`), so `EFormNotice.shownDetail` repeats it only when it reads as a
name: at most 100 letters, digits, spaces and `.,:()'&+#_-` (the colon is in the name
the Rourke form chains to, "Summary Report: Well Baby Visit"), with no full stop
followed by a space. That leaves no room for an `https://` address, a path or a second
sentence ("Session expired. Sign in again at https://..."). Anything else leaves that
line out; the heading and message still say what was not done. The page's
`lang` and its text come from one locale, `LocaleUtils.resolveBundleLocale`, so a
browser whose first language has no wording (German, then French) gets French text
under `lang="fr"`, not `lang="de"`. Add a case by calling
`EFormNotice.describe` (when a controller shows the notice page) or `EFormNotice.forward`
(servlet, or a handler that then returns `null`), with resource keys present in all five
`oscarResources_*.properties` files. Set the status with `setStatus`; `sendError`
hands the response to the container's error page and the explanation is lost.

The Rourke form opens "Summary Report: Well Baby Visit" after each Sign & Save unless
the visit calls for a Nipissing (NDDS) form. CARLOS does not ship that summary form,
so a clinic that has not imported its own sees the "not installed" notice.

The NDDS forms themselves are not covered here. They open, but they ask for their
images as `${oscar_image_path}/NDDS_6month.png` (a leading slash the image route
refuses) and for OSCAR 19 scripts CARLOS does not ship (`bootstrap-datepicker.js`,
`jquery.validate.js`), so they do not yet work as they did.

## The form's own Sign & Save button

The floating toolbar hides a form's submit button because the toolbar's Save presses
it (`hideElements` and `remoteSave` in `eform_floating_toolbar.js`). Save finds that
button by `name="SubmitButton"`. A script button that has only `id="SubmitButton"`
is never pressed: Save falls through to a plain submit, and the button's own handler
does not run. The Rourke form's "Sign & Save" is such a button. Its handler marks the
record signed, sends the risk factors and family history to the chart, and opens the
next screening form.

`isScriptOnlySubmitButton` therefore leaves that button on the page: `type="button"`,
found by id, with no control named `SubmitButton`. Native submit controls, named
buttons and the manager preview are treated as before.

A click on the kept button first runs the steps the toolbar's Save runs before it
saves (`prepareSaveBeforeScriptOnlySubmit`): the subject check (`eFormValidationBlocked`,
which stops the click if it fails), the image placeholders, the toolbar's subject and
the state of the boxes and lists (see below) put into the form. It listens in the
capture phase on the document, so it runs before the button's own `onclick`. The Rourke handler then writes its own
"Submitted …" subject, as in OSCAR 19; another form's handler saves what the toolbar
would have. `scripts/eform-toolbar-script-submit-button.test.js` pins each case.

### Saving the Rourke form

The clinician sees three ways to save a new Rourke record: the toolbar's Save and
the form's own Save Draft and Sign & Save. They are not the same:

| Button | Stores the record with the subject | Also |
|---|---|---|
| Toolbar Save | from the toolbar's Subject box (empty unless typed) | nothing |
| Save Draft | "Draft copy" | nothing |
| Sign & Save | "Submitted *date*, creator: *provider*", after a confirmation | adds the new risk factor and family history entries to the chart, then opens the next screening form |

Sign & Save posts in the background and opens the next form only after the save is
answered, so a "not installed" notice there means the record is saved. Its
`<tickler>` template never fires: the assignee is set only by `frms_ready()`, which
nothing in the form calls.

A growth chart button posts the whole form to `efmPrintPDF.do` in a new tab. The packaged
WAF treats that post like the save: exclusion 1099 lists both print routes beside
`eform/addEForm`, so prose split across two fields is not read as a smuggled request line
(`scripts/waf/check-clinical-policy.py`, `SAME_FORM_ROUTES`). It also
leaves the form pointed at that route and the hidden weights converted to kilograms.
The form's own buttons put both back before they save. The toolbar cannot, so after a
chart its Save, and Download, Fax and Email, which save first, say "The form could
not be saved" and store nothing. Use Save Draft or Sign & Save. `submitEForm` drops
the abandoned action's flag, so Save Draft does not carry it into the download, fax
or email workflow. It also takes down the locked spinner, which had covered the form
until a reload (`scripts/eform-toolbar-missing-form.test.js`).

The toolbar guards against a double save by marking the form busy until the page
navigates. A submission to another window never navigates this page, so it is not
guarded (`replacesThisPage` in `eform_floating_toolbar.js`): marking it had left the
next chart, Save Draft and the toolbar's Save doing nothing until a reload. The
form's target is read as the attribute: a form control named `target` hides the
form's `target` property and would otherwise take a same-window save out of the
guard. `scripts/eform-submission-guard.test.js` pins this.

### The toolbar's Attach button

The eForm pages load jQuery 3.7.1, `jquery-compat.js` and jQuery UI ahead of the form's
own scripts. The Rourke form then loads its own jQuery (`../js/jquery-1.9.1.min.js`,
served as the legacy jQuery + compat bundle) and calls `jQuery.noConflict()`, which
gives back only `$`. `window.jQuery` is left as the form's copy, which has no jQuery UI,
and the toolbar's Attach dialog called `.dialog()` on it and failed with the toolbar
greyed out. FIB-4 and the Rich Text Letter load their own jQuery the same way.

`eform/eformFloatingToolbar/eform_page_jquery.js` runs straight after jQuery UI and
keeps that copy as `window.__carlosEformJQuery` (first value wins). The Attach
handler opens the picker with it (`eformToolbarJQuery`), and says so without
disabling the toolbar if no copy with jQuery UI is available.
`scripts/eform-toolbar-attach-jquery.test.js` and
`EFormJspMigrationRegressionTest` pin this.

**Not decided: saving a signed record.** Once the subject starts "Submitted", the
form hides Save Draft and Sign & Save, as in OSCAR 19, where that ended editing. The
toolbar's Save, Download, Fax and Email still save a new copy, and each copy writes
the record's risk factor and family history entries to the chart again, because the
signed record keeps them in the fields its template reads. Blocking those actions on
a signed record would also block faxing it, so this needs a decision.

## Boxes and lists that were cleared or share a name

The saved copy of a form is its template with the posted values written into it. A
browser posts nothing for an unticked checkbox or an emptied multiple select, so a box
that starts ticked would come back ticked. It posts only `on` for a box without a
`value`, so among boxes that share a name the server could not tell which was ticked.

Each save therefore also posts one `carlos-choice-state` argument (section
`eform-choice-state` of `eform_floating_toolbar.js`, read by `EFormChoiceState`). It
says which boxes of a name were ticked, unticked or disabled, and which multiple
selects were empty. It is base64url text in a single argument, so that field names from
the template reach the WAF neither as many arguments nor as text to scan.

`EFormCheckboxGroup` ticks boxes by the posted values and, where those do not decide it,
by the reported positions. Only a box or list the page reported is cleared. One that the
form's own script disabled or removed is not reported and stays as the template has it,
as does everything on a page that posts no report.

`eform_values`, the save templates and the eForm reports still hold one value per name.
Boxes that share a name can be told apart only on the saved form, so give each box its
own name in a new form; `EFormShippedTemplateRoundTripUnitTest` requires it of the forms
in `release/`.

## The "legacy timer" advisory

`eform-runtime-compat.js` warns when an enforced Content-Security-Policy stops a
timer script. CARLOS also sends a report-only nonce policy on every page, and a
report-only violation blocks nothing, so the shim ignores events whose `disposition`
is `report`. Counting them had put the advisory on every eForm that has an inline
event handler (`scripts/eform-timer-compat-report-only.test.js`).

The advisory lies over the form until the user closes it, and does not come back on that
page. Like every notice that CARLOS lays over an eForm it is never printed: a browser
repeats a fixed box on every page, so a new one needs its `@media print` rule and its line
in `EFormBrowserPdfService` for the PDF (`scripts/eform-notice-print.test.js`).

## Automatic ticklers of the eForm Generator

A form built with "Include automatic ticklers" posts its own request to `/ws/rs/tickler/add`
and submits itself once that request has succeeded. Templates and saved copies keep the
script they were generated with, here or in OSCAR 19, so `superviseGeneratorTickler` in
`eform_floating_toolbar.js` stands between that script and its answer:

- The form is saved whatever becomes of the tickler. When it is refused, the clinician is told
  first and arranges the follow-up. The patient check of the route stays as strict as it is.
- A saved copy does not ask for another tickler, and the clinician is told so. Every later save,
  print, download and fax stores a new copy, and each would otherwise add one more reminder.
- One page asks for one tickler, however often Save is pressed.
- The older script cuts its dates out of `toISOString()`, the UTC day. It gets the clinic's day.

The visual editor's forms do not post a request; `EFormFollowUpTicklerService` sets their tickler.
It marks each attachment made by this workflow. Saving or previewing a copy can reuse the pending
reminder through that link, even if the language changes. Manual attachments and links made before
the marker was added do not count as automatic follow-ups.
`scripts/eform-generator-tickler.test.js` runs the generator's present script and an older one.

## Document mode

Keep standards mode on screen and in browser PDFs for templates written without a
doctype. This keeps the toolbar, scoped Bootstrap styles and PDF page measurements
in the same mode. OSCAR 19 used quirks mode for these forms. In standards mode a
field such as `left:300` loses its position, and padding and borders can push an
input across a printed box.

Both interactive views and `EFormPdfHtmlPipeline` use the blank template
(`eform.form_html`) for this decision. A saved instance is unreliable evidence:
`ConvertToEdoc.parseDocument` prepends an HTML5 doctype unless the text after Java
`trim()` starts with `<!doctype`, ignoring case. Saving serializes that document
into `eform_data.form_data`. A leading comment, XML declaration or byte order mark
therefore triggers the prepend. A leading declaration, even the shipped Ontario
Lab form's `<!DOCTYPE>`, is left to the browser and receives no compatibility layer.

For a template that triggers the prepend, `EFormLegacyLayout` restores these
defaults on the display copy and in the PDF, including print, fax, attachments
and CDS export:

- Text inputs and textareas include borders and padding in their size. Image
  inputs keep their own sizing.
- Tables reset inherited text settings. Forms get a 1em bottom margin and
  left- or right-aligned images get a 3px gap on the text side.
- In a PDF sized to a scanned page, a jSignature canvas aligns to the top of
  its line. This keeps space below the text baseline from pushing a signature
  at the bottom of the page onto a separate sheet.
- The first stylesheet uses `@layer carlos-quirks` and zero-specificity
  `:where()` selectors so the form's own unlayered rules win.
- Nonzero unitless CSS lengths gain `px` in style attributes, style blocks and
  the form's linked CSS served by the eForm asset handlers. Unitless
  `line-height` remains a multiplier. The handlers pass through unrelated
  assets, integrity-pinned sheets and sheets larger than 2 MiB unchanged.

Neither the layer nor its length conversions are saved. An imported instance
whose blank template is gone retains its previous PDF mode. A Rich Text Letter
printed as a separate document keeps its own styles.

This restores common scanned-page layouts. Flow layouts such as the Rourke Baby
Record can still reflow. [Survey the clinic's templates](eform-corpus-soak-method.md#document-mode-survey)
and check page breaks in the actual PDF before migration.

## OSCAR 19 page addresses

`LegacyPageRedirectFilter` redirects GET and HEAD requests for a closed list of
OSCAR 19 `.jsp` pages to the CARLOS route, keeping the query string. `.jsp` paths
never reach the page servlet, so without it the links are a 404. To add a page, add one entry
to `LEGACY_PAGES`; `LegacyPageRedirectFilterUnitTest` fails unless the target is a
page address. Never turn the list into a pattern: a rule that maps any
`x.jsp` to a route would expose views that have no controller to check the rights.

The consultation request page reads `service` (a service name) or `serviceId`, and
`specialist`, from a new-request link, as OSCAR 19 did, and preselects them
(`resolveLaunchReferral` in `ConsultationFormRequest.jsp`). A specialist who does not
offer the named service is not preselected.

## Growth chart files

A growth button posts the whole form with a `__template` (a PDF), `__cfgfile` values
(where to print text) and `__cfgGraphicFile` values (where to plot), all file names
in the eForm image library. `EFormPDFServlet` reads them from that directory only.

- The one-page Rourke `2_19` chart plots stored height and weight from the second through
  the nineteenth birthday on its only page. The two-page chart keeps measurements through
  the second birthday on the first page and later measurements through age 19 on the second.
- A blank `__cfgGraphicFile` slot plots nothing, and a blank `__cfgfile` slot prints no
  text on its page. The Rourke form posts its unused slots empty.
- A named layout or template that is not in the library is reported by name on the
  notice page, with advice to upload it (Administration > Forms/eForms > Upload an
  Image accepts `.pdf` and `.txt`). A `__cfgfile` layout that is in the library but has no
  entries is taken as meant: its page prints without text.
- CARLOS supplies no chart of its own. The first button of the Rourke form asks for
  `GrowthChartRourke2009Boys0_24m.pdf` or `GrowthChartRourke2009Girls0_24m.pdf`, which no
  package of the form ever included. Upload the two-page charts that its layouts were
  measured against under these names: `growth-boys.pdf` and `growth-girls.pdf` in
  `authoring/rourke-2009/media/print/` of [carlos-forms-rourke](https://github.com/carlos-emr/carlos-forms-rourke).

## jQuery

Both renderers (`efmformadd_data.jsp`, `efmshowform_data.jsp`) load
`jquery-compat.js` directly after jQuery. `EForm.addHeadJavascript` inserts each
script ahead of those already added, so the JSP registers the compatibility script
*before* jQuery. `EFormJspMigrationRegressionTest` pins the emitted order.

This reaches every eForm, not only the Rourke form: before, the script did nothing
on the add page (it ran before jQuery) and was missing from the show page. It only
fills in what the loaded jQuery lacks, and leaves everything else alone:

- Each jQuery 1.x member that the page's jQuery 3.7.1 no longer has (`$.browser`,
  `.size()`, `.live()`, `.andSelf()` and the rest) is added only when the loaded
  jQuery does not have it. A form that loads its own older jQuery keeps that copy's members.
  `scripts/jquery-compat-fill-missing.test.js` reads every member the script can
  add and fails if one replaces a member jQuery already has.
- `$.ajax` is wrapped once to give its result `.success()`, `.error()` and
  `.complete()` when they are missing (the Rourke form's Sign & Save chains them).
  Completion handlers receive `(jqXHR, textStatus)` after the registered success or error
  handlers have run. A handler added after completion receives the same result immediately.
  The request itself is jQuery's own (`scripts/jquery-compat-jqxhr-callbacks.test.js`).

A form could notice the change only by testing for one of these members to pick a
code path. No form in the eformbox library does: its only `$.browser` reads are
inside copies of jQuery 1.7.1 that define it themselves. Some forms do call
`.size()` on a jQuery object, which now works instead of throwing.
