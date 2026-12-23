# CARLOS Rx: a new prescribing module (paused proposal)

**State: paused by the owner on 23 December 2026** ([issue #7479](https://github.com/carlos-emr/carlos/issues/7479)). This folder stores the work as it stood that day: a review of today's prescribing (Rx) pages, a proposal for a new module, a working mockup, and drafts for the defects that were found. No CARLOS code has changed, no defect ticket is filed, and CARLOS Rx itself does not exist yet.

Everything was read and tried on `release/2026.08` at `32c5f4f151`, with FAKE data only.

## What it is about

- **Repair first.** Today's Rx page has faults that can harm a patient, for example allergy warnings that do not appear for combination products. 16 small repairs come first, on the page everyone has today.
- **Then a separate module.** CARLOS Rx stands beside legacy Rx, with its own code, addresses, pages and scripts. It looks familiar on purpose. It ships switched off, later becomes the default, and in the end legacy Rx is removed.

![The proposed main page. Each allergy shows its reaction and severity, and the penicillin allergy is marked Severe.](img/main-proposed.webp)

**Ten minutes to read?** Take "What was found" and the pictures in the [plan](plan.md), then the decisions under ["Before the repairs"](plan.md#before-the-repairs).

## What is stored where

| Page | What it holds | State |
| --- | --- | --- |
| [plan.md](plan.md) | Findings, pictures of today and of the proposal, the 16 repairs, the stages, the order of work, the open decisions | Read twice, every number checked against its source, and corrected. Waits for the owner |
| [decisions.md](decisions.md) | What the owner decided, and how contradictions between the reports were settled. It wins over every other page here | Current |
| [features.md](features.md) | 439 features of today's Rx, each with one outcome and a reason | Complete, not approved |
| [defects/](defects/README.md) | 128 ticket drafts, ordered by repair, each with a rule and a test for CARLOS Rx | 119 checked by a second reader. None filed |
| [mockup/](mockup/README.md) | The mockup, its sources and its checks | Works. The known differences from the plan are in [review-remarks.md](review-remarks.md) |
| [review-remarks.md](review-remarks.md) | What the reviewers found and what is not worked in yet | Open |
| [design/data.md](design/data.md) | Stored records, saving, the one new table | Design, not built |
| [design/engine.md](design/engine.md) | Allergy and interaction rules, directions, "current drug", kidney doses, DrugRef | Design, not built. The counts were measured |
| [design/web.md](design/web.md) | Addresses, actions, pages, scripts, content security policy | Design, not built. The policy was tried on a real page |
| [design/paper.md](design/paper.md) | One document for screen, paper and fax; signature; copies | Design, not built |
| [design/exit.md](design/exit.md) | The switch between the pages, the stages, removing legacy Rx | Design, not built. The removal was tried in a private copy |
| [design/tests.md](design/tests.md) | How it is proved: scenarios on both pages, failure tests, clinical tables, trials with prescribers | Design, not built |
| [research/rules-ca.md](research/rules-ca.md) | What Canadian rules ask of a prescription and of a fax, from public pages | Not legal advice |
| [research/accessibility.md](research/accessibility.md) | Accessibility rules for the pages | Research |
| [research/prescribing-safety.md](research/prescribing-safety.md) | What published studies say about warnings and safe prescribing screens | Research |

The design reports, the ticket drafts and the research are working papers. They were written side by side, so read them together with [decisions.md](decisions.md).

Some pages mention private evidence. These are the raw notes, scripts and pictures of the review. They are not published, because nobody has prepared them for publication. Before building starts, ask the maintainers for the parts that save work: the definition of the new table ([data.md](design/data.md), section 6), the lists of files that use legacy Rx ([exit.md](design/exit.md), section 2), the paper template and its check ([paper.md](design/paper.md)), and the first version of the omission check ([tests.md](design/tests.md), section 5). To report a security matter, follow [SECURITY.md](../../SECURITY.md).

## What was done, and what was not

**Who did this.** The reading, trying, writing and all second readings were done by an AI coding assistant, on the owner's behalf. Where these pages say "reviewer", "reader" or "checker", they mean a separate pass of that assistant, not a person. No prescriber, pharmacist, lawyer or other developer has checked anything here yet.

Done:

- The code of Rx, its 169 files and the 69 files elsewhere that use it, was read.
- CARLOS 2026.08 was built and installed from its Debian packages on Ubuntu 26.04, and every Rx screen was used with FAKE patients. The gravest faults were made to happen there.
- The mockup passes its 286 behaviour checks. The accessibility rules find nothing at 1027 x 580, and three small targets on one scene at 1366 x 768.

Not done: see ["What was not checked"](plan.md#what-was-not-checked). The most important points: no prescriber has seen the mockup, no fax was ever sent, British Columbia was only read, and the project's own test suites were not run because no code changed.

## How to resume

1. **Get the answers** under ["Before the repairs"](plan.md#before-the-repairs), first of all the names of one pharmacist and one prescriber who approve the clinical rules. Questions and answers go into the tracking issue [#7479](https://github.com/carlos-emr/carlos/issues/7479). An answer is then written into [decisions.md](decisions.md).
2. **Look at what moved.** The drafts point to lines of commit `32c5f4f151`. After a `git fetch`, this lists every later commit that touched one of those files:

   ```bash
   git log --oneline 32c5f4f151..origin/release/2026.08 -- $(grep -rhoE 'blob/32c5f4f[0-9a-f]*/[^)#? ]+' docs/carlosrx | cut -d/ -f3- | sort -u)
   ```

   Read [#7327](https://github.com/carlos-emr/carlos/pull/7327) (directions reader) and [#7318](https://github.com/carlos-emr/carlos/pull/7318) (new chart) again: the plan depends on both. #7327 got a new reader on 23 December, after these pages were written ([details](decisions.md#changed-since-the-reports-were-written)).
3. **Correct the mockup** with the table in [review-remarks.md](review-remarks.md), take the pictures again, and show it to the owner.
4. **File the drafts** in [defects/](defects/README.md). Search the open issues first, since some may have been reported since. The page explains the order.
5. **Start with step 1 of the [order of work](plan.md#order-of-work):** a home for the shared rules, proposed as the package `io.github.carlos_emr.carlos.medication` ([exit.md, section 2.2](design/exit.md#22-by-need-and-what-replaces-it)), and the test that keeps legacy names out of it ([tests.md, section 3](design/tests.md#3-the-arrow-test)). Then the repairs, one pull request each, repair 6 before repair 4.

To try things on an installed CARLOS, use a machine with Docker that can be thrown away. The packages are built on Ubuntu 26.04; a container of it is enough. Five packages must lie in one folder:

- `carlos-emr` and `carlos-emr-drugref`, built from the release branch as in [section 1 of the install runbook](../ui-tests/deb-install-validation.md#1-build-the-packages). Its first block is only for a release.
- `libmodsecurity3t64` and `libmodsecurity-dev`, built with `debian/build-modsecurity.sh <folder>`. Ubuntu's own version is too old for this branch.
- `carlos-ctl`, fetched with `debian/fetch-carlos-ctl.sh <folder>`.

The project's job [package-smoke.yml](../../.github/workflows/package-smoke.yml) shows how the packages are built and which Ubuntu packages that needs. Then run `CARLOS_DISPOSABLE_HOST=true DEBS_DIR=<folder> scripts/deb-docker-validation.sh up` ([script](../../scripts/deb-docker-validation.sh)). It loads the demo data. Make patients whose names start with FAKE, and **never press a Fax button**: at least one pharmacy in the demo data looks real, with its fax number.

## Rules for whoever continues

- What the owner said stands in [decisions.md](decisions.md). Known defects are not copied, everything is fully tested, and nobody who is used to today's page should get lost.
- No vendor is named here, in tickets or in pull requests. OSCAR 19, the system that CARLOS comes from, is named only where its old behaviour matters.
- FAKE data only.
