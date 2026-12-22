<!-- Copyright (c) 2026 CARLOS Contributors. All Rights Reserved. SPDX-License-Identifier: AGPL-3.0-only -->

# Corrections for clinical review

The owner decided on 22 December 2026 that clear mistakes in the original forms are corrected in the
migrated forms, including clear clinical mistakes, and that each correction is listed here for review.
This page is the review list. The evidence for the earlier corrections is in the
[differences register](stable-2026-differences.md).

**What counts as clear.** All three must hold:

1. The mistake can be shown, either because the form contradicts itself (its paper form, its own other
   page, its stored data) or because an authoritative published source contradicts it.
2. Only one correction is reasonable.
3. The correction does not change, hide or reinterpret an answer that is already saved.

Anything else keeps the original behaviour and is listed under [Open questions](#open-questions).

**Review status.** *Not reviewed* means that nobody with clinical authority has confirmed the correction.
Passing tests does not change that. A reviewer records the name of their role, the date and the decision:
accept, change or undo.

## Corrections

| ID | Forms | What was wrong | What happens now | Saved records | State of the work | Review |
| --- | --- | --- | --- | --- | --- | --- |
| COR-01 | Lab requisition (`lab-req`), 2007 | When the signed-in clinician had no billing number, the order showed **their name with the billing number of the patient's own doctor**. In 2007 the two site settings `lab_req_provider` and `lab_req_billing_no` could also replace the name without the number, or the number without the name. | Name, number and specialty always belong to one person: the signed-in clinician if they have a billing number, otherwise the patient's doctor. The 2010 requisition already worked this way. The site settings apply only when both are filled in. The screen says when the order is in the name of the patient's doctor. | Not changed. Orders already saved or printed may carry the mixed pair. | The rule is built and passes its unit tests. The two forms do not use it yet. | Not reviewed |
| COR-02 | Lab requisition (`lab-req`), 2007, 2010 | Opening a saved order replaced its clinician and billing number with those of **whoever was looking at it**. Printing or saving it again then used the wrong clinician. | A saved order keeps the clinician and number it was saved with. Only a new order looks them up. | Not changed. | Being built. The earlier native version of these forms already looked the clinician up only for a new order. | Not reviewed |
| COR-03 | Heart failure (`chf`), beta blocker list, all three visits | The list offered **“Carvedilol 6.125mg bid”**, a dose that does not exist. The same entry carries the correct dose, 6.25 mg, as its hidden value, but the wrong text was the part that was saved. | The entry reads “Carvedilol 6.25mg bid” and saves that text. Like before, it does not count as the target dose. | Not changed. A visit that already says 6.125mg keeps and shows that text. | Being built. Until it is ready the choice stays blocked. | Not reviewed |

### Evidence

**COR-01.** OSCAR 19 Stable 2026 build 5040, `FrmLabReqRecord.java` lines 153–177 and
`FrmLabReq07Record.java` lines 187–227: the name is set from the signed-in provider, and the number is then
replaced from the patient's provider when the first one is empty. OSCAR Pro has the same code.
`FrmLabReq10Record.java` lines 153–185 takes both from one person. The three mental health forms calculate
the same pair but neither store nor show it, so they are not affected.

**COR-02.** Build 5040, `formlabreq.jsp` line 73, `formlabreq07.jsp` line 89 and `formlabreq10.jsp` line 104
call `getFormCustRecord` with the signed-in user for every form, new or saved. OSCAR Pro does the same, and so
did original CARLOS at `d09ece3da` (`formlabreq.jsp` line 81, `formlabreq07.jsp` line 95, `formlabreq10.jsp`
line 108).

**COR-03.** `formchf.jsp` in all three references holds `<option value="Carvedilol 6.25mg bid">Carvedilol
6.125mg bid` (build 5040 lines 1291, 1320 and 1349), and `setTarget` copies the text, not the value, into the
answer. Health Canada product monographs list tablets of 3.125, 6.25, 12.5 and 25 mg only, start at 3.125 mg
twice daily for two weeks and continue with 6.25 mg twice daily:
[CARVEDILOL, Sivem, revised 8 January 2026](https://pdf.hres.ca/dpd_pm/00083086.PDF). The text “6.125”
does not appear in the three monographs that were searched (Sivem, Auro, Riva).

### Points for the reviewer

* **COR-01:** the alternative is to keep the signed-in clinician's name and leave the number empty. The
  patient's doctor was chosen because the 2010 requisition already does this and because the number printed
  before this correction was already that doctor's.
* **COR-01:** a clinic may want to look for orders that were already sent with a mixed pair. These
  [read-only queries](review/ordering-practitioner-mismatch.sql) list them, with the most likely ones first. They
  were tested on made-up orders only. They also list correct orders when a clinician has since been renamed, has a
  new or removed billing number, or has two accounts, when the site set a fixed name and number on purpose, and
  when the number was cut to the width of the column.
* **COR-02:** these orders cannot be found that way. The name and the number were replaced together, so they match.
* **COR-03:** a saved visit with “6.125mg” cannot show whether the patient took 6.25 mg. The implementation plan
  asked for an independent review of this choice before it is used. The owner's decision of 22 December 2026
  allows the correction, and that review is still needed.

## Open questions

These keep the original behaviour until someone with clinical authority decides.

| ID | Forms | Question |
| --- | --- | --- |
| Q-01 | Lab requisition 2010 | When neither the signed-in clinician nor the patient's doctor has a billing number, the order has no clinician name at all. The older editions print the signed-in clinician's name without a number. Which is right? |
| Q-02 | Heart failure (`chf`) | The estimated kidney function (eGFR) uses the MDRD formula with the factor 186. The factor 175 belongs to creatinine methods calibrated to the current reference (IDMS), and newer formulas exist. Results are also limited to 90 and to ages 18 to 85. Which formula should new visits use? |
| Q-03 | All three lab requisitions | The order can fall back to the patient's doctor even if that doctor is no longer active at the clinic. Should it then leave the number empty, or show a warning? |
