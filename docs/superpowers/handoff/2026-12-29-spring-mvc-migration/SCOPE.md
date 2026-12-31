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
| 10 | **No old servlet answers for CARLOS beside Spring MVC.** The 17 plain servlets of `web.xml` (PDF of forms, prescriptions and eForms, downloads, uploads, charts, pictures, the patient list by appointment, the pictures of the sign-in page) become controllers and services at the same addresses, with a declared right. A servlet that has to stay names the reason | 17 servlets, one of them without an address | The list of servlets in a test, contract tests of the addresses |
| 11 | **What a class needs stands in its constructor.** The old helper classes that controllers, servlets and pages use (`RxPrescriptionData`, `DemographicData`, `EFormUtil`, `EDocUtil` and others) are made with `new` or called as static methods and fetch their DAOs themselves with `SpringUtils.getBean`. They become services or loaders with a constructor, their writes get a transaction, and controllers and services receive them. Row 4 counts a write through such a class as a write of the controller. A static entry that a published contract or a class outside the web layer still needs stays as a thin wrapper | about 250 classes, about 75 of them write; about 410 controllers and pages name one | The test of row 4 follows calls into these classes; no `SpringUtils.getBean` in anything that a controller, servlet or page uses |
| 12 | **The checks on GitHub are green on the head of the pull request, and SonarCloud passes its gate.** No reliability or security finding is left in the code of this pull request. A class or page that is rewritten here carries no SonarCloud finding; the other files are swept at the end. A finding is repaired, never hidden; one that is false or would change a contract is named with its reason | 21 of 82 checks failed; 9,232 findings in 1,408 files, 11 of them bugs or vulnerabilities | The checks of the last push. Before each push the same jobs run locally as far as they can |
| 13 | **Spring Security guards the whole application.** One filter chain in front of every address, everything refused that is not declared; sign-in with second factor and ONE ID, lockouts, sessions, the check for forged requests and the security headers run in it. For users, installed eForms and outside programs nothing changes | rights of pages and password hashing use it; 31 filter mappings of our own do the rest | A recording of every step of signing in, of sessions, tokens and headers on the Struts version and on this one, with HTTP and in the browser; attacks as tests; a security review by somebody who wrote none of it |

Classes that only other parts of the application use (import of laboratory files, billing files, jobs: about 140 that fetch their services in the same way) are not in the web layer. They are changed where this work touches them, and a test keeps their number from growing.

REST and SOAP are answered by Spring MVC already, through a servlet for each application; their contracts stay as they are. The file servlet of Tomcat, the JSP servlet, the script of CSRFGuard and the terminal servlet of the FHIR protocol stay.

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

## Access stays by role

Decided by the owner on 31 December 2026: "make it secure but don't break what was working", "receptionists have to see everyone", "we do not need to get granular by
patient, yet, though it would be good to be able to", "doctors and moas nurses and emr admins different rights", and model it so that more can be done with it later, without
big changes now.

- **The model is the one of `release/2026.08`.** The role decides what a person may see and do, and that holds for any patient. Doctors, nurses, MOAs, receptionists and
  administrators keep the rights they have. A clinic can give its roles more rights than the shipped rows, so the shipped rows alone do not prove that nobody loses something.
- **No new check for a single patient.** Checks for a patient that the release makes stay as they are at the same place. One that this work has added comes out again.
- **A real hole is closed, narrowly:** a page without any right, a download that skips the right its page asks for, a user with read rights who can store something. Before the
  repair three questions are answered with facts: does the normal way to the same thing ask for this right already? Can everybody who sees the link still open the page? Does no
  normal way of work end in a 403? If one answer is no, the owner decides.
- **Ready for more, without building it now:** a page declares its right in one place, and every question goes through `SecurityInfoManager`, which can already answer for one
  patient. No second way to ask is added, so finer rules can come later without touching each page.
  [The rights model](../../../access-rights.md) says how it works, how OpenEMR and FHIR do it, and what could come later. None of that is built in this pull request.
- A report linked with the requisition of another patient, or a save on the wrong record, is a fault in the data, not a question of access. It is repaired.

## Checked in a real browser, all the way

The owner on 31 December 2026: "are you looking at the browser for those tests? playwright etc?" Until then the Playwright checks of the repository had only been adapted and checked for their syntax. That proves nothing about a page. From now on:

1. **Both versions, every check.** The owner on 31 December 2026: "and you check both this and the old version with playwright?" Until then only what failed on Spring was to be repeated on Struts. Now every check runs on both, against CARLOS servers with FAKE data: the Struts version of the newest `release/2026.08`, and the Spring version. First sign-in, one check for each module and every check that the first push touches; then the complete suite in both provinces, before the pages are rewritten (step 5 below). The result on Struts, with pictures of the screens, is what a rewritten page is measured by. A difference is not a fault by itself: it is broken by the migration, broken before, a repair made on purpose, or a matter of the test set-up, and each one gets its verdict.
2. **First push.** The same checks run on the joined changes. The push does not wait for the last of them, because the jobs on GitHub and SonarCloud can only look at what is pushed. The text of the pull request says how many have run. A failure that the changes caused is repaired before anything else is added.
3. **Each portion** that changes a page, a form or a script is finished only when its checks have run on a server: clicks, keyboard, saving, windows, printing, no script error, nothing refused by the script policy.
4. **At the end** the complete suite in both provinces.

No check is changed to make it pass. A check that cannot run in an environment (packaged firewall, a real outside system) is named as not run, with the reason, and is due in the package tests. No check may reach a real outside system: fax, Teleplan, MCEDT, OLIS, e-mail.

## Defects found on the way

The owner on 31 December 2026: "if you find real defects unrelated to the conversation, fix them anyways". A proven defect is repaired in this pull request, also when it is older than the migration or has nothing to do with it: a failing test first, a commit of its own, an entry in [the register](differences.md). "Found, not changed" is no longer a place where a defect may stay. The lists of that name in `notes/`, `plans/`, `differences/` and [security-findings.md](security-findings.md) are checked entry by entry against the code: repaired, a question for the owner, or no defect with the reason.

- A defect that `release/2026.08` has as well also gets an issue there. That holds for weaknesses of access too: they are public since 31 December, on the owner's word.
- The limits stay: closed directories, published contracts, and no right becomes broader. A repair that needs one of these is a question for the owner, with a proposal.
- What a clinic may want as it is, is a question and not a defect.

## Order

1. CI, `release/2026.08`, the open review threads and the finished patches: the first push. Their browser checks run on until all are through.
2. The common parts, before many people need them: validation, tracing, the test for writes, and for pages a standard, tools and three finished examples.
3. Controllers and services, module by module, with rows 1 to 5 and 11 done in one go for each feature. The servlets of row 10 go with the module that they belong to.
4. The complete comparison with the Struts version, **before the pages are rewritten**, so that each difference comes from a controller. It runs in parts as modules are finished, then complete. It runs no script and does not see REST and SOAP; the browser checks and their own tests do.
5. Pages and scripts, feature by feature. Each is compared with the version just before, with the same data, clock and user: the HTML is the same but for scripts and event attributes. Equal HTML does not prove that a button works, so each portion also has its browser checks and a review by somebody who did not write it.
6. The transitional form and the guessing filter go. The tests of rows 4, 6 and 7 lose their last exceptions.
7. The complete proof of [VALIDATION.md](VALIDATION.md) in both provinces, documents, and reviews by people who wrote none of it. Then this folder goes and the pull request leaves draft. The owner merges.

Unchanged: `database/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` stay untouched, only FAKE data, no test is skipped or weakened, no history is rewritten.
