# Scratch pad: A note with certain words cannot be opened again, because the firewall blocks the page that shows it

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: outside Rx. Text not yet checked by a second reader.

## What happens
A server installed from the packages has a firewall in front of CARLOS EMR. It also reads the pages that CARLOS sends back and stops a page that looks like an error message of a database. A saved note can contain such words by chance, for example the order number "ORA-12345". From then on the scratch pad cannot be opened any more. The provider cannot remove the words either, because that needs the same page. Ordinary clinical sentences are not affected, so this is rare.

## Steps to reproduce
On a server installed from the packages (not in the development container):
1. On the schedule page open the "Scratch Pad", type "FAKE note: call the lab about sample 12345" and save. Open it again: the note is there.
2. Change the note to "FAKE note: ask about order ORA-12345" and save.
3. Open the scratch pad again.

## Expected
A note that CARLOS has stored can be read and changed.

## Actual
- Step 2: the note is stored, but the page does not get the answer to its save.
- Step 3: the browser waits for more than 15 seconds and shows no page. The log of the web server says "Access denied with code 403 (phase 4)" and "Outbound Anomaly Score Exceeded (Total Score: 5)".

## Cause
Answers of the types text and JSON are inspected, and one match is enough to stop an answer (the limit is 4, a match counts 5):
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/main.conf#L98-L106
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/crs-overrides.conf#L27-L38

The rule that matches here is 951120 of the standard rule set. It looks for "ORA-" with four digits and for some other error texts of databases.

The scratch pad has an exception for the note that is sent to the server, and one for the characters "<?" in the answer to a save. The page that shows the note has none:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf#L2216-L2226
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf#L2913-L2918

For the Ontario drug history the same fault was found and repaired in the same file:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf#L2969-L2996

## Acceptance criteria
- [ ] A scratch pad note with "ORA-12345" can be saved, opened again, changed and found in the older versions.
- [ ] It is decided and written down which other pages show free text of users and need the same exception. Only the scratch pad was tried.
- [ ] Unchanged: a real error page of CARLOS with a database or program error is still stopped.
- [ ] `scripts/waf/check-clinical-policy.py` has cases for the scratch pad page and for the answer to its save: this note passes, an answer with an error status is stopped.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data.
- Also on `develop` at `01eeb01d95`: yes, the same rules.
- Related: #4574 (closed: the same effect with the characters "<?" in two other answers), #3983 (closed: the Ontario drug history).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a test sends comments, directions and drug names with such words through the real firewall, in both directions.
