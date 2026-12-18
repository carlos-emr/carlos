# Spike: OSCAR 19 eForms and quirks mode

**Question.** OSCAR 19 eForms were written for quirks mode. Is that technical debt CARLOS should
track and plan for?

**Answer.** Yes, but it is not the debt the question assumes. CARLOS does not carry quirks mode
forward. It dropped it without a decision: since a 2025 change it inherited from OpenO, every
eForm without a doctype is laid out in standards mode on screen and in every PDF made from it,
including faxes. That is 581 of the 957 distinct forms in the `carlos-emr/eformbox` corpus (61%),
including the Rourke Baby Record that CARLOS ships. Rendered both ways in Chromium for print, as the
PDF renderer does, only 23 of the 542 affected forms that lay fields over a scanned page (4%) print
every field where its author put it. In 509 (94%), fields are off by 2 to 10 px: checkboxes cover
their labels and fields run past their printed boxes. Across those forms, 47% of printed fields
have moved. Nothing pins the behaviour, nothing documents it, and every save writes it into the
stored record.

Recommendation: track it as one decision and one bounded fix, not as open-ended modernization.
Decide and pin the document mode, then add a small compatibility layer for forms written without a
doctype. In this spike that layer put every printed field back in place in 531 of those 542 forms
(98%). The work is tracked in issue #7367.

Measured 18 December 2026 against `develop` at `d09ece3d`, with Chromium 158 (Playwright 1.63) and
jsoup 1.23.2. The script that produced the numbers is `scripts/eform-quirks-mode-survey.js`.

## What CARLOS does today

A browser chooses a layout mode from the doctype at the top of the page. A page with no doctype, or
with an old one such as `<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 4.01 Transitional//EN">` without a
system identifier, is laid out in *quirks mode*. `<!DOCTYPE html>` gives *standards mode*.

| Step | Code | Effect |
|---|---|---|
| Parse | `ConvertToEdoc.parseDocument` | Prepends `<!DOCTYPE html>\n` unless the trimmed text starts with `<!doctype` |
| On screen | `efmshowform_data.jsp`, `efmformadd_data.jsp` | `addHeadJavascript`, `addCSS` and `addHiddenInputElement` edit the document `EFormBase.getDocument()` parses, and `getFormHtml()` serializes it, doctype included |
| PDF (print, fax, attachments, CDS export) | `EFormBrowserPdfService` → `EFormRenderPdfHtmlComposer`, headless Chromium | Same parsed HTML, so the PDF matches the screen. `replaceImagePathMarkerInAttributes` repeats the prepend rule |
| Save | `AddEForm2Action` → `EForm.setValues` → `writeValues`; `EFormUtil.toEFormData` | Values are written into the parsed document, and the stored `eform_data.form_data` is its serialization, starting `<!doctype html>` |
| New forms | `eformGenerator.jsp`, `visualEformEditor.jsp` | Emit `<!DOCTYPE html>` |

Some forms are still shown in quirks mode: only those whose stored text *starts* with a doctype
that browsers treat as quirks. The shipped "Ontario Lab" form (`release/ontarioLab.sql`, 2019 Ontario
Lab Req v13) begins `<!DOCTYPE>` and is laid out in quirks mode today, toolbar included. A
doctype that follows a leading comment does not count: CARLOS prepends its own, and jsoup keeps the
first one. A byte order mark has the same effect, because Java's `trim()` does not remove it.

Three things are missing:

- No test pins the rule. A refactor of `ConvertToEdoc` would change the layout of most clinics'
  forms without failing a build; upstream, that has happened twice (see the timeline).
- `docs/eform-oscar19-compatibility.md` does not mention the document mode, although its premise is
  that "CARLOS does not edit" a clinic's forms.
- The Javadoc of `EForm.enableRenderNormalization` says the interactive display reads the form
  "without the jsoup round-trip". It does not: the `add*()` calls parse and re-serialize it.

## How it got here

The repository history reaches through the OpenO years (`gh api repos/carlos-emr/carlos/commits`
with the old paths; the working clone is shallow).

| Date | Commit | Change |
|---|---|---|
| until March 2024 | | `EForm` injected scripts and styles by string replacement (`formHtml.replace("<html>", "<html><head></head>")`). A form without a doctype was served without one: quirks mode, as in OSCAR 19 |
| 2024-03-04 | `c6d79e255` | OpenO moves the display injections onto the jsoup document (`EFormBase.getDocument` → `ConvertToEdoc`) while rewriting eForm PDF rendering |
| 2024-03-06 | `235a199fb` | `ConvertToEdoc` starts prepending `<!DOCTYPE html>` ("DOCTYPE declarations are mandatory. HTML5 if none is declared"). The condition was always true, so even forms with a doctype got a second one |
| 2024-03-21 | `e3f2a7432` | Commented out: "skip html5 enforcement for now - there are way too many non-compliant eForms" |
| 2025-08-05 | `ba5952111` | Re-enabled inside a PDF-rendering fallback fix, which also reached the display path through the shared parser |
| 2025-08-08 | `85b362468` | The condition corrected to today's trimmed, case-insensitive check |
| 2026-02-02 | `d39ed9088` | CARLOS forks with the rule active |

So the switch to standards mode was tried once and withdrawn because it broke forms. It returned 17
months later as a side effect of a PDF fix, and CARLOS inherited it.

## What the change does to forms

### Corpus and method

`carlos-emr/eformbox` holds 1,914 eForm HTML files: 957 distinct forms, because most packages
appear twice. 581 of them (61%) have no doctype. None of the others would be laid out in quirks mode
as written (375 use `<!DOCTYPE html>`; one uses HTML 4.01 Transitional with a system identifier,
which is "limited quirks" and unaffected).

The share is falling, but new forms are still written without a doctype. By the latest year in each
form's path: 68% of forms dated 2008–2015, 87% of 2016–2019, 51% of 2020–2022 and 41% of 2023–2026.

`scripts/eform-quirks-mode-survey.js` renders each of the 581 forms in Chromium three ways, with
their own images, styles and scripts, and compares where every visible control lands:

- **A, as authored.** The stored HTML served as written, as OSCAR 19 did: quirks mode.
- **B, CARLOS today.** A with the `ConvertToEdoc` rule applied: standards mode.
- **C, candidate fix.** B plus a compatibility layer (described below). Measured only, not shipped.

A control is *moved* when any edge or its size differs by more than 2 px from A. For *overlay*
forms, where most fields are absolutely positioned over a page image (a scanned requisition), a
control is measured relative to the page image it sits on, so a page that moves down as a whole
does not count. Each form is measured twice: for the screen, and with print media emulated, as the
PDF renderer does before it prints. Under print media a form's "do not print" parts are hidden, so
a form can count as an overlay form in one and not the other. A is rendered twice; 3 forms whose
scripts lay them out differently each time on screen (none in print) are left out, and so is 1
form whose scripts build a different page in standards mode. Before any form is measured, two
built-in controls must behave as known, or the script refuses to report: a unitless `left:300`
field must move between A and B and return under C, and a standards-mode form must not move.

The 376 forms that already declare a doctype are served unchanged, so for them A and B are the same
page. Rendering them anyway with `--js off --all` moved none of their 26,989 controls under B or C
and changed no page height, which shows that the harness itself adds no movement.

### Results

Overlay forms (most fields absolutely positioned over a page image):

| | PDF layout (print media): CARLOS today | PDF layout: with the layer | Screen: CARLOS today | Screen: with the layer |
|---|---|---|---|---|
| Forms | 542 | 542 | 528 | 528 |
| Every field within 2 px of OSCAR 19 | 23 (4%) | **531 (98%)** | 37 (7%) | 286 (54%) |
| Some off by 2–10 px, none further | 509 (94%) | 7 (1%) | 403 (76%) | 226 (43%) |
| Some more than 10 px out | 10 (2%) | 4 (1%) | 88 (17%) | 16 (3%) |
| Fields moved more than 2 px | 15,533 of 33,318 (47%) | 187 (0.6%) | 5,127 of 37,230 (14%) | 1,625 (4%) |

On screen, more forms show a large difference, but mostly in parts that do not print: 79 of the 88
forms with a field more than 10 px out on screen have none in print. With the layer, the remaining
on-screen differences in a 20-form sample were all the form's own Print/Submit/Reset bar below its
pages. That bar sits 4 px lower per page, never prints, and is hidden behind the CARLOS toolbar.

Flow layouts (tables and text rather than a page image) reflow instead. Of the 38 that print
fields, 18 have a printed field more than 10 px from its OSCAR 19 position today, and 8 with the
layer. Reflow keeps fields beside their labels, so it is a cosmetic change unless it moves a page
break.

The typical small difference is 4 to 6 px, and it is visible. On the Fraser Health cardiac
rehabilitation referral
(`eformbox/BC_British_Columbia/Clinical_Specialty_Forms/Cardiology/Fraser_Health/cardiac-rehabilitation-program-referral-fraser-health-2018`)
in standards mode, every checkbox grows enough to cover the start of its label ("MSP", "WCB", "No",
"Yes"), and the text fields and the "Reason for referral" box run past their printed borders. That
is the page that is faxed. In its PDF layout all 46 printed fields have moved, by up to 6 px;
with the layer, none has.

The Rourke Baby Record 2014 form CARLOS ships (`release/rbr2014.zip`) is a flow layout. In standards
mode 1,149 of its 1,212 visible fields are more than 10 px from where OSCAR 19 put them (at most
101 px), and the page is 65 px taller. That is reflow rather than misalignment, and the layer does
not change it. The growth over the length of the page points at the line-height quirks the layer
leaves alone, but it was not traced further.

### What moves, and why

The HTML Standard and the [Quirks Mode Standard](https://quirks.spec.whatwg.org/) list the
differences. These are the ones that matter for eForms, each checked in the same Chromium:

| Quirks-mode behaviour | Standards mode | Forms affected | The layer |
|---|---|---|---|
| `input` and `textarea` are `border-box` | `content-box`: a sized field grows by its padding and border, usually 6 px | nearly every overlay form | UA rule restored |
| Unitless lengths (`height:30`, `left:300`) are pixels | The declaration is dropped | 267 of 581 (static scan) | `px` added at render time |
| Tables do not inherit the body's font size | They do | forms that size text on `body` | UA rule restored |
| `form` has a 1em bottom margin; `img[align]` 3 px side margins | No margin | any form using them | UA rule restored |
| A line holding only images or empty inline boxes ignores the line height ("line height calculation" quirk) | A gap of about 4 px below an inline page image; lines and rows can be taller | multi-page forms: later pages move down together; flow layouts reflow | Not restored. Pages keep their own fields aligned |
| `html` and `body` fill the window; percentage heights resolve against it | They do not | 22 forms use `height:100%` | Not restored |
| Colours without `#` (`color: fcf4fc`) | Dropped | 97 forms | Not restored (cosmetic) |

Scripts are not a real risk. 17 forms read `document.body.scrollTop`, which is 0 in standards mode,
but 16 of them add `document.documentElement.scrollTop`, which works in both modes. Four forms read
`document.compatMode`, and all four branch on it correctly. Setting a number on `element.style`
(`el.style.width = 80`) worked in both modes in Chromium.

### The compatibility layer measured as C

C applies only to forms written without a doctype. It is computed when the page is rendered and is
never stored:

1. A `<style>` element first in the document holds the quirks-only browser rules above inside
   `@layer carlos-quirks { … }`, with `:where()` selectors. Any rule the form's own author wrote
   outranks the layer, as it would outrank the browser's rules.
2. `px` is added to non-zero unitless lengths in `style` attributes, `<style>` elements and the
   form's own style sheets. `line-height` is excluded: a unitless line-height is valid in both
   modes and means a multiplier.

The page stays in standards mode, so the CARLOS toolbar, the scoped Bootstrap chrome (#3944) and the
PDF renderer's page measurement are unchanged.

## Why it counts as debt

- **It changes clinic data's output without a decision.** The OSCAR 19 compatibility policy is to
  answer a form's OSCAR 19 requests on the server and never edit the form. Changing the layout mode
  of 61% of forms is a bigger change to what a clinician sees and faxes than any of the aliases that
  policy covers.
- **The printed result goes to other clinicians.** On overlay requisitions and referrals, a checkbox
  that covers its label or a value outside its printed box makes a faxed form harder to read.
  A field more than 10 px out can sit on a neighbouring line or box. These are the forms the PDF,
  fax and email workflows send.
- **The interest compounds.** Every save stores `<!doctype html>` at the top of the instance. A
  later decision to render a form as it was written can no longer read that from the instance; it
  will have to read it from the form's template (the `eform` row), and instances saved by OSCAR 19
  and by CARLOS will differ.
- **It is unpinned.** The rule lives in a shared parser that the PDF code also uses, and a change
  made for PDF reasons has already switched it on once.

The risk is not browsers dropping quirks mode. It is part of the HTML Standard, and keeping it would
be technically sound; the trade-offs below are elsewhere.

## Options

| Option | Fidelity to OSCAR 19 | Cost | Risks |
|---|---|---|---|
| **1. Accept standards mode.** Pin and document it | Unchanged: 23 of 542 overlay forms print aligned | Small: a test and a section of documentation | Every clinic that migrates sees its requisitions shift. Reversing later gets harder as saved instances accumulate |
| **2. Standards mode with a compatibility layer** for forms written without a doctype (measured as C) | 531 of 542 overlay forms print aligned. Flow layouts partly restored | Medium: the layer, the decision from the template, tests, a corpus run | The rewrite of unitless lengths changes HTML at render time, as the image-path rewrite already does. Line-height differences remain, so flow forms such as the Rourke still reflow |
| **3. Render forms written without a doctype as written** (quirks mode) | Complete, by construction | Large | The CARLOS chrome would run in quirks mode, and Bootstrap documents the HTML5 doctype as a requirement. The PDF renderer's page measurement and every eForm browser check would need qualifying again. Templates and CARLOS-saved instances would disagree unless the mode is taken from the template |
| **4. Fix forms one by one** | Per form | Unbounded: 581 forms in the public corpus alone, plus each clinic's own | Contradicts the policy that CARLOS does not edit installed forms |

**Recommendation: option 2, after the decision and the pin.** It recovers nearly all of the printed
fidelity of overlay forms, keeps
the chrome and the PDF pipeline in the mode they are built and tested for, and is bounded: one
stylesheet and one rewrite, measured with a script that already exists. Option 3 is the
fallback if the residual differences turn out to matter clinically. The shipped "Ontario Lab" form
already runs the toolbar in quirks mode, so it is a ready test case for that question.

## Tracking

Issue #7367 tracks the work in three parts:

1. **Decide and pin the eForm document mode.** Add a "Document mode" section to
   `docs/eform-oscar19-compatibility.md` recording the decision. Add a unit test that pins
   `ConvertToEdoc.parseDocument`'s rule and the doctype of a saved instance. Correct the
   `enableRenderNormalization` Javadoc.
2. **Quirks compatibility layer for eForms written without a doctype.** Decide
   from the template's authored HTML, never from a saved instance. Inject the layer in both
   renderers and the PDF composer, so the screen and the PDF agree. Acceptance: a
   `--media print` survey run shows at least 531 of 542 overlay forms aligned. A run with `--all`
   shows no movement in forms that declare a doctype. The eForm toolbar and Bootstrap-isolation checks still
   pass. The Rourke, cardiac rehabilitation and Ontario Lab forms are checked in the browser and in
   their PDFs.
3. **Survey a clinic's own forms before it migrates.** Add this survey to
   `docs/eform-corpus-soak-method.md` and to the "Source assessment" step of the technician
   handoff checklist in `docs/o19-import-deb.md`, run against the clinic's exported `eform` rows.

## What this spike did not cover

- Only Chromium was measured, which is the engine CARLOS prints with. The quirks are specified, so
  Firefox and Safari should agree on the layout, but they were not tested. That a number set on
  `element.style` works in both modes was checked in Chromium only.
- The forms were rendered without a CARLOS server: no toolbar, no database values (APCache) and no
  saved values. Long values in fields can change wrapping beyond what an empty form shows.
- PDFs were not printed. The print-media numbers come from the same Chromium laying out the same
  HTML with the forms' print styles, which is what the PDF renderer prints, but page breaks and the
  renderer's page sizing were not checked.
- Forms outside the public corpus, which clinics wrote themselves, may differ. Part 3 of #7367
  covers them.
- Quirks mode also matches CSS class and id selectors case-insensitively. A form that relied on that
  would show up as a geometry change; it was not measured separately.

## Reproducing

```bash
git clone https://github.com/carlos-emr/eformbox
node scripts/eform-quirks-mode-survey.js ../eformbox --media print --out print.json   # the PDF layout, about 20 minutes
node scripts/eform-quirks-mode-survey.js ../eformbox --out screen.json                 # the screen
node scripts/eform-quirks-mode-survey.js ../eformbox --js off --all                    # harness noise check, a few minutes
node --test scripts/eform-quirks-mode-survey.test.js
```

The test ties the survey's copy of the doctype rule to `ConvertToEdoc.java` and
`EFormRenderPdfHtmlComposer.java`. If either rule changes, the test fails until the survey is
updated.
