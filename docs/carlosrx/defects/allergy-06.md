# Rx: the allergy warning on a drug card leaves out how severe the allergy is and is easy to miss

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 1](README.md#repair-1). Text checked by a second reader.

## What happens
When a drug matches a recorded allergy, its card shows one line of small red text: "Allergy: PENICILLINS Reaction: rash". The severity is not there: an allergy recorded as Severe looks the same as one recorded as Mild, and when no reaction was written down the line gives no hint at all. The page receives the severity from the server and does not use it, while the older prescription editor does show it. The line has no heading, frame or symbol, stands among the fields of the card, and is not announced to a person who works with a screen reader.

## Steps to reproduce
1. For a FAKE patient press "Penicillin" on the allergy page, choose severity Severe, write the reaction "FAKE anaphylaxis" and save.
2. Open Rx and add AMOXICILLIN 500MG CAPSULE. The card says "Allergy: PENICILLINS Reaction: FAKE anaphylaxis". Nothing says Severe.
3. Compare with the older editor: type "amoxicillin", press "Search", choose AMOXICILLIN (AMOXICILLIN TRIHYDRATE) under "Generic Name", then AG-AMOXICILLIN 500MG under "Brand Name". It says "Allergy: PENICILLINS Reaction: FAKE anaphylaxis Severity: Severe Onset of Reaction: Unknown".

## Expected
The warning names the severity, so that a severe allergy stands out from a mild one, and a missing reaction is shown as "not recorded". The warning is the most noticeable thing on the card and is announced when it appears.

## Actual
One line in 12 pixel type of normal weight, the same size as the text around it, without severity.

## Cause
The answer of the server carries `severity`:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxShowAllergy2Action.java#L285-L291

The script prints only name and reaction:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/share/javascript/allergy-alerts.js#L25-L27

into a small table cell without a role or a live region:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/prescribe.jsp#L308-L322

The older editor prints the severity:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/WriteScript.jsp#L1837-L1842

## Acceptance criteria
- [ ] The line on the card names the severity in words: Severe, Moderate, Mild, Unknown or No Reaction.
- [ ] A severe allergy can be told from a mild one without relying on colour alone.
- [ ] An empty reaction reads "not recorded".
- [ ] The warning is announced by a screen reader when it appears, and reads well at the normal text size of the page.
- [ ] Unchanged: names and reactions are written as plain text, never as HTML; the texts for pending, disabled, unavailable and "Not checked".
- [ ] `scripts/allergy-alerts.test.js` asserts the severity for each case, and `scripts/allergy-rx-alert-playwright-checks.js` reads it on the card.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data. The missing announcement was read in the page (no live region or role), not tried with a screen reader.
- Also on `develop` at `01eeb01d95`: yes, the same lines in `allergy-alerts.js` and in this part of `prescribe.jsp`.
- Related: #6915 (umbrella for prescriptions; does not mention this line).
- The planned separate prescribing module (CARLOS Rx) must not copy this: every allergy warning shows severity, reaction and the reason for the match, in words and with a mark, above the fields of the card.
