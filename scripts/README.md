<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->
# Installed browser checks

Use `run-playwright-suite.js` and `playwright-suite.json` to select named checks.
Run installed checks serially against a disposable deployment with the documented
private browser/database credentials and fixture prerequisites.

## Stored document policy coverage

`stored-document-mutations` has two explicit modes:

- `STORED_DOCUMENT_EXPECT_CONTENT_UPDATES=false` (default) requires hidden controls
  for the owned patient-assigned document. It sends all four operations with valid
  CSRF and current source revisions and requires JSON403, `accepted:false`,
  `retryable:false`, and unchanged document bytes/rows/routes. Its coverage output
  identifies **assigned-policy-denial**; this does not prove successful mutations.
- `STORED_DOCUMENT_EXPECT_CONTENT_UPDATES=true` requires the actual application
  `ALLOW_UPDATE_DOCUMENT_CONTENT` property enabled and controls visible. It tests
  real rotations, removal, split, independent-session revision conflicts and
  capacity recovery. Its output identifies **enabled-policy** coverage.

The environment flag declares the expected policy; it never changes application
configuration. A mismatch fails. Full release coverage needs both modes, with the
enabled mode in a separately controlled installation phase and exact restoration
of the original configuration. Preserve each deployment's test identity.

The check owns its synthetic patient, admission, document and routes. Only an
actual dispatched write marks a mutation pending. A lost or unconfirmed write
retains the fixture and its private recovery journal; a failure before dispatch
does not imply an uncertain write. Never clear unrelated signatures, change shared
preferences or delete unowned documents to satisfy these checks.

## Stored document metadata coverage

Run the same named check separately with `STORED_DOCUMENT_METADATA=true` to
exercise metadata rather than content editing. This phase uses a fresh fixture
with an explicit observation date; it does not require enabling assigned-document
content changes and does not replace either content-policy mode above.

It verifies real classification saves from two independent authenticated sessions,
unchanged DOC route identities, metadata acceptance before queue completion,
manual retry of only a refused queue phase, and actual provider unlink. Controlled
500, HTML and dropped responses are injected before forwarding and must preserve
the draft without replay. A real forwarded transport failure retains the fixture.
Only exact accepted JSON plus full database/file proofs advances a fsynced private
receipt and fixture journal. Cleanup preserves these receipts.

Schema preflight runs before patient creation. Document-owned/reference tables
must be transactional. Parent cleanup uses a separate exact lifecycle: the initial
INSERT sets seven JPA-normalized fields empty, then an immutable full-row hash is
retained. After browser closure and child cleanup, one fresh MariaDB connection
locks the parent for writing and all discovered clinical reference tables for
reading with NOWAIT, checks the original hash and zero references, and deletes
only that parent. Only the specifically reviewed `formRourke2009` table under Aria or MyISAM is
permitted as a read-locked reference; other unsupported engines, triggers,
cascades, schema changes or a busy lock refuse cleanup. Clinical tables are never
converted to make a check pass. A lost cleanup acknowledgement retains the private
journal and forbids replay. Generic patient/support-row deletion is not used by
this metadata phase. Cross-user authorization denial additionally requires
suitable independent restricted-account credentials;
the two-session phase uses the configured account and does not claim that coverage.

### Clinical session recovery and growth chart oracles

`npm run test:session-clinical-recovery-playwright` requires an exclusive,
explicitly disposable installed host. It distinguishes saved notes/forms,
acknowledged private drafts and native requests still pending when another
browser context logs out. It verifies actual refusals, heartbeat closure and
same-browser recovery/account isolation. See the
[session inventory](../docs/testing/session-clinical-recovery-inventory.md) for
its request journal, generic 403 feedback contract and exact cleanup prerequisites.

`npm run test:form-growth-clinical-geometry-playwright` requires `EXCLUSIVE=1`
and Poppler. It exercises native Rourke/Growth output for both sexes, fixed birth
dates, irregular/boundary observations and repeated Measurements inputs. An
independent WHO grid/curve oracle verifies coordinates, source multiplicity,
units/age axis and median relationships. See the
[growth inventory](../docs/testing/growth-clinical-geometry-inventory.md) for
reference assets, rendering tolerances and reached qualification status.
