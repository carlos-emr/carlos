<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Scope of pull request #7678

**All of it is done in this pull request.** Replacing Struts was the first part. The scope is the whole web layer of CARLOS EMR in modern Spring MVC: addresses, rights, controllers, services, forms, pages, scripts and tracing, for every page of the application. Nothing in the table below becomes a follow-up issue or a second pull request. Where an older text in this folder or in the pull request says less, this page is right.

The owner on 31 December 2026: "no we do it all here", "this was always meant to be all of it, so update the plan / pr etc so this scope is very clear going forward", and "we don't want to break existing external contracts as detailed in those notes, but we can do the right implementation if needed beside, add compatibility" shims "to keep contract and wrap".

## What is finished at the end

Counts are from a text search of the branch after `release/2026.08` at 4fd5efbe2b8 was merged. They show the size of the work and are not the proof.

| | Finished means | At the start | Proof |
|---|---|---|---|
| 1 | **No Struts**, and nothing of the transitional form: no `@PageController`, `PageSupport`, `@Outcome`, `@PageAttribute` | 929 classes in the transitional form | Build check, start of the application |
| 2 | **One address, HTTP method and right for each operation.** No parameter chooses an operation, but for the published addresses | about 790 operations, 37 moved | Route table, `moved-operations.tsv` |
| 3 | **Stateless controllers**, one for each feature. A handler checks, gets, calls the service and answers | 18 finished | Architecture tests |
| 4 | **Business rules and writes in services.** A controller never writes through a DAO, an `EntityManager` or JDBC. Writes that belong together are one transaction | 311 controllers use a DAO, about 112 write through one | A test on the compiled classes, rollback tests |
| 5 | **Declared validation.** The checks a form has today are declared on its form class and checked by a validator, with messages from the resource files. No new limits. Rules that need the database stay in the service | none declared | Page tests of each form |
| 6 | **Pages only draw.** No Java in a JSP or JSPF: no scriptlet, declaration or expression, no bean, DAO or session access, no decision about a right. The controller hands over one prepared page model, the page uses EL, JSTL and the `carlos` tags | 973 of 1,114 page files need work, with this row or the next; 285 fetch beans themselves | A test over every page without a list of exceptions; the same HTML as before |
| 7 | **Scripts are files.** No inline script, no `on…` attribute, no `javascript:` address. Each page gets a script policy without `unsafe-inline`, each script file an integrity value | 636 pages with script blocks, 669 with event attributes | A test over every page without a list of exceptions; browser checks that watch for refused scripts |
| 8 | **Requests can be followed.** Each log line of a request has the number that the user sees on an error page; times and errors for each address pattern. No patient data in either | only failures have a number | Tests |
| 9 | **The guessing filter is gone** (`HttpMethodGuardFilter`), and each class of our own in `app/mvc` does something that plain Spring cannot do | | Route tests, final review |

Page policies do not apply to the content of installed eForms: that is data of the clinic and keeps the policy it has.

## What must not break

The clinical screens, the steps of the users and the printed results stay as they are. So do rights: they may move to another place in the code, but never become broader.

Contracts with the outside stay whole. They are described in [frozen.tsv](tables/frozen.tsv), [rules](rules.md) section 4, [design](DESIGN.md) under "The legacy selector exception", [answers](answers.md) and [OSCAR 19 eForms in CARLOS](../../../eform-oscar19-compatibility.md):

- installed eForms: the addresses with and without `.do` or `.jsp`, the field names, the scripts they load, and the functions, elements and windows of CARLOS pages that they call;
- the form packages of `carlos-forms` and `carlos-forms-rourke`;
- REST, SOAP, FHIR and OAuth clients, `carlos-ctl`, and links in stored settings, messages, e-mails and letters;
- provincial and other systems: Teleplan, MCEDT, OLIS, HL7 and laboratory uploads, ONE ID, fax, DrugRef;
- files and printouts that others read, with their names, types and encodings.

**How the two go together: the right implementation beside, the contract kept by a thin wrapper.**

1. Write the operation as this page asks for it: its own address, method and right, a service, a page model.
2. Keep the published entry as a small adapter in front of it. It accepts only the published values, in the published method, and passes them on. It has no business rule, no query and no second check that could differ. A comment names the caller it is for.
3. The same holds for scripts: a function that an eForm, a form package or another window calls keeps its name as a wrapper around the new code.
4. Each adapter has a contract test with requests as the real caller sends them: missing and repeated fields, a refusal, an error, the answer with its status, headers, type and bytes.
5. An adapter without a proven caller is not written. A contract is not dropped or changed without a decision of the owner.

## Order

1. CI, `release/2026.08`, the open review threads and the finished patches: the first push.
2. The common parts, before many people need them: validation, tracing, the test for writes, and for pages a standard, tools and three finished examples.
3. Controllers and services, module by module, with rows 1 to 5 done in one go for each feature.
4. The complete comparison with the Struts version, **before the pages are rewritten**, so that each difference comes from a controller.
5. Pages and scripts, feature by feature. Each is compared with the version just before, with the same data, clock and user: the HTML is the same but for scripts and event attributes.
6. The transitional form and the guessing filter go. The tests of rows 4, 6 and 7 lose their last exceptions.
7. The complete proof of [VALIDATION.md](VALIDATION.md) in both provinces, documents, and reviews by people who wrote none of it. Then this folder goes and the pull request leaves draft. The owner merges.

Unchanged: `database/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` stay untouched, only FAKE data, no test is skipped or weakened, no history is rewritten.
