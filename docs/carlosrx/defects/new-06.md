# Rx: The QR code on a prescription is usually missing from two drugs on, and it changes some letters and signs

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text not yet checked by a second reader.

## What happens
A provider can switch on "Print QR Codes on Prescriptions". The code holds the prescription in a form that a pharmacy program can read. With the shipped settings there is room for about one drug. A prescription with two ordinary drugs usually gets no code: the print window shows a broken picture, and the printed or faxed PDF has none. Nobody is told why. When a code is made, it can hold other letters and signs than the prescription, for example "FAKE-?ukasz" for a patient named "FAKE-Łukasz" and "dose ? 4 g" for "dose ≤ 4 g".

## Steps to reproduce
1. Log in as a provider, open the preferences and switch on "Print QR Codes on Prescriptions".
2. For a FAKE patient prescribe `METFORMIN 500MG`, "Take 1 tab PO BID x 30 days", and press "Save And Print". The code is there.
3. Do the same with two drugs, for example `METFORMIN 500MG` and `RAMIPRIL 10MG`, both with directions for 30 days.
4. Prescribe one drug for a FAKE patient whose name has a letter such as "Ł" and read the code with a scanner.

## Expected
The code holds the whole prescription, letter by letter. If it cannot be made, the print window and the PDF say so.

## Actual
The part of CARLOS that makes the codes was run with synthetic data:

| Text | Length | Result with the shipped setting (level H, at most 1,273 characters) |
| --- | --- | --- |
| one drug | 818 characters | code made |
| two drugs | 1,278 characters | "Data too big", no code |
| three drugs | 1,761 characters | "Data too big", no code |

Read back, "é", "ë" and "µ" (micro sign) were right. "Ł", "≤", the long dash in "2–4 tabs" and the Greek letter "μ" came back as "?". "½ tab" came back with another sign in place of "½".

What the print window and the PDF show without a code was read in the program text.

## Cause
A long text is meant to be split over several codes, in parts of 2,953 characters. That is the limit of the weakest setting, L. The shipped setting is H, which takes 1,273:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/utility/QrCodeUtils.java#L60-L97
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/carlos.properties#L770-L780

No character set is given to the QR library. It then uses a Western European one, puts "?" for all other signs and does not tell the scanner what it used:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/utility/QrCodeUtils.java#L106-L114

A failure is only written to the log. The picture then answers with an error, and the PDF leaves the code out:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/web/PrescriptionQrCodeUIBean.java#L115-L121
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp#L649-L656
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java#L1949-L1962

The present test uses level M, not the shipped H, and does not notice this.

## Acceptance criteria
- [ ] With the shipped settings, prescriptions with one, two and ten drugs and long directions get one or more codes that hold the whole text when they are read back in order.
- [ ] "FAKE-Łukasz", "≤", "½", "2–4 tabs" and both kinds of "µ" are read back unchanged.
- [ ] When no code can be made, the print window and the PDF say so in words. No broken picture is shown.
- [ ] Unchanged: prescriptions of a provider who has not switched the codes on look as before.
- [ ] `QrCodeUtilsUnitTest` and `PrescriptionQrCodeUIBeanUnitTest` use the shipped level, make the codes for these prescriptions and read them back.

## Context
- Checked with the classes of `release/2026.08` at `32c5f4f151` from the Debian packages and synthetic data, in a small program of its own. The print window, the PDF and a real scanner were not tried.
- Also on `develop` at `01eeb01d95`: yes, the same code and the same settings.
- Related: the ticket [output-25](output-25.md) ("Small faults in the print window, the Reprint list and the pharmacy card") (the code follows the preference of the person who is logged in and not of the prescriber).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a code is printed only when it holds the whole prescription, otherwise the page says that there is none.
