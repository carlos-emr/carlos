# Pre-test boundary for #7882

Trace the local timeline path in release 4fd5efbe2b. CaseManagementView2Action
passes live roles, program and per-chart filters to DefaultNoteService.findNotes.
Before pagination it calls CaseManagementNoteDAO.getRawNoteInfoMapByDemographic,
keeps the newest revision per nonblank UUID (including every unversioned note),
then combines other sources and applies filterNotes1 and selection criteria.
Page bodies, editors, issues and supersession follow. The metadata fetch blocks
that response. Its share of time to visible notes is unknown.

The proposed owner is DefaultNoteService. Retain only immutable newest local
revision tuples (id, observation time, provider, program, reporter role).
Discard UUID and update time after ordering and deduplication. Never retain
notes, ORM entities, permissions or rendered output. Reapply all visibility
and page selection on demand. Bind to node, tenant, site, provider, patient,
effective scope and a transactionally maintained generation. Every edit,
signature, deletion, restore, import, bulk write, merge or unmerge must advance
that generation on all affected charts. Check it against authoritative state
on each use, including after concurrent loads. Recheck access on every open.
Failure means an ordinary authorized load, or refusal if access is unknown.
The TTL alone is insufficient.

ChartOpening.Scans pairs different form panels once within one opening UUID,
session, provider, patient, chart and source list (128 pending, 15 seconds).
It deliberately rechecks rights and links. Do not extend it across openings.

No demonstrated background principal, distinct preparation audit contract or
cross-node generation covers this release path. Production eligibility is
therefore zero for C–E. Only test a hypothetical grant and coherent generation
in an isolated synthetic schema. Keep the normal chart and audit paths untouched.
For B use the versioned English oscarResources bundle that ChartNotesAjax.jsp
reads. Measure priming the JDK cache once, without a second copy.
