# Rx: the long-term switch flips back without a message when the change is refused or fails

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
When the change of the long-term switch is not saved, the switch jumps back after half a second and nothing else happens. A prescriber who has already looked away believes that the drug is now marked. Who does see it does not learn why. It happens for every stopped drug in the view "All", because the switch is offered there although it can never work.

## Steps to reproduce
1. In Rx, stop a drug of a FAKE patient and open the view "All".
2. Click the long-term switch ("LT Med") of the stopped drug and confirm the question.

## Expected
The switch cannot be used on a stopped drug. When a change fails, a message says so.

## Actual
The switch moves back by itself. The page says nothing. A server error, a refusal (403) and a lost connection look the same (made up in the browser). Only two cases give a message: another window has changed the drug, or its treatment type does not allow the change.

## Cause
- The server answers a stopped drug with "no success" and no reason: [`RxWriteScript2Action.java:2601-2602`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxWriteScript2Action.java#L2601-L2602).
- The page speaks only for the treatment type and for status 409. All other failures only move the switch back: [`SearchDrug3.jsp:1378-1405`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L1378-L1405).
- The list draws a working switch on every row, archived or not: [`ListDrugs.jsp:318-322`](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/ListDrugs.jsp#L318-L322).

## Acceptance criteria
- [ ] Stopped, replaced and deleted drugs show their long-term mark, but it cannot be clicked.
- [ ] Every failed change gives a message that the change was not saved: refused, not found, server error, lost connection, expired sign-in. The switch then shows the stored state.
- [ ] Unchanged: the two present messages, and the switch of an active drug.
- [ ] A browser check answers the request with 200 "no success", 403, 500 and a dropped connection, and expects a message each time.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same code at shifted lines.
- Related: #5169 (what the switch keeps when it saves).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a control that cannot work is not offered, and every change that was not saved says so beside the control.
