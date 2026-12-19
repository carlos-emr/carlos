<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only -->
# Checking a native forms restore

Use this read-only tool alongside a **full site backup**. It has no import or repair mode. Capture a companion on a consistent source snapshot. On an isolated restoration, compare the companion with the restored database. Both commands need JDK 25, the same exploded CARLOS build and the same approved catalogue bytes.

A ledger entry records which installed package produced or was assigned to a particular revision. Replaying a loose XML file assigns a new ID and cannot restore that link. The companion contains patient information, including text, identifiers and revision history. Keep it on encrypted, access-controlled storage with the same retention and disposal rules as the database. Never attach it to a ticket.

## Before capture

1. Stop writes and jobs and record the clinic time zone. Back up all databases, document and attachment storage, XML files, configuration, active and archived packages, and the application build at the same recovery point. Include original OSCAR archives and all mapping and import receipts. Use a consistent physical backup or a maintenance window with the appropriate locks if any table is nontransactional. A transaction alone cannot freeze MyISAM or Aria.
2. Record database versions, engines and server settings, binary log position, application and package digests and the expected number of ledger records. Retain an independent inventory for unpinned history, associated tables and files. Validate the installed packages against the catalogue using the release verifier.
3. Use a dedicated read-only connection with SELECT on the ledger and reviewed native tables. Provide the JDBC address in `CARLOS_RECOVERY_JDBC` and the account through `CARLOS_RECOVERY_USER` and `CARLOS_RECOVERY_PASSWORD` via the local secret manager. Use the MariaDB driver with verified TLS and `connectionTimeZone=UTC`. Do not put credentials on the command line. Set `WEB_INF` to the matching exploded WAR's WEB-INF directory, `CATALOGUE` to the approved file and `CLINIC_ZONE` to the site's IANA zone. The session reads at UTC. The zone argument identifies the site for verification.
4. Use an existing private directory on a POSIX filesystem with hard links. The command refuses to replace an existing destination. Run from the matching CARLOS checkout.

```bash
set -eu
umask 077
tool=(java --class-path "$WEB_INF/classes:$WEB_INF/lib/*" scripts/native-forms-recovery/NativeFormRecovery.java)
"${tool[@]}" capture "$CATALOGUE" "$CLINIC_ZONE" "$PRIVATE_DIR/native.zip"
```

Check the reported counts against the independent inventory. An empty ledger only verifies that there are no receipts. Record the printed SHA-256 in a separate controlled backup record. An unsigned digest alone cannot authenticate a backup.

## Restoring and verifying

Restore the complete site into an isolated environment with outbound clinical integrations disabled. Connect the read-only account to the **restored** database. Keep normal writers stopped. Load `EXPECTED_SHA256` from the independent record and run the same tool.

```bash
"${tool[@]}" verify "$CATALOGUE" "$CLINIC_ZONE" "$PRIVATE_DIR/native.zip" "$EXPECTED_SHA256"
```

Both modes report aggregate counts. A nonzero exit, unknown release, incomplete scan or mismatch blocks acceptance. Investigate in the secured environment, compare the expected digest, catalogue and counts, and reconcile with the original backup. Preserve evidence of any failed verification. Do not recreate a reference file from a failed restore.

* A numbered JSON entry contains the full ledger receipt, including historical release digest, source revision, actor, command and times. Standard row families also include a generated XML copy, its digest and an epoch edit time. Numbered entries avoid collisions during a repeated local hour.
* The 60-workflow qualification catalogue has 55 row workflows and five receipt-only workflows. Rourke with separate flags, BC-AR 2020, BPMH and WCB require independent checks of their physical rows, related data, documents and reports. A receipt-only match certifies only the ledger entry. The separate Rourke 2009 pilot has its own restore procedure.
* Check all source and restored rows, including historical revisions without ledger entries, related notes and flags, attachments, measurements, reference tables, generated reports and billing links. Compare the independent file inventory and hashes. Reopen historical records, append a synthetic revision in an isolated copy, exercise concurrency and verify printing before considering release.
* A companion ZIP is never a clinical XML upload. It cannot infer missing original IDs or rebuild unrecorded history. Older loose XML collapsed null text to empty strings. Recover the distinction from the source database. New files use `Results carlosNulls="1"` and `sqlNull="true"` on null fields. The filename still determines the target patient and timestamp. An ambiguous local time, changed duplicate or unknown physical field must be reconciled before retry.

## Synthetic rehearsal

With a locally available MariaDB 11.8 image, an exported JDK 25 `JAVA_HOME` and a disposable exploded build, run `bash scripts/native-forms-recovery/test.sh "$WEB_INF"`. The container runs without a network interface to other hosts. Its mysql account needs read access to the mounted test source, ledger DDL, JDK and compiled classes and libraries. Use a disposable build directory for restrictive development umasks. The rehearsal includes a daylight-saving overlap, a null and an empty answer, one receipt-only workflow and failures for overwrites, changed zone, digest, answer, parent and missing row.
