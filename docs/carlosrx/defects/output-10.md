# Rx: The chart says "Rx faxed" when the fax is only queued, and a later failure does not reach the prescriber

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 11](README.md#repair-11). Text checked by a second reader.

## What happens
"Fax & Add to encounter note" writes "[Rx faxed to ...]" into the chart as soon as the fax is in the waiting list. The fax is sent later by the server and can still fail: wrong number, busy line, no answer from the fax service. The chart then keeps saying "faxed". Inside CARLOS only an administrator can see the failure. The pharmacy may never get the prescription, and nobody in care knows.

## Steps to reproduce
Use a test clinic with a stub fax service, never a real one.
1. Let the stub answer every send with an error.
2. As a doctor, open the print window of a signed prescription for a FAKE patient and press "Fax & Add to encounter note".
3. Read the chart note. Look for the result of the fax as the same doctor.

## Expected
The chart says that the fax was queued. The prescriber can see on the prescription whether it was sent, is waiting or has failed, and is told when it has failed.

## Actual
At the moment of queuing the chart already says `[Rx faxed to ... Fax#: ...]` with the pharmacy and its number. The result is stored in the fax tables. Only "Manage Faxes" in Administration shows it, and with the shipped roles only `admin` may open that page. When the page itself cannot tell whether a fax was queued, it says "Check the fax outbox before sending again", which a doctor cannot do.

## Cause
- The job is stored as waiting and the page is told that it worked: [FrmCustomedPDFServlet.java 553](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L553), [FrmCustomedPDFServlet.java 574](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L574), [FrmCustomedPDFServlet.java 593](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L593).
- The page then writes the prepared text into the chart: [ViewScript2.jsp 541-549](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L541-L549), [ViewScript2.jsp 792](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L792).
- The later result is written to the job and its log only: [FaxSender.java 230-262](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/fax/core/FaxSender.java#L230-L262), [FaxStatusUpdater.java 228-232](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/fax/core/FaxStatusUpdater.java#L228-L232).
- The page sends the user to the outbox: [ViewScript2.jsp 1781-1786](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L1781-L1786), [oscarResources_en.properties 11592](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_en.properties#L11592). The list of outgoing faxes needs an administrator's right: [ManageFaxes2Action.java 228-234](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/fax/admin/ManageFaxes2Action.java#L228-L234), [V1.0.2__on_data.sql 35848](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L35848).

## Acceptance criteria
- [ ] The text in the chart says "queued to be faxed". It says "sent" only after the fax service has confirmed it.
- [ ] The prescription shows its fax state (waiting, sent, failed, not known) with the time and the pharmacy to everyone who may read the prescription, in the "Reprint" list or a similar place. The message about an unknown result points to this place.
- [ ] When a prescription fax fails, or its result stays unknown, the prescriber is told inside CARLOS, for example with a tickler, once per fax.
- [ ] Nothing of this sends a fax again by itself.
- [ ] A test with a stub fax service covers sent, failed and unknown, and checks the chart text, the shown state and the message.

## Context
- Read in the code of `release/2026.08` at `32c5f4f151`, not run: no fax may be sent from the test system. The rights were read in its database.
- Also on `develop` at `01eeb01d95`: yes. The fax goes through `RxFaxPrescription2Action.java` there; the text and the later steps are the same.
- Related: #7409 (asks for the word "queued" in the note for an eForm fax), #6934 (retries and duplicates in the fax queue).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the prescription itself shows the state of its fax, the chart never says more than the program knows, and a failed fax goes back to the prescriber.
