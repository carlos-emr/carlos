# Paper: one document for print, fax and copies
Working paper of the paused CARLOS Rx work, 23 December 2026, checked against `release/2026.08` at `32c5f4f151`. Where it differs from [decisions.md](../decisions.md), that page wins.

Area `paper`. Code read: release/2026.08 at 32c5f4f1. No product code was changed. Every patient here is FAKE.
Nothing here is legal advice; the rules come from [research/rules-ca.md](../research/rules-ca.md).

Short names: J = `src/main/java/io/github/carlos_emr/carlos`. PDF = `J/form/pdfservlet/FrmCustomedPDFServlet.java`.
RxData = `J/prescript/data/RxPrescriptionData.java`. PV2, VS2 = `Preview2.jsp`, `ViewScript2.jsp` in `WEB-INF/jsp/rx`.
FaxMgr = `J/managers/FaxManagerImpl.java`. RENDER = `J/documentManager/htmlpdf`.
The work files of this paper (test PDFs, pictures, scripts) are kept with the private evidence.

## 0. In short

1. One template. The server fills it from the saved record, makes a PDF and checks it. What you see is what prints. A fax is
   the same document on Letter with the pharmacy on top. A copy is the same document with a COPY box.
2. The project's own PDF service can do this. I proved it on five paper sizes. Letter works with the service as it is.
   The other sizes need one small change in it.
3. Every page has the patient and prescriber on top, and the signature and "Page 1 of 2" below. No drug is split. The
   signature has its own space, so it cannot cover a drug.
4. The Written Date prints. The Start Date prints only when it differs.
5. A fax is called "queued" until the fax service says more.
6. A copy names the real person who printed it.
7. The new module uses nothing of the legacy servlet, its session objects or its print pages.

## 1. The document

### 1.1 Can the project's PDF service do it?

I wrote a FAKE prescription as HTML and rendered it with the classes and jars of the built WAR (flying-saucer 10.7.0,
openpdf 3.0.5, pdfbox 3.0.8). Run A is the service unchanged. Run B is the same engine, fonts and picture rules with its
own page size and no zoom. I looked at the pages as pictures.

| Question | Result | Proof |
| --- | --- | --- |
| Header and footer on every page | Yes, as the head and foot rows of one table. The engine repeats them, and they grow with their text | All 29 final PDFs: 24 of run B, 5 of run A |
| "Page 1 of 2" | Yes | same |
| A drug is never split | Yes: it moves whole to the next page. A drug longer than one page continues there with its name repeated | The sheets with 12 drugs and with one very long drug |
| Letter | Yes, run A and run B | Picture of the pages |
| A4, half letter, A5, A6 | Run B: yes. Run A: no, the text lands in the corner of a Letter page | Picture of the pages |
| Signature picture | Yes, in its own cell, no text under it | same |
| Bundled fonts | Yes, embedded. Letters such as "Ł" and "王", and "½", "≥" and "µg" print | same |
| QR code, band number, clinic footer, confidentiality line | Yes, on the last page. A code of 1,200 characters read back at fax and at print quality. A code of 2,900 read back at fax quality only | Picture of the page |
| Script | None goes in, none comes out | `RENDER/support/XhtmlCleanup.java` |
| Pages for 6 drugs, 12 drugs | Letter, A4, half letter: 1 and 2. A5, A6: 2 and 3 | Counted by a script |
| Speed | First PDF about 1 s, later ones 0.1 to 0.5 s, plus 0.05 to 0.4 s for the check | Log of the runs |

Two ways failed. Nobody should try them again.

- **Header in the page margin.** Its height is fixed. With a long clinic name it printed over the first drug on Letter,
  half letter and A6, and the service reported nothing.
- **"Do not wrap" on a line.** It cut off the pharmacy's fax number without a warning.

### 1.2 The small change in the shared service

`HtmlPdfRenderRequest` gets an optional page set-up: width, height, margin. When it is given:

- the layout uses that page and no zoom. Today everything is placed on Letter (`PrintStylesheet.java:70`);
- only the normal mode is allowed. Today a problem falls back to "safe mode" and then to text only
  (`HtmlPdfRenderService.java:208-265`);
- a busy service answers "busy, try again". Today it waits 10 seconds and then leaves pictures out (`:104-110`), and the
  signature is a picture;
- the size check expects the requested size, within 0.05 points. Today it accepts Letter only, within 0.01
  (`RenderedPdfValidator.java:87-119`), and A5 and A6 miss that.

Without a page set-up nothing changes. This is its own pull request and comes first.

| Decided against | Why |
| --- | --- |
| Placing lines by hand with OpenPDF | That is today's way. It gives only the last drug room for the signature (PDF:1932-1944), and the picture is drawn at a fixed spot (PDF:1049-1072) |
| JasperReports | A box of fixed height prints nothing when its text does not fit (`docs/pdf-font-policy.md`) |
| A second PDF engine for prescriptions | Project rule: HTML becomes PDF only through `HtmlPdfRenderService` |
| Letting the browser print an HTML page | Paper and fax would differ again |

### 1.3 How it is built

`PrescriptionPaperLoader` reads the saved record. It fills an unchangeable `PrescriptionPaperDto`.
`PrescriptionPaperComposer` puts the values into one template file, as text only, never as markup. Patient letters work
the same way (`J/report/letter/PatientLetterHtmlComposer.java`). `PrescriptionPaperPdfService` makes the PDF, as
`PatientLetterPdfService.java:110-150` does. `PrescriptionPaperValidator` checks it.

The browser sends only numbers and choices: which prescription, which size, which clinic site, whether to show the
pharmacy. No printed word comes from the page.

**Words.** The stored text of a drug (`drugs.special`) is name, directions and a line "Qty: Repeats:"
(`RxWriteScript2Action.java:2107-2130`). The paper shows them as name, directions, "Quantity" and "Refills". It does so only
when the stored columns say the same as the stored line. If not, the stored text prints unchanged. A free-text note prints as
typed. Nothing is re-worded. Drugs print in the order of the screen; today that order can turn round.
Labels come from the message files, in English and French.

**Paper size.** Today a list offers A4, A6 and Letter, half letter hides behind the Rx logo, and "Print" ignores the list.
The new page has one list for all: Letter first, then half letter, A4 and A6. It starts with the prescriber's saved
size (`rx_page_size`). A5 is not offered today. It works too, if a clinic asks for it.

### 1.4 The check before anyone sees the page

The validator reads the finished PDF back. It refuses the page when an expected value is missing, lies outside the paper,
lies on other text, or lies under the signature. The user sees why and that nothing was printed or sent.

My prototype (98 lines) accepts all 29 good PDFs and refuses the bad ones above. On legacy PDFs it finds today's fault: on
every signed one the picture covers the end of "Repeats:0". It also refuses a character that no bundled font can draw.

## 2. The path

| Step | What the new module does | Reused, free of legacy Rx | Legacy code it must not use |
| --- | --- | --- | --- |
| Save | Not here. The save service returns the number ([data.md](data.md), 5.1). No step below saves again | | |
| Show | GET gives the PDF, checked | `HtmlPdfRenderService` | PV2, `RxViewScript2Action`, PDF |
| Sign | One POST stores the drawing or stamp and links it, in one transaction. Only the prescriber of record, only while unsigned. Legacy's two signing paths call the same service | `DigitalSignatureManager`, `DigitalSignatureUtils`, `signature_pad.min.js` (MIT) | `RxRePrescribe2Action` (link). `PrescriptionSignatureStampService` imports `RxSessionBean` and `RxPrescriptionData` (:29-30) |
| Print | POST records the print and answers "original" or "copy". Then the browser prints | `PrescriptionDao`, with an update that fails if the row changed | `PrescriptionManagerImpl.print`: no lock |
| Fax | POST: repeat guard, rights, signature, pharmacy, PDF on Letter, file, job and link row in one transaction | `FaxManager.persistAndLogFaxJob` (FaxMgr:908-917), `FaxDestination`, `FaxConfigDao`, `PharmacyInfoDao`, `FormSubmissionGuard` | PDF, `RxPharmacyData` |
| State | The page asks for the job's true state | `FaxClientLog` to `FaxJob.status`, by prescription number and type RX | none exists today |
| Send again | New job and new link row. Not while the result is unknown | same as Fax | `FaxManager.resendFax` until repaired (section 9) |
| Copy | Same document, marked COPY | same as Print | `RxRePrescribe2Action`, `RxReprintWorkspace` |
| Chart note | The text is added after the print window opens or the fax is queued, see "The note" below | Core of `RxWriteToEncounter2Action.java:95-345`, moved to the chart's package. Legacy calls it too | Text collected from the page (VS2:784-832) |

**Rights** stay as today: `_rx` write on the patient, plus patient read and `_fax` write for a fax (PDF:1577-1604). Seeing
the PDF needs the same right as printing it, because the browser's PDF viewer has its own print button. Sending again needs
the same rights as the first fax. Today it needs the fax administrator's right (`ManageFaxes2Action.java:230`), which the
shipped doctor role lacks.

`FaxManager` and the note services still reach legacy through one method, `CaseManagementNote.getRxFromAnnotation`. Cut it
first ([data.md](data.md), section 3).

**What the page may say about a fax**

| Stored state | Words on the page | Send again? |
| --- | --- | --- |
| Waiting | "Queued for FAKE Pharmacy, 555-0134, 15:43. Not sent yet." | No |
| Unknown | The stored reason, for example "Awaiting fax service confirmation", then "Phone the pharmacy before you send it again." The sender also uses this state while it is sending (`FaxJobDaoImpl.java:214-234`), so the page keeps asking | Only after a person says it did not arrive |
| Sent | "Accepted by the fax service. Delivery not confirmed yet." | No |
| Complete | "Delivered." No time, because none is stored | Asks first |
| Error | "Failed: reason." | Yes |
| Resent, Cancelled, Resolved | "Sent again as fax 812", "Cancelled", "Marked as dealt with" | Cancelled: yes |

- Before a second fax to the same number the page says when the first went and in what state it is.
- When the answer to a fax request is lost, the page asks for the state. It never sends again by itself.
- This report proposes Letter for every fax. Today a fax takes the print size, so an A6 fax is possible (PDF:1872-1877). The feature table, draft output-16 and the mockup keep the chosen size for a fax too. This is still open.
- The name of the fax file keeps the prefix `prescription_`, because the outbox uses it
  (`faxStatusResults.jspf:98-104`).

**The note.** It names the prescriber of record, not the person logged in, and says "queued", not "faxed". Where it goes:

1. The chart that opened this page has a note open: into that open note, as today.
2. The patient has no open note and no draft of this user: the server adds it to the user's own last unsigned note, or makes
   a new one.
3. Otherwise the server makes a separate note that holds only this text. It never changes a note that is open elsewhere or
   has a draft. Today it does, and then the chart can no longer save ([output-13](../defects/output-13.md)). The table
   `casemgmt_note_lock` shows which notes are open (`docs/chart-note-locks.md:166`).

The page says which of the three happened. Without the right to write notes it says "Not added" and shows the text to copy.
The clinic setting `rx_paste_asterisk` keeps working. The note must **not** be linked to the drug: both exports would then
send the whole note as the drug's comment (`DemographicExportHelper.java:313-316`,
`DemographicExportAction42Action.java:1926`).

## 3. What must be on the paper

"No data" means CARLOS stores nothing today that could fill the line.

| Item | Where it comes from | Today | New paper |
| --- | --- | --- | --- |
| Date written | `drugs.written_date` | Never prints | Section 4 |
| Patient name, address, phone | `demographic` | Yes | Every page |
| Birth date | `demographic` | Only with a preference that is off as shipped | Always (good practice) |
| Health card number | `demographic.hin`, `ver`, `hc_type` | Number only | Number, with the province |
| Drug, strength, form | Name line; `drugs.drug_form` | Name line only | Adds the form when the name lacks it |
| Quantity | `quantity`, `unitName` | Number only | Number and words |
| Refills | `repeat`, `refill_duration`, `refill_quantity`, `dispense_interval` | The interval never prints. BC asks for it | All that is filled in, or "No refills" |
| No substitution | `nosubs` | "SUBSTITUTION NOT ALLOWED" (RxData:2108) | "NO SUBSTITUTION", which Ontario's rule names |
| Reason for use | `drugReason` | Never prints | "For: ..." when the prescriber ticks it |
| Prescriber's name | `provider`, or the typed signing name | "Dr." for everyone (`RxProviderData.java:89-91`) | As recorded |
| Prescriber's title | `provider.title` exists, but I found **no screen that fills it**. `provider_type` is cut at 15 characters | Missing | From the kind of college number (`practitionerNoType`), else asked once |
| College number | `practitionerNo` | "College ID" | Same, with the college's name |
| Clinic address, phone, fax | `clinic`, `site`, the prescriber's own settings | Province missing (PDF:1309-1311) | Complete. The chosen site is **not stored** with a prescription |
| Signature | `prescription.digital_signature_id` | Covers the last drug | Own space, plus "Signed" with name, title, date and time |
| Pharmacy | `pharmacyInfo` | On fax and print. E-mail and note on paper only | Fax: name, address, phone, fax, and the time it was queued. Print: a tick, because Alberta wants no pharmacy name on paper given to the patient |
| Note to the pharmacist | `prescription.rx_comments` | Yes | Yes |
| QR code | `PrescriptionQrCodeUIBean` | By the preference of whoever is logged in. With the shipped setting **only for a single drug** (section 9) | By the prescriber's preference, in parts of at most 1,200 characters. Its builder must first lose its import of the legacy `RxUtil` |
| Band number, clinic footer, clinic fax line, confidentiality line | Settings `showRxBandNumber`, `RX_FOOTER`, `FORMS_PROMOTEXT`, `RXFAX`, `DEFAULT_FAX_COVERPAGE_COMMENT` | The confidentiality line also stands on a PDF that is only printed | All obeyed. The confidentiality line on faxes only |
| "End of prescription: 6 medications" | counted | Missing | On the last page |
| Monitored or controlled drug | **No data.** The drug database reads Health Canada's schedule but has no question that returns it (`drugref2026`, `CdSchedule.java:56-66`) | Nothing | Step 2: ask it, then warn. Never print a BC Schedule 1A drug on plain paper |
| Kind of patient ID, or why none (Ontario, monitored drugs) | **No data** | Nothing | Step 2: one new field |
| "First patch" mark (Ontario, fentanyl) | **No data** | Nothing | Typed as a note to the pharmacist. This paper must also name the pharmacy |
| Authority of a physician assistant | **No data.** Only `provider.supervisor` | Nothing | Typed |
| Fax certification text (Manitoba, Yukon) | **No data** | Nothing | Step 2: one clinic text |

No rule asks for the patient's sex. It stays off, as today, although my sample shows it.

An unsigned page keeps room for ink and says "Not signed in CARLOS. Sign in ink." An unsigned prescription cannot be faxed.

## 4. Which date prints

**Today** the paper shows the Start Date of the drug that was added last (PV2:192; seen live). The fax
takes the latest Start Date (PDF:1292-1301). So one prescription can carry two dates, and one drug that starts on 5 January
can date the whole page 5 January. The Written Date never prints.

**Recommendation:** print the Written Date.

| Case | Top of the page | At the drug |
| --- | --- | --- |
| All drugs share one Written Date | "Date written 2026-12-22" | nothing |
| A drug starts on another day | same | "Start 2027-01-05" |
| Drugs have different Written Dates | The day the prescription was saved (`prescription.date_prescribed`) | "Written 2026-12-20" where it differs |
| Only month or year known (`partial_date`) | "2026-12" | |
| No Written Date (old rows hold 0001-01-01) | The day it was saved | |

**Copy of an old prescription.** It shows the same Written Date. If the first print showed another Start Date, the copy
shows that date too, at the drug. In the demo data the two dates were equal on 99 of 100 drugs. Ask one clinic to
run the same count.

**The same prescription printed by the legacy page** would show another date until legacy follows. So legacy's date rules
(PV2:183-205, PDF:1292-1301) call the new `PrescriptionDateResolver`. That arrow, legacy to new, is allowed. Both should
change in the same release.

**"First printed".** Legacy fills `prescription.date_printed` when it saves (RxData:750-752), so it does not prove a print.
The new module leaves it empty until the first real print. Prescriptions made through the REST interface are already like
that (`PrescriptionManagerImpl.java:187-207`). A copy therefore says "Original written 2026-12-22", which is always true.

### Copies

- The box on every page: "COPY: printed 2026-12-23 09:10 by FAKE-Nurse Kim, RN. Original written 2026-12-22."
- **Original words.** `prescription.textView` keeps the words as they were at Save (RxData:732-753). The copy compares them
  with the drug rows. They matched on all 86 rows of the demo data. If they differ, the copy is refused and the page says
  so. No new table is needed.
- **A paper jam.** A tick "The first page did not print" prints without the mark, and the audit log keeps that.
- **Drugs changed since.** The old row of a Long Term switch is left out; today it prints twice.
  Stopped drugs are not printed as drugs. One line names them: "No longer prescribed: X, stopped 2026-12-20." If no drug is
  left, no copy prints.

## 5. Browser, window and audit log

I tested this with a real browser window and the policy below. The PDF shows, prints with its own paper size, and breaks no
policy rule.

- The page: `default-src 'none'; script-src 'self'; script-src-attr 'none'; style-src 'self'; frame-src 'self'`, and a
  few others. Scripts are external and pinned by hash.
- The PDF address: GET with the prescription and patient number, "no-store", policy
  `default-src 'none'; frame-ancestors 'self'; sandbox`. The model is
  `J/lab/ca/all/pageUtil/AbstractEmbeddedLabDocumentAction.java:102`.
- Print button: record first, load the original or the copy, then `frame.contentWindow.print()`. "Open the PDF in a new
  tab" is the fallback.
- The browser never tells whether paper came out. So the page says "Print window opened at 15:43", not "Printed".
- The window stays open and closes nothing else. Today it can close its outer window (VS2:552, 565, 752, 1263). It tells
  the chart to reload its medication box.
- The PDF viewer's own print button cannot be watched. The "shown" entry below covers it.

Audit entries carry the patient number and numbers only, no drug names. If an entry cannot be stored, the step does not
happen.

| Event | Word |
| --- | --- |
| PDF shown | `read` |
| Signed | `sign` |
| Print window opened | `print` |
| Copy | `reprint` |
| Fax queued | `queue` |

## 6. What stays, what goes

| Goes with legacy | Stays |
| --- | --- |
| VS2, PV2 and their scripts; `RxViewScript2Action`; the print and signature parts of `RxRePrescribe2Action` | Fax queue, `FaxClientLog` type RX, file prefix `prescription_` |
| The servlet and `/form/createcustomedpdf` | `HtmlPdfRenderService`, signature capture and storage |
| `RxWriteToEncounter2Action`, once its core has moved | The moved note writer |
| `RxProviderData`, `RxPharmacyData`, `RxSatelliteClinicAddress`, the page size kept in the session | The preference values behind them |
| Firewall exceptions for the two old addresses (`REQUEST-900` rules, lines 2181 and 2205) | The QR code builder |
| `ContentRenderingServlet`: it serves only the QR picture, and only to PV2 (:652). The new PDF holds the picture itself | |

Until then legacy keeps its pages. It calls the new rules for date, prescriber name and copy. I advise against drawing the
new PDF from the old address: it would mix both pages while people compare them. At the switch to "default" the owner can
decide again.

## 7. Order and tests

1. Page set-up in the shared service.
2. Neutral moves, with legacy calling the moved code: the note writer, `PrescriptionDispensingFooter` (it knows the stored
   "Qty: Repeats:" line and its translated labels), the QR code builder without `RxUtil`.
3. Document, check and date rule, without an address.
4. Show, sign, print, copy. 5. Fax, state, note. 6. Legacy calls the rules.

New files are AGPL-3.0-or-later. Moved files keep their notice, GPL version 3 or later. `signature_pad.min.js` is MIT.

| What could go wrong | What catches it |
| --- | --- |
| A line is lost, cut or covered | The check on every page, always on. Tests with 1 to 20 drugs, five sizes, long names |
| The two pages print different facts | The parity harness ([tests.md](tests.md)) with a list of allowed differences |
| The check refuses a correct page, and nobody can print | Run it over every demo prescription and the whole test set. Log each refusal without patient data. The old page stays one click away until it is removed |
| A note is written behind an open chart, which then cannot save | Test with the chart open on a saved note, on a new note and with a draft, in both charts |
| Two faxes from one press | Repeat guard; test with a double click and a lost answer against a stand-in service |
| Both PDF slots are busy, for example with letters | "Busy, try again"; load test with both slots taken |
| The new code reaches into legacy | Architecture test on imports, addresses and scripts |
| Other PDFs change | The service's present tests must pass untouched |

## 8. For the owner

1. **Written Date on paper, in both pages, in the same release?** I recommend yes.
2. **Stored signature picture.** Offer it only with name, date and time beside it? Ontario and Yukon refuse a pasted
   picture, Alberta wants initials with it ([rules-ca.md](../research/rules-ca.md), section 1). I recommend yes, but off by default in Ontario.
3. **Stopped drugs on a copy:** name them in one line, or leave them out? I recommend one line.
4. **Keep every printed PDF?** I recommend no for now. It is a second store of patient data. Faxed files are kept already.
5. **Drug schedule and ID kind** (step 2). They need work in the drug database service and one new field.

## 9. New faults found

- A fax sent again from the outbox loses its link to the prescription. `resendFax` saves a new job without a link row
  (FaxMgr:1187, 718-738).
- **The QR code only works for a single drug.** As shipped (`QR_CODE_ERROR_CORRECTION_LEVEL=H`) one code holds 1,273
  characters. The code cuts its text at 2,953 (`J/utility/QrCodeUtils.java:60`), which fits level L only. I ran the classes
  from the WAR with FAKE drugs: one drug gives 856 characters and a code, two give 1,379 and "Data too big". Only the log
  says so. The preview shows a broken picture, the PDF nothing. The tests use level M (`PrescriptionQrCodeUIBeanUnitTest`).
- Legacy prints "Originally Printed: null" for a prescription made through REST (PV2:636, from the code).
- A page rule marked `!important` in a document beats the service's own rule. `PrintStylesheet.java:32-33` says it loses.
- `docs/html-pdf-rendering.md:18` names OpenPDF 3.0.3. The WAR holds 3.0.5.
- `FaxManager.renderPrescription` is an empty stub that returns nothing (FaxMgr:263-270).

**Not checked:** Firefox and Safari; a real printer; a real fax; the firewall with the new addresses; names written right to
left; both PDF slots busy; old imported dates in a real clinic; QR codes with a real scanner.

The template, the check, the browser test and the QR test are kept with the private evidence.
