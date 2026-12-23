# CARLOS Rx: what is decided

Part of the paused [CARLOS Rx proposal](README.md), 23 December 2026. Order of authority: the owner's decisions, then the settled answers below, then the [plan](plan.md), then the six [design reports](README.md#what-is-stored-where). Where a report says something else, this page wins; where this page says nothing, the plan counts. The open questions are in the [plan](plan.md#decisions-for-the-owner) and [at the end of this page](#still-open-for-the-build). The lists "For the owner" in the reports are older.

`J` = `src/main/java/io/github/carlos_emr/carlos`, `W` = `src/main/webapp/WEB-INF/jsp`, read at `32c5f4f151`.

## Decided by the owner

1. The new prescribing pages are a separate module, "CARLOS Rx" / `carlosrx`: proper MVC, modern Spring, Struts and HTML, scripts moved out of the pages and hashed for the content security policy, entirely separate from legacy Rx. Later it becomes the default, then legacy Rx is removed.
2. It stays close enough to today's page that people who are used to it find their way.
3. New files are AGPL-3.0-or-later where the licence allows it. Existing work that is reused becomes GPL-3.0-or-later.
4. The project's own Bootstrap 5.3.8 and Font Awesome Free 6.7.2.
5. Known defects get a ticket and are not copied.
6. Everything is fully tested, without errors, omissions, breaking changes or silent faults.
7. Useless and dead features go, or move out of sight.
8. The target of the work is `release/2026.08`. Whether that also holds for the new module, although new features normally go to `develop`, is decision 2 of the plan.
9. No vendor is named in tickets or on GitHub.
10. **Reprint and Fax again work without the right to prescribe, for now.** Represcribe stays with people who may prescribe. This is wider than today, where Reprint needs `_rx` write, and a fax `_rx` write and `_fax` write.
    - Printing an earlier prescription again: `_rx` read and access to this patient.
    - Faxing again a prescription that was faxed before (delivered or failed): `_rx` read, `_demographic` read, `_fax` write.
    - First print and first fax of a new prescription, signing, notes, changes to the patient's own pharmacies, stop, delete, renew: as before, `_rx` write or update.
    - A copy keeps the prescriber's stored signature and the original date. It never signs or stamps again. An unsigned one prints with an empty line and cannot be faxed by a helper.
    - The paper and the log name the person who made the copy. The prescriber stays the prescriber.
    - The same questions about a stopped drug and about a second fax.
    - One rule in one place, so it can be narrowed later. "For now" means: it is on the list of decisions to look at again (decision 13 of the plan).
    - Of the shipped roles, only doctor, locum and psychiatrist have `_rx` at all, and only doctor of these has `_fax`. A clinic gives a nurse or a receptionist `_rx` read (and `_fax` write) for this to be of use.

## Settled between the design reports

The six reports were written side by side and disagreed on these points.

| # | Point | Settled |
| --- | --- | --- |
| 1 | Rights for a copy and a second fax (`web` and `paper` ask for `_rx` write) | The owner's rule 10. One policy class answers every such question. The PDF of a prescription that was never given out needs `_rx` write; once given out, `_rx` read, and it always carries the copy words, because the PDF viewer has a print button of its own |
| 2 | A stopped drug on a copy: left out (`paper`) or asked (owner) | Ask, then print as it was given out, marked as stopped |
| 3 | Script policy: `'self'` (`paper`, `tests`) or hashes only (`web`, owner) | Hashes only |
| 4 | Legacy `calcEndDate` stays (`engine`) or changes (`data`, `exit`, plan) | Both writers change in one release, after every reader can show an empty end date. Order: repair 6 (the one rule and its readers), then repair 4 (the writers) |
| 5 | Drug code stored for a generic: empty (`data`) or kept (`engine`) | Kept in the first version, because three readers need it. The page and the paper show the stored name, never the name behind the code |
| 6 | Shared code moves out first (`data`, `engine`) or repairs first (`exit`) | Repairs first. They need only the shared package and the test that keeps legacy names out of it. Moving the text functions waits for #7327 |
| 7 | `RxProviderData` and `RxSatelliteClinicAddress` go with legacy (`paper`) or move (`exit`) | They move. Five places outside Rx use the first (consultation letter, billing review, prescription service, consultation form, lab form 10) |
| 8 | Settings: which are obeyed | See the next section |
| 9 | 38 addresses (`web`), 63 calls (`tests`), no address for the clinic's setting | The setting belongs to an existing administration page, like the layout of the new chart (`J/admin/web/EchartDisplaySettings2Action.java`). The list of calls is made from the real addresses when they exist |
| 10 | Tests pin the page by a personal choice (`tests`) or by the clinic (`exit`) | By the clinic, because `only` overrules a person |
| 11 | "Saved rows never change", and an address that changes the drug form of a saved drug | The change stays possible. A copy prints the text that was given out (`prescription.textView`), not the new form |
| 12 | Right for the clinic's pharmacy list | `_rx.editPharmacy`. For the patient's own list: `_rx` write |
| 13 | Approved differences "without wildcards", compared line by line | A rule for a column or for one fact on the paper, approved once, with its reason. No pattern over several columns |
| 14 | Stored signature off in Ontario, and an unsigned prescription cannot be faxed | No conflict: the prescriber draws a signature for each one. A copy uses the picture stored with that prescription |
| 15 | First words of an audit line | `page=carlosrx` first, then the words legacy uses, so both can be searched |
| 16 | The new table is needed (`data`) or best avoided (`tests`) | Needed. Without it a reason against a warning and "could not be checked" are lost. It gets its row in the reporting grants |
| 17 | Kidney table hidden (`engine`) or shown (plan) | Shown with its age, matched by ingredient, until a pharmacist approves another source |
| 18 | "Both charts use the same links" (`web`, `exit`) | Wrong. The new chart has no link into Rx or Allergies at all. Two links are added, and all 17 ask the resolver |

## Settings that legacy Rx reads

| Setting | CARLOS Rx |
| --- | --- |
| `RX_FOOTER`, `RXFAX`, `DEFAULT_FAX_COVERPAGE_COMMENT`, `showRxHin`, `showRxBandNumber`, `FIRST_NATIONS_MODULE`, `clinicSatellite*`, `rx_fax_enabled`, `rx_signature_enabled`, `rx_paste_asterisk`, `rx_strict_med_term`, `rx.delete_drug.hide`, `rx.profile_legend.hide`, `AUTOCOMPLETE_RX_INSTRUCTIONS`, `odb_formulary_file`, `drugref_url`, `RENAL_DOSING_DS` | Obeyed |
| `rx.disable_allergy_warnings` | Obeyed only when it says exactly `true`. The reading sits in the shared rule, so legacy reads it the same way. Every card then says that the check is off |
| `rx.default_instruction`, `rx_show_highest_allergy_warning`, `rx_enhance` (it reloads the window behind Rx) | The owner or the clinics decide first ([feature table](features.md)) |
| `rx.policy` (list of unsafe abbreviations) | Read. The card names the abbreviation, and administrators get a setting for it ([feature table](features.md)) |
| `rx_select_long_term_when_repeat`, `allergies.*`, `drugref_route` | Not read. Repeats leave Long Term alone; the allergy search always looks everywhere |
| `RX_ALLERGY_CHECKING` | Only the older editor reads it. It goes with it |
| `FORMS_PROMOTEXT`, `RX_INTERACTION_LOCAL_DRUGREF_REGIONAL_IDENTIFIER`, `drug_allergy_interaction_warnings`, `ONTARIO_MD_INCOMINGREQUESTOR` (its use in Rx) | Dead today |
| Personal: `rx_page_size`, `rx_default_quantity`, `rx_show_patient_dob`, `rx_profile_view`, `rx_show_qr_code`, interaction level | Read directly from the preference, never from a session value that a legacy request left behind |

## Both pages at the same time

| Danger | Guard |
| --- | --- |
| The server runs on UTC. Legacy refuses the evening save; a page that simply takes the server's day would store and print tomorrow's date | The page sends its own day. If it differs from the clinic's day, nothing is saved and the page says so. The administrator gets a warning. Test at 23:30 clinic time |
| Legacy fills `date_printed` at every save | CARLOS Rx cannot know whether such a prescription ever left. It treats it as given out and marks the copy, as legacy does today |
| A drug waits on legacy and is stopped or renewed on CARLOS Rx | Every write of the new module goes through the shared statements that raise `row_version` (`J/commn/dao/DrugDaoImpl.java:136`, `J/managers/RxSourceVersionValidator.java:48, 72, 104`). Legacy then refuses its outdated copy |
| The same drug is written new on both pages | Legacy has no such check. Both pages must hear the refresh message; the new page compares the list again before it saves |
| `off` does not switch the shared rules off | Each repair in which legacy starts to call a shared rule has a release note of its own |
| A check that worked when the card was filled and is not available at save time | Counts as a new warning: nothing is written, the page says so |
| A new sign-in drops the chart that was open | A stop or a note without a chart asks which program it belongs to, or is refused |
| The site on the paper comes from the booked visit (`ViewStoreApptInSession2Action`, `W/rx/ViewScript2.jsp:205-259`) | CARLOS Rx chooses the same site first and shows it before printing |
| Links to the province's drug history and formulary need objects of the legacy page (`share/javascript/dhdr/dhdr-rx-links.js:50, 92, 155`) | A small version of its own |

## Changed since the reports were written

| What | Read at | Now | What it means |
| --- | --- | --- | --- |
| `release/2026.08` | `32c5f4f151` | `e0f959f4a4`, 23 December | Two later commits. They touch no file that these pages cite |
| #7327, directions reader | `bcadd18507`, 22 December | `e4bf12587f`, 23 December, and still moving | A new reader and a merge of the release branch. It merges cleanly again. The 40,388 pinned directions that [tests.md](design/tests.md) wants to reuse are gone from it; an answer key is to replace them. Every statement about #7327 on these pages is about the earlier version |
| #7318, new chart | `6d80ecfdd9` | the same | It does not merge cleanly |

## What may come after the preview

Timeline, favourite groups, copying a colleague's favourites, editing the clinic's pharmacy list, more than one QR code. The page names each and leads to today's page. All must exist before a clinic can make CARLOS Rx its default.

Never built: reordering arrows, a two-way count of unsaved entries (the switch link warns once), a usage page, a "why did you go back" question, a cache of products.

## Small questions that are closed

- `archiveIfActive` raises `row_version`: yes (`DrugDaoImpl.java:136`).
- Which default quantity does Rx read: `rx_default_quantity` (`J/prescript/pageUtil/RxWriteScript2Action.java:746`). The older pop-up writes `rxDefaultQuantityProperty`, which Rx never reads.
- `RX_PREFERENCE_KEYS` (`J/commn/model/SystemPreferences.java:38-43`): only `rx_show_highest_allergy_warning` is read; no page sets any of them.
- Class names such as `PrintRequest` in the reports must end in a role of `docs/architecture/layer-names.md`; the resolver, services, validators and view models already do.

## Still open for the build

- Which program a note without a chart goes to.
- The PDF frame on an iPad and in Firefox.
- The class names behind the export's use of `RxUtil` (`OmpO09Builder`).
- A missing college number or title on the paper. The proposal: the preview says so and the page still prints.
- The package of the allergy and interaction rules. `engine` puts them into `carlosrx.clinical`. Repairs 1 and 2 need them before the module exists, and point 6 above says that the repairs need only the shared package.
- Bootstrap's own script. [web.md](design/web.md) 5 does without it and uses the browser's `<dialog>`. The [plan](plan.md#carlos-rx-as-a-separate-module) says that panels, dialogs and menus work under the strict policy; that was tried with the script. The project's Bootstrap styles are used either way. With the script there are 19 hashes instead of 18.
- The size of a fax. [paper.md](design/paper.md) 7 proposes Letter for every fax. The [feature table](features.md), the draft [output-16](defects/output-16.md) and the mockup keep the chosen size.
- A test of rule 10 of the owner. None of the 64 scenarios in [tests.md](design/tests.md) 4 makes a copy or a second fax as a person who may not prescribe. Today's page cannot do that, so it belongs to the module's own tests, not to the comparison.
- Questions that only the reports ask. What `off` does to CARLOS Rx pages that are still open ([exit.md](design/exit.md) 12; the plan describes the proposal). Whether the print servlet counts as legacy ([exit.md](design/exit.md) 12; treated so). Which right "Save and print" needs ([web.md](design/web.md) 13). Whether every printed PDF is kept ([paper.md](design/paper.md) 8; proposal: no). Whether "printed" means really printed ([data.md](design/data.md) 8; the plan writes it that way). Class lists, and row 4 of the status rule ([engine.md](design/engine.md) 14; pharmacist and prescriber). Points 2 to 5 for the build server ([tests.md](design/tests.md) 8).
