# Drug search: the drug name list stops at the first few dozen matches and nothing says it is incomplete

> **Draft, not filed.** Priority: medium. For: `carlos-emr/carlos`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
The drug name box on the Rx page shows only the first part of a long list, and does not say so. The service takes the first 60 rows in alphabetical order, removes double names, and leaves the rest out. For "ciprofloxacin" the page shows 50 products and stops at PHL-. Another 28 names match, 12 of them still on the market, for example PMS-CIPROFLOXACIN 500MG and SANDOZ CIPROFLOXACIN 500MG.

A prescriber who reads the list to the end must think that these products do not exist. They only appear when more of the name is typed.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient and type `ciprofloxacin` in the drug name box.
2. Scroll to the end of the list.
3. Type `pms-cipro` instead.

## Expected
When there are more matches than the list shows, the list says so and asks for a longer search text.

## Actual
Step 2: 50 rows, the last one is `PHL-CIPROFLOXACIN 250MG`, and no notice. Step 3 finds `PMS-CIPROFLOXACIN 500MG` and four more.

## Cause
The limit of 60 rows is applied in the query. Double names are removed afterwards, so the page usually gets fewer than 60 rows and cannot guess that the list was cut:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L101
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L986-L1006

The limit is documented, but the answer does not say when it was reached. The page lists the rows of the answer and adds no notice:
https://github.com/carlos-emr/carlos/blob/32c5f4f151a5ddb9f18130d6aca56d59beda141d/src/main/webapp/WEB-INF/jsp/rx/SearchDrug3.jsp#L2518-L2533

So both repositories need a change: the drug service reports that there is more, and the page shows it.

## Acceptance criteria
- [ ] The answer of the service says when matches were left out, for example because it asked for one row more than the limit. CARLOS keeps working with a service that does not say it yet, and the other way round.
- [ ] The page then ends the list with a line such as "More products match. Type more of the name."
- [ ] That line cannot be picked with the mouse, the arrow keys or Enter, like the line "No drug matches this search." today.
- [ ] Unchanged: a search with fewer matches shows no such line, and the entries and their order stay the same.
- [ ] `scripts/rx-drug-search-requests.test.js` covers a shortened and a complete answer, and `scripts/rx-search-keyboard-playwright-checks.js` finds the line for a broad search.

## Context
- Checked on: `release/2026.08` at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, with version `1.0.2` of the drug service. The missing names were counted in its database.
- Also on `develop` at `01eeb01d95`: yes, the page lines are the same. The drug service was read at `a8d500ad31`.
- Related: carlos-emr/drugref2026#39 (the limit is applied before double names are removed: repairing only that makes the list longer, but still silent), #7342 (a request for a better order of the same list).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a shortened list always says that it is shortened.
