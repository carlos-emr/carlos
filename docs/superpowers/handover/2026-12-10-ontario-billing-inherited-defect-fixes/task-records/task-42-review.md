### Spec Compliance
- ✅ Spec compliant. All Step 1 tests exist with the brief's names (BillingOnLookupServiceUnitTest diff hunk "shouldSoftDeleteEveryCurrentRow...", "shouldDeleteFavourite_whenMigratedRowHasNullProviderNo", both NotFound tests, the update test, the updated delete test, and the DAO test `shouldFindByName_whenRowHasNullProviderNo`). Service hunks match Step 3: delete (BillingOnLookupService.java ~:730-745) iterates findByName, skips deleted==1, sets deleted and providerNo, merges, returns true only if a row changed; update (~:770-785) skips deleted rows and returns true only if updated; both callers return `KEY_NOT_FOUND`/warning/"search"; `KEY_NOT_DELETED`/`KEY_NOT_UPDATED` removed (grep: no remaining references to the Java constants); `findByNameAndProviderNo` and method-level @Transactional kept; bundle keys msgNotUpdated/msgNotDeleted left in place.
- i18n: msgNotFound added after msgNotDeleted in all five bundles, text matches the brief, non-ASCII as \uXXXX (global rule honoured), no ASCII apostrophe.
- ⚠️ Cannot verify from diff: test runs and `check-i18n-properties.sh` results (report claims; I did not re-run). Report's page-rendering claim (JSP shows `alert-warning` with {0} encoded) was not verified in the diff; the JSP is unchanged.

### Strengths
- Soft-deleted rows are never rewritten or merged (tests assert `never().merge(c)` and C's provider unchanged); NULL provider_no OSCAR 19 rows handled; a stale/repeated delete or an edit of a missing name now yields a visible warning instead of false success.
- `deleted` is a primitive `int` (BillingONFavourite.java:67), so `getDeleted() == 1` cannot NPE.
- DAO `findByName` is parameterized (BillingONFavouriteDaoImpl.java:47-48); no privilege checks changed; no PHI in messages (only the favourite name).
- Dead-code removal is clean; `captureFavouritePersistFields` still has a caller (BillingOnLookupService.java:844).

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None. On the GET/HEAD registration question: `ViewBillingOnFavourite2Action` is not registered in `MutatorActionGetRejectionContractUnitTest`, but this task does not change its GET/POST behaviour (diff does not touch it; the action already refuses non-POST mutations with 405 + Allow at ViewBillingOnFavourite2Action.java:82-94). The global constraint requires registration for "a task that changes an action's GET/POST behaviour", and earlier tasks registered classes they touched (e.g. F8 invoice actions, test :1316-1319). Leaving it unregistered here is acceptable; registration belongs to a task that touches the action (or the whole-branch review should decide whether to add it, with a focused action test).

#### Minor (Nice to Have)
1. BillingOnLookupServiceUnitTest (new tests): `shouldUpdateEveryCurrentRowAndRecordEditor...` asserts `never().merge(c)` but does not `verify(merge(a))`/`merge(b)`; the delete test does. Persisting through merge for the update path is unproven by test (state assertions pass even with no merge, and a missing merge would silently drop the change in production). Add `verify(favouriteDao).merge(a); verify(favouriteDao).merge(b);`.
2. No test that a second delete of an already-deleted name (only row has deleted=1 after first delete) is reported not-found with `msgNotFound` through the full request path; covered in effect by the C-only test, so low value. Also no test for `msgNotFound` rendering/bundle presence beyond the i18n sync script.
3. BillingOnLookupService.java delete path records `request.providerNo()` which `ViewBillingOnFavourite2Action` sets to "" when no logged-in provider number (action ~:120); a blank would overwrite provider_no. Unreachable in practice (privilege check precedes), noted only.
4. Edit not-found result drops the submitted service/dx fields (formFields holds only name), so the user's edit input is not redisplayed; acceptable because the action is "search" and the message tells them to search again.
5. Concurrent delete/edit has no row lock; last writer wins. Pre-existing behaviour, out of scope.

### Assessment
**Task quality:** Approved
**Reasoning:** The change precisely implements F5 with correct soft-delete/NULL-provider/stale-request semantics, visible warnings, complete i18n and meaningful tests; only a small verification gap in the update test remains.
