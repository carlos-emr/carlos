# Rx: On an installed server a normal sentence in "Protocol Reference" blocks Save, with wrong advice

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: no repair of its own: any time, or together with a change nearby. Text checked by a second reader.

## What happens
A server installed from the packages has a firewall in front of CARLOS EMR. It lets ordinary clinical sentences through in the directions, the drug name and the comment of a prescription card. It does not know three other text fields: "Protocol Reference", the name of the outside provider, and the text typed for the indication. A normal sentence in one of them, with a semicolon for example, blocks Save. The message then tells the prescriber to close the window and to open Rx again. That does not help, and what was typed behind "more" is lost.

## Steps to reproduce
On a server installed from the packages (not in the development container):
1. In Rx, stage a drug for a FAKE patient with "Take 1 cap PO daily".
2. Open "more", type "FAKE warfarin protocol; last INR 2.4" into "Protocol Reference" and press "Save".
3. Do as the message says: close the window and open Rx again for this patient.
4. Repeat step 2 with the outside provider "FAKE-Lee; head of clinic" (tick "Prescribed by Outside Provider" first), and with "diabetes; last HbA1c 7.2" in the indication box.

## Expected
The prescription is saved. If a text is refused, the message names the field, and the cards stay as they are.

## Actual
- Steps 2 and 4: nothing is saved (HTTP 403). Message: "The prescription was NOT saved. This window no longer matches an open prescription session for this patient. Close it and reopen Rx from the patient's chart. (HTTP 403)".
- Step 3: the card and its directions are still there, "Protocol Reference" is empty.
- With a comma instead of the semicolon the prescription is saved.
- The firewall tests of the project use seven ordinary sentences. Five of them are refused in each of the three fields, none in the directions, the drug name and the comment.
- The suggestions under the directions (earlier directions for this drug) are stopped in the same way: from the semicolon on, the request is refused and the list stays empty, without a message.

## Cause
- Only three fields of a card are named in the firewall rules: [RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf 125-147](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf#L125-L147). The fields without a rule: [prescribe.jsp 568-569](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L568-L569), [506-509](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L506-L509), [333](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L333).
- The rule for this address names four other fields, but not `term`, which asks for the suggestions: [REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf 1291-1318](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf#L1291-L1318), [prescribe.jsp 885-905](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L885-L905).
- Every refusal that the page does not know gets the text about the closed session: [SearchDrug3.jsp 3904-3905](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L3904-L3905), [oscarResources_en.properties 261](https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/resources/oscarResources_en.properties#L261).

## Acceptance criteria
- [ ] "Protocol Reference", the outside provider's name, the indication text and the request for suggestions accept the sentences that the firewall tests already use for the directions.
- [ ] Only these fields are opened. Requests that the firewall tests expect to be refused are still refused.
- [ ] When the firewall refuses a save, the message says that a text on the card was not accepted. It does not advise to close the window, and all entries stay.
- [ ] A window whose Rx session is really gone still gets the text of today.
- [ ] `scripts/lib/waf-corpus-rows.js` has a row for each of these fields, beside `rx-update-script` and `rx-comment-save`, and `ClinicalProseWafExclusionRegressionTest` covers them.
- [ ] A test lists every free-text field of the card and fails when one has no row.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rules and lines (some have moved).
- Related: #4573 and #4638 (closed) repaired the same fault for the directions, the drug name and the comment. #6910 lists the same kind of gap for other pages, not for Rx. The suggestions are finding 346 in `docs/ui-tests/app-findings-log.md`, still open there and without a ticket.
- The planned separate prescribing module (CARLOS Rx) must not copy this: its few save addresses and field names are fixed, a test sends clinical sentences through the real firewall for each text field, and a refusal keeps every entry and names the field.
