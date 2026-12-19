# Form v2 storage proposal

**For review only.** The SQL here runs exclusively in a disposable design test. It is outside the Flyway directories. Existing native forms and all imported OSCAR 19 histories continue to use their original legacy stores, including when users edit or print them. This proposal creates no active routes, changes no labels and adds no configuration step for clinicians. It excludes eForms.

A future pilot can direct **new instances only** to this store when a locally installed, reviewed definition requests it. Changing renderer packages never changes the store of an existing instance. The form definition schema version and the database backend version are independent. A revision contains a complete answer snapshot. A site can add a question or a new edition by publishing a new definition without adding a table or a column.

## Seven tables and their invariants

| Table | Responsibility |
|---|---|
| `form_definition_version` | Identifies one immutable, locally retained release by key, edition, locale, region and release number. Pins its package digest, answer schema, renderer contract and registry reference. A reference is an opaque lookup key. Never load a supplied path or URL. |
| `form_instance` | Stable UUID, patient, original site, optional program, creator and exact definition. Multiple instances per patient are allowed. Lock this row to allocate `last_seq`. Only a non-null `chart_rev` points to published history. `chart_updated_at` changes only on publication. |
| `form_revision` | Immutable, complete snapshot keyed by instance and sequence. Parent identifies source content. Base identifies the published revision the editor saw. A draft can be newer than the visible chart. Operation, actor, provider, site, appointment, locale, attestation and amendment references are explicit. |
| `form_draft` | A private pointer per instance, security ID, provider, acting site and appointment. Composite foreign keys enforce a matching private revision and owner. Read the original base from that revision. |
| `form_request` | Unique security ID plus request UUID, digest of the entire command and reference to the resulting event. The event resolves the exact instance and revision. A null result exists only during the uncommitted reservation. |
| `form_event` | Immutable event per accepted revision. Checks the exact actor and operation against that revision. Independent reads, denials and prints still require the CARLOS audit service. |
| `form_delivery` | Per-event, per-destination delivery state for authorized external effects. Use event ID plus destination as the consumer deduplication key. Claim work transactionally and bound retries. Surface failures to operators without clinical values in logs. |

All v2 relationships are restrictive. There is no cascading delete. Use separate database privileges for append-only tables, column-limited pointer updates and delivery updates. Permit deletion of a draft pointer, never its historical revision. Restrict inserts on `form_revision` to omit the generated `compat_id`. Check it is in 1 through 2,147,483,647 before committing. Reserve capacity and alert before exhaustion. Never recycle identifiers. A numeric compatibility ID is meaningful only with an explicit v2 source. A bare legacy form ID keeps its native meaning.

The installation database defines the patient namespace. Identity references to existing CARLOS tables are resolved and authorized by the service. Recheck authenticated security ID, acting provider, current provider-site membership, chart, facility, program and appointment ownership on every action, including replay and print. Record origin site and acting site separately. Reserve site zero for installations configured for a single site and appointment zero for a validated absence. A patient merge must preserve original attribution and a verified merge trail. Reconcile merged charts through the authorized identity service. Never infer permission from a row, appointment string or package.

## Transaction protocol for a future service

Use a typed Java 25 command and a Spring service with transaction rollback on all exceptions. Keep request validation, authorization, persistence and JSP rendering separate. Use a fixed allowlist of DAO operations. Set UTC and strict SQL mode on every connection.

1. Authorize and validate the command and pinned package. Reserve a request UUID under the authenticated security number before creating an instance. Fingerprint the entire command using deterministic UTF-8 serialization. Include actor, provider, patient, scope, definition digest, target, operation, expected draft and chart, prefill version and exact edits. On duplicate, roll back, reauthorize and read the receipt in a fresh transaction. Return the prior result only if all evidence matches. Retain receipts for the life of the record.
2. Lock the instance and verify the exact patient, source revision, pinned release and the owner's expected draft. Distinct new-record requests require a server-issued first-save identity retained for all retries. An existing owner must explicitly resolve a stale draft. Compare the original published base against the chart using null-safe equality. Reject a stale publication without disturbing the draft.
3. Rebuild from a frozen server prefill or the selected immutable revision. Apply only permitted edits. Reject duplicate or unknown answer keys, invalid dates, invalid units, excessive size or nesting, missing required fields and conflicting transitions. Preserve absent, null, false, blank, entered decimal precision, units and the exact values used in prefills and calculations. Keep document references versioned and authorized. Verify the snapshot digest over the actual UTF-8 bytes stored.
4. Append a revision under the instance lock. Advance `last_seq` using the prior sequence as a condition. Autosave updates only the owner's private pointer. Discard appends a discard record and removes only that pointer. Publication moves the chart pointer and clears only the publishing draft. Amendments, attestations and withdrawals append new revisions with required provenance. Never mutate signed history or allow a withdrawn record to reappear by selecting a prior revision as current.
5. Write the event, receipt and required local effects atomically. Require exactly one affected row for each expected change, verify all references, and reject a missing receipt or audit failure before commit. Return success only after commit. Retry uncertain delivery with the same request ID. Retry printing separately against the committed revision. Independent measurement actions retain their own identity and must never be repeated by a form save.

SQL constrains references, states and snapshot integrity. It cannot enforce every application invariant. The service must reject stale commands, prevent unauthorized edits or duplicate JSON keys, verify release availability and enforce no unbound committed receipts. Check these invariants on restore too. For reporting, build small typed projections only for defined use cases, for example visit date, decimal weight and unit keyed by revision and visit. Rebuild from the pinned snapshot and verify the selected chart revision before use.

## Rollout and recovery gates

1. Inventory live native tables, archives, extensions, child rows, source types, nullable values and consumers by installation. Recover all legacy sources, including fields outside the stock import profile, independently of v2. No data copy, rewrite, dual write or change of identifier accompanies a renderer migration.
2. Before proposing a real common migration, rehearse both fresh installations and upgrades on disposable ON and BC copies. Check the exact MariaDB version, strict mode, enforced constraints, UTC, required privileges, existing names and disk headroom. Provision only new empty tables, in dependency order. MariaDB DDL can implicitly commit. Verify all keys including the final chart foreign key before exposing any writer. Stop on a partial deployment and complete a reviewed forward repair. Never silently skip a name collision.
3. Prove combined history, exact reopening, print, attachments, chart merges, reporting, billing, exports, integrations and backups with storage-qualified references. Test cross-patient and site denial, unrelated drafts, simultaneous saves and retries, failed local effects, unavailable packages and disaster recovery at service and browser levels. Monitor storage volume and autosave growth before a pilot.
4. Back up committed data with the permitted immutable packages, documents, signatures and projection versions. Rehearse a cold restore. Reconcile every revision digest, contiguous sequence, base, parent, pointer, owner, receipt, event and delivery. Check for dangling references explicitly after a logical dump import. Compare historical outputs. Do not enable reads against an unverified substitute definition.
5. Roll back new-instance routing independently of existing instances. Drain saves, reconcile uncertain receipts and deliveries and retain a compatible v2 reader and writer for all records already created. If unavailable, show an explicit access or write error and use the site's downtime procedure. Do not route existing v2 records to legacy tables or roll back the database over new clinical writes.

## Disposable proof

Use Python 3.11+ and a local Linux Docker daemon. Preload the image pinned in `test_proposal.py` and run the test from this directory.

```sh
docker pull mariadb@sha256:2b25eed044d8a905fc485627cd479a424b44561ae5f5a39b63cc3e89edbb20d8
python3 -B test_proposal.py
```

The script has no endpoint or credential arguments. It creates an isolated MariaDB with no network, temporary storage and synthetic data. It checks two competing first-save requests, two owners drafting from one publication, stale predicates, SQL constraints, selected restricted-account privileges, rollback on a mismatched audit event and a seven-table dump and restore. This is a schema experiment. Application integration, real clinical records, actual permission checks, production migration and live routing are outside its evidence.

The verified MariaDB 11.8.10 run committed one of two competing first saves, retained the other author's draft, rejected the stale predicates and produced all 19 expected SQL errors. After the failed event transaction it found four committed revisions and four complete receipts. All seven restored tables matched the original query results byte for byte.
