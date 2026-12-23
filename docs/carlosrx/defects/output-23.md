# Rx: An empty "Text Signature" in Preferences prints prescriptions without the prescriber's name

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 9](README.md#repair-9). Text checked by a second reader.

## What happens
In Preferences a provider can enter a text that replaces the name on prescriptions. If the box is left empty and "Submit" is pressed, or an old text is cleared with "Update", an empty text is stored. From then on every prescription of this provider has no name: not in the clinic block and not below the signature line. No message appears, neither in Preferences nor when prescribing. A pharmacy cannot see who prescribed and may refuse the prescription.

## Steps to reproduce
1. As a FAKE provider open Preferences, "Account & Advanced", "Edit Text Signature". Leave the box empty and press "Submit".
2. Open Rx for a FAKE patient, prescribe a drug and press "Save And Print".
3. Look at the paper, then press the Rx logo and look at the PDF.

## Expected
An empty text means "no text of my own": the name from the provider record is printed.

## Actual
Paper and PDF have an empty line where the name should stand. The fax follows the same rule in the code.

## Cause
- The page stores whatever is in the box, also nothing: [ProEditSignature2Action.java 87-92](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/providers/pageUtil/ProEditSignature2Action.java#L87-L92).
- Any text that is not null counts as a signature. The comment there names "a deliberately empty signature", but a prescription without the prescriber's name cannot be meant: [ProSignatureData.java 50-65](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/providers/data/ProSignatureData.java#L50-L65).
- Preview, PDF, fax and the stored text of the prescription then use this text instead of the name: [Preview2.jsp 226-233](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L226-L233), [FrmCustomedPDFServlet.java 1244-1248](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1244-L1248), [ViewScript2.jsp 223-230](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp#L223-L230), [RxPrescriptionData.java 731](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/data/RxPrescriptionData.java#L731).

## Acceptance criteria
- [ ] With an empty text, or one of blanks only, paper, PDF, fax, the address list of multi-site clinics and the stored text of the prescription show the name from the provider record.
- [ ] Providers who already have an empty text stored are covered without a change of their data.
- [ ] A text that is not empty is printed as today.
- [ ] A prescription without any prescriber name is never printed or faxed.
- [ ] `FrmCustomedPDFServletUnitTest` gets a case for the empty text beside `shouldUsePrescriberName_whenNoSignatureTextOnFile`, and a browser check covers the preview.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. No fax was sent; that half is read from the code.
- Also on `develop` at `01eeb01d95`: yes, the same code.
- The planned separate prescribing module (CARLOS Rx) must not copy this: a prescription cannot be issued without the prescriber's name, and an empty own text means the name from the provider record.
