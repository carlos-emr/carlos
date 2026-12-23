# Rx: Printed prescriptions say "Dr." for every prescriber, also for a nurse practitioner

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
The paper and the PDF put "Dr." in front of the prescriber's first name, whoever the prescriber is. A nurse practitioner, midwife or pharmacist who prescribes appears twice as "Dr." on the prescription: in the clinic block and below the signature. The pharmacy reads a wrong title, and the prescriber hands out a document with a title that is not theirs. The code of the fax does not add "Dr.", so the fax and the paper of one prescription name the prescriber differently.

## Steps to reproduce
1. Log in as a FAKE nurse practitioner who has no text of their own under Preferences, "Account & Advanced", "Edit Text Signature".
2. Open Rx for a FAKE patient, prescribe a drug and press "Save And Print".
3. Look at the name in the clinic block and below the signature line. Press the Rx logo and look at the PDF.

## Expected
The name as it stands in the provider record, with a title only when one was entered for this provider.

## Actual
"Dr. Juliet FAKE-NursePractitioner", two times on the paper and two times in the PDF. With an own text such as "Juliet FAKE-NursePractitioner, NP" the "Dr." is gone everywhere.

## Cause
- The class that loads the prescriber adds "Dr." to every first name that does not have it: [RxProviderData.java 85-91](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxProviderData.java#L85-L91).
- The preview takes the name from there: [Preview2.jsp 226-233](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L226-L233). The fax takes it from the provider record, without a title: [FrmCustomedPDFServlet.java 1244-1248](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1244-L1248).
- The consultation letter has the same source. It already removes the "Dr." and adds only the title the user has chosen (on `develop` in `ConsultationPDFCreator.java`, lines 451-454): [ConsultationLetterDataAssembler.java 248-260](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationLetterDataAssembler.java#L248-L260).

## Acceptance criteria
- [ ] Paper, PDF and fax show the same name. "Dr." appears only for providers for whom it is recorded.
- [ ] A clinic can record the title or the designation of a provider (Dr., NP, RM, ...). Existing physicians do not lose their "Dr." silently: the release notes or a report say what has to be set.
- [ ] A text entered under "Edit Text Signature" is printed as today.
- [ ] Consultation letters and other users of this class keep their result.
- [ ] Unit tests cover a physician, a nurse practitioner and an own text for the preview, the PDF and the fax. `FrmCustomedPDFServletUnitTest.shouldUsePrescriberName_whenNoSignatureTextOnFile` covers the fax already.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; that half is read from the code and its test.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- Related: #7311 (long names in the prescriber block of the PDF).
- The planned separate prescribing module (CARLOS Rx) must not copy this: name, title and licence number come from the provider record, and nothing is added in code.
