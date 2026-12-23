# Rx: "daily" is turned into "OD", so a drop for the left eye is listed as "1 OD"

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
When a person writes "daily", Rx stores and shows the frequency as "OD". The same two letters mean "right eye". For eye drops this can be read as the wrong eye: a drop for the left eye shows Route "OS" next to Frequency "OD" on the card, and "Reprint" lists it as "1 OD". CARLOS itself warns about this double meaning when a person types "OD" for an eye drop, and its own guide tells people to write both out.

## Steps to reproduce
1. Open Rx for a FAKE patient and add LATANOPROST 50MCG.
2. Type "Instill 1 drop in the left eye daily for 30 days" as directions and leave the field. Look at Route and Frequency on the card.
3. Press "Save", close Rx and open it again for the same patient. Press "Reprint". (Without opening Rx again the new prescription is not in this list yet; that is reported separately.)

## Expected
Wherever a person reads the frequency, it says "daily" or "once daily".

## Actual
- Card: Route "OS", Frequency "OD".
- Reprint list: "LATANOPROST 50MCG 1 OD 30 Days 30 Qty Repeats: 0". Neither the left eye nor "daily" is on this line.
- The medication list below it is right: "Instill 1 drop in the left eye daily for 30 days".
- The same code appears for tablets: ramipril "daily" gives Frequency "OD".

## Cause
"daily" is changed to the code here:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L1405-L1406

The code is a fine storage value, but it is also shown to people without being translated. The line for "Reprint" uses the code and leaves out the route and the written directions:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L2171-L2182

The Frequency box of the card prints it as it is stored:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L440-L445

The same line is put into the medication fields of forms (read in the code, not run):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmSetupForm2Action.java#L310-L313

The program's own warning and guide: https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/util/RxUtil.java#L417 and
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/docs/rx/prescribing-quantities.md?plain=1#L20

## Acceptance criteria
- [ ] After "daily" the Frequency box and the "Reprint" list say "daily" or "once daily", for eye drops and for tablets.
- [ ] The "Reprint" line of an eye drop names the eye, or shows the written directions as the medication list does.
- [ ] The Frequency box still accepts "OD", "daily" and "once daily", and the stored value stays "OD" for all three.
- [ ] Unchanged: other codes such as BID and Q6H, the calculated quantity and end date, the printed directions, and what is stored for old prescriptions.
- [ ] `RxPrescriptionDataDoseDisplayUnitTest` asserts the line for a once-daily tablet and for a left-eye drop, and `scripts/rx-fax-reprint-represcribe-playwright-checks.js` checks the card and the "Reprint" list.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code in all places (`RxPrescriptionData.java` two lines lower).
- Related: #7223 (eye-drop quantities), #7327 (open work on reading directions; it still turns "daily" into "OD" and does not change the "Reprint" line), #6915 (umbrella).
- The planned separate prescribing module (CARLOS Rx) must not copy this: codes are stored, but people always read words, and an eye drop always names the eye.
