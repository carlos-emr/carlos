# Drug search: products whose name starts with APO-, NOVO- or MYLAN- are never offered in the drug name box

> **Draft, not filed.** Priority: medium. For: `carlos-emr/drugref2026`. Group: [repair 16](README.md#repair-16). Text checked by a second reader.

## What happens
A prescriber who types `apo-ramipril` in the drug name box of the Rx page gets "No drug matches this search." The product exists and is on the market. The service leaves out every product whose name starts with APO-, NOVO- or MYLAN-, whatever was typed. In the installed catalogue 554 marketed products have a name that starts with APO- alone.

All other makers are found: `teva-ramipril` gives 10 entries. The older Search window finds the APO- products too. So the usual way tells the prescriber that a product does not exist, and another way in the same program offers it.

## Steps to reproduce
1. Open the Rx page of a synthetic test patient and type `apo-ramipril` in the drug name box. Do the same with `apo-metformin`, `novo-` and `mylan-`.
2. For comparison type `teva-ramipril`.
3. Type `apo-metformin` again and press "Search" to look for it in the Search window.

## Expected
A search that names the maker finds the products of that maker.

## Actual
All four searches of step 1 answer "No drug matches this search." The Search window lists 4 products for `apo-metformin`, 414 for `mylan-` and 274 for `novo-`.

## Cause
Leaving them out is deliberate and documented, so that the many products of these makers do not crowd a search for the ingredient. But both queries of `listSearchElement4` do it for every search, also when the text names the maker:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L917-L934

The setting `sort_down_mfg_tagged_generics` (switched on in the Debian packages) already puts products with a maker's name after the plain names. It sorts only after the list was cut at 60 rows, so removing the exclusion alone would let APO- names push others out of a broad search:
https://github.com/carlos-emr/drugref2026/blob/a8d500ad3166153a499d2b42995681566e93aaa5/src/main/java/io/github/carlos_emr/drugref2026/ca/dpd/TablesDao.java#L1115-L1131

## Acceptance criteria
- [ ] A search whose text names one of the three makers returns the products of that maker, with "Any" and with "Exact", also together with a strength (`apo-ramipril 10`).
- [ ] Unchanged: a search for the ingredient alone (`ramipril`) lists the same entries as today; products of the three makers do not push others out.
- [ ] Unchanged: the Search window finds the same products as today.
- [ ] A test runs `listSearchElement4` against an in-memory database, as `InactiveDateTest` already does, with a maker's name and with an ingredient.
- [ ] `docs/data-import.md` no longer says that the import leaves these names out: they are in the search table, only the two queries hide them.

## Context
- Checked on: `release/2026.08` of CARLOS EMR at `32c5f4f151`, installed from its Debian packages on Ubuntu 26.04 with synthetic data, with version `1.0.2` of the drug service. The counts were read in its database.
- The code is only in the drug service, at `a8d500ad31`; CARLOS itself has no part in it.
- Related: carlos-emr/drugref2026#39 (other faults of the same two queries), carlos-emr/carlos#7342 (a request to leave out more makers' names; no contradiction as long as a search that names the maker finds it).
- The planned separate prescribing module (CARLOS Rx) must not copy this: a search that names a product always finds it; a crowded list is solved by order and grouping, never by hiding.
