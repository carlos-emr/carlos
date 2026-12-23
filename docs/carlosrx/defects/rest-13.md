# Rx: The error page always says that the session has expired, also when the person is still signed in

> **Draft, not filed.** Priority: low. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
The server remembers for each login which patients have Rx open. When an Rx window asks for a patient that is not remembered, it shows one fixed page: "Session Expired. You have been signed out of CARLOS Rx due to inactivity. Please try your request again." The person is signed in, and trying again gives the same page. Nothing says that opening Rx again from the patient's chart solves it.

This happens to an ordinary user with an Rx window that stayed open while they signed out and in again.

## Steps to reproduce
1. Open Rx for a FAKE patient and click "edit" beside "Favorites". Leave this window open.
2. In another window of the same browser sign out, and sign in again.
3. Reload the first window.

A shorter way: sign in, and open the address `/rx/ViewEditFavorites2?demographicNo=<number of the patient>` for a patient whose Rx you have not opened.

## Expected
The page says what is true (Rx is not open for this patient any more) and offers to open Rx for this patient.

## Actual
The favourites editor, "Copy Favorites", the main page, the print window and the medication list all end on "Session Expired". "Favourite groups" answers "CARLOS Error: 404" in the same situation. The schedule in the other window works.

The text does not fit a real sign-out either: a signed-out browser was sent to the sign-in page and never saw it.

## Cause
- The text is fixed: [error.html 28-34](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/rx/error.html#L28-L34).
- Pages and actions send people there whenever the open Rx of the patient is not found, for example [SearchDrug3.jsp 116-123](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L116-L123), [EditFavorites2.jsp 66-73](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp#L66-L73), [RxViewScript2Action.java 107-113](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxViewScript2Action.java#L107-L113), [RxWriteScript2Action.java 243-248](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L243-L248). "Favourite groups" sends 404: [RxFavoriteGroups2Action.java 55-59](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxFavoriteGroups2Action.java#L55-L59).
- It can also happen without signing out: the server keeps about 25 patients per login and forgets the oldest ones without unsaved cards: [RxSessionBeanResolver.java 78-83](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSessionBeanResolver.java#L78-L83).

## Acceptance criteria
- [ ] A person who is signed in reads that Rx is not open for this patient any more, with a button that opens Rx for the same patient.
- [ ] A person whose session has really ended still gets the sign-in page.
- [ ] "Favourite groups" shows the same page instead of "CARLOS Error: 404".
- [ ] A request without a patient, or for a patient the login may not see, still shows no patient data and does not offer the button.
- [ ] A request that would change something for a patient whose Rx is not open is still refused.
- [ ] `RxPatientLinkJspRegressionUnitTest` and `RxViewScript2ActionUnitTest`, which expect `error.html` today, check the new answer. A browser check opens the favourites editor for a patient whose Rx is not open.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The limit of 25 patients was read in the code, not run.
- Also on `develop` at `01eeb01d95`: yes, the same lines.
- The planned separate prescribing module (CARLOS Rx) must not copy this: the address of a page names its patient and is enough to open it, and an error page names the real reason and the next step.
