# Rx: The web service answers "unexpected error" when a drug is stopped as "Dose change" or "Entered in Error"

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text not yet checked by a second reader.

## What happens
Another program can stop a drug through the web service of CARLOS. It has to name a reason. The prescribing page offers two reasons that the service does not know: "Dose change" and "Entered in Error". A program that sends one of them gets status 500 and the text "An unexpected error occurred while processing the request." The drug stays active, and neither the program nor its user learns that only the reason was wrong.

## Steps to reproduce
1. With a program that may write prescriptions, send `POST /ws/services/rx/discontinue?drugId=<id>&demographicNo=<patient>&reason=doseChange` for a current drug of a FAKE patient.
2. Send it again with `reason=enteredInError`.
3. Send it again with `reason=cost`.

## Expected
The service accepts every reason that the prescribing page offers. An unknown reason is answered with status 400 and the list of the accepted ones.

## Actual
Read in the code: steps 1 and 2 end with status 500 and nothing is changed. Step 3 stops the drug.

## Cause
The service has its own list of reasons, without these two, and throws an exception for every other value:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/RxManagerImpl.java#L70-L74
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/managers/RxManagerImpl.java#L423-L425

The exception becomes the general answer:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping/GeneralExceptionMapper.java#L67-L69

The page keeps a second list:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1260-L1276

## Acceptance criteria
- [ ] The service accepts `doseChange` and `enteredInError` and stores them like the page does.
- [ ] The page and the service use one list of reasons, or a test compares the two lists.
- [ ] A missing or unknown reason is answered with status 400 and names the accepted values. The drug is not changed.
- [ ] Unchanged: the reasons that work today, and the answer for a drug that is already stopped or belongs to another patient.
- [ ] `RxManagerUnitTest` (`shouldDiscontinue_withValidReason`) covers every reason of the page.

## Context
- Read in the code of `release/2026.08` at `32c5f4f151`, not run. No page of CARLOS uses this address, so only other programs are affected.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- Related: #6915 (item `BUG-D05-05`: a drug stopped as "Entered in Error" is not counted as stopped elsewhere, because a third list lacks this reason).
- The planned separate prescribing module (CARLOS Rx) must not copy this: the reasons exist in one place, and the page, the web service and the reports read them from there.
