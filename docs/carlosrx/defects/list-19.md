# Rx: the patient's registry diagnoses ("Diseases") never appear beside the drug list

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The left column of Rx has a section "Diseases" that should list the patient's diagnoses from the disease registry. No user with one of the supplied roles ever sees it, because the page asks for a right that does not exist. The prescriber misses kidney disease, heart failure or pregnancy at the place where a drug is chosen, and does not know that something is missing.

## Steps to reproduce
1. Sign in as a doctor and open the legacy chart of a FAKE patient. Click "Disease Registry", enter `250` (diabetes) and press "Add".
2. Open Rx for this patient and look at the left column.

## Expected
A section "Diseases" that lists the diagnosis.

## Actual
The column shows the allergies, "Medical History" and the favourites. "Diseases" is not there, and nothing says that it is missing. The diabetes flowsheet of the same patient lists the diagnosis.

## Cause
- The section asks for the right `_rxresearch`: [`SideLinksEditFavorites2.jsp:112-117`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L112-L117). No supplied role has it, and nothing else in the program knows it. The page where an administrator gives rights offers only names that the database already has (read in the code, not run): [`providerPrivilege.jsp:117-132`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/admin/providerPrivilege.jsp#L117-L132).
- The disease registry uses `_dxresearch`, which doctors have: [`V1.0.2__on_data.sql:36082`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/on/V1.0.2__on_data.sql#L36082), [`V1.0.2__bc_data.sql:41300`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/database/mysql/migration/bc/V1.0.2__bc_data.sql#L41300).
- A unit test fixes the wrong name in place: [`RxPatientLinkJspRegressionUnitTest.java:290-292`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/test/java/io/github/carlos_emr/carlos/prescript/RxPatientLinkJspRegressionUnitTest.java#L290-L292).
- With the right name one more gap appears: a diagnosis without a description is left out silently: [`SideLinksEditFavorites2.jsp:122-139`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SideLinksEditFavorites2.jsp#L122-L139).

## Acceptance criteria
- [ ] Users with the right to read the disease registry see the active diagnoses of this patient. Users without it see a line that says that they have no access.
- [ ] A diagnosis is shown with its text, or with the code when there is no text.
- [ ] Unchanged: diagnoses that were resolved or deleted in the registry are not listed. The query already leaves them out: [`DxresearchDAOImpl.java:375-384`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/commn/dao/DxresearchDAOImpl.java#L375-L384).
- [ ] The unit test above expects the right name. A test checks that every right named in the Rx pages exists in the supplied data.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same name.
- Related: none found.
- The planned separate prescribing module (CARLOS Rx) must not copy this: the active diagnoses stand beside the medication list, and a section that a user may not see says so instead of being left out.
