<!-- Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later -->
# Checking that a backup kept the patient forms

`StoredForms.java` compares the stored patient forms of a restored database with those of the original. It reads, and never changes anything. It covers all `native_form_*` tables and every table that `native_form_source` or a receipt names, with all rows, also those of earlier programs.

It is not a backup. Documents, measurements, preventions, bills and other parts of the chart that forms refer to need their own check.

## Before the backup

1. Stop CARLOS, so that no form is saved between this check and the backup. Some old form tables are not transactional.
2. Choose a private directory on a file system with hard links. The file holds record numbers and digests of patient data, so keep and destroy it by the same rules as the database.
3. Name the database in the environment, never on the command line. An account that may only read is enough. Use verified TLS when the database is on another computer.

```bash
export CARLOS_CHECK_JDBC CARLOS_CHECK_USER CARLOS_CHECK_PASSWORD
java -cp "$MARIADB_DRIVER_JAR" scripts/native-forms-check/StoredForms.java record America/Toronto "$PRIVATE_DIRECTORY/forms.txt"
```

It needs JDK 25 and the MariaDB driver from `WEB-INF/lib`. Write down the SHA-256 that it prints, and keep it apart from the file. The time zone is that of the clinic, because the times of the forms are stored in it.

First it checks that nothing is torn apart: each receipt has its record, each revision its patient, its release, the revision before it and a snapshot with the right digest, and nothing was written to a source after it was frozen. When something is wrong, it says so and writes no file. An existing file is never replaced.

## After the restore

Restore into an isolated system and, before CARLOS starts there, compare:

```bash
java -cp "$MARIADB_DRIVER_JAR" scripts/native-forms-check/StoredForms.java compare America/Toronto "$PRIVATE_DIRECTORY/forms.txt" "$SHA256"
```

It names each table with rows that are missing, changed or added, and up to five record numbers. An answer that was never given and one that was left empty count as different. The result is 0 when everything is the same, 1 when something differs or could not be checked, and 2 for a wrong command.

`StoredFormsCheckIntegrationTest` tests it on a disposable MariaDB.
