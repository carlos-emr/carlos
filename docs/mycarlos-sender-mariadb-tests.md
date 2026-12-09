# The two myCarlos sender tests that need a real MariaDB

`PortalMyCarlosDeliveryMariaIntegrationTest` and `PortalMyCarlosDeliverySyncMariaIntegrationTest`
cover the sender outbox, its leases and the status feed on a real database. **No build runs them.**
Both are skipped unless `-Dmycarlos.sender.test.credentials` names a credentials file, so a green
build says nothing about them. Run them when you change the sender outbox, the delivery sync or the
`mycarlos_*` tables.

## What you need

- A disposable MariaDB configured like the CI DAO tier (`innodb_page_size=32768`, empty `sql_mode`).
  Never a development or clinic database: the tests write and delete rows.
- An account on it that can create the schema.
- The `mariadb` command-line client, Python 3 and the pinned Flyway.

## Steps

From the repository root, with `HOST`, `PORT`, `USER` and `FIXTURE_DB_PASSWORD` set for that server:

1. Create the schema. The tests assert this name and refuse any other.

   ```bash
   MYSQL_PWD="$FIXTURE_DB_PASSWORD" mariadb --protocol=TCP -h "$HOST" -P "$PORT" -u "$USER" \
     -e 'CREATE DATABASE a1_send_delete_runtime_20261026 CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci'
   ```

2. Migrate it.

   ```bash
   FLYWAY_PASSWORD="$FIXTURE_DB_PASSWORD" flyway \
     -url="jdbc:mariadb://$HOST:$PORT/a1_send_delete_runtime_20261026" -user="$USER" \
     -locations=filesystem:database/mysql/migration/common,filesystem:database/mysql/migration/on \
     -baselineOnMigrate=true migrate
   ```

3. Seed it and write the credentials file (it holds the password, so keep it under `target/`).

   ```bash
   mkdir -p target
   python3 src/test/resources/patientportal/mycarlos-sender-maria-fixture.py \
     --host "$HOST" --port "$PORT" --user "$USER" \
     --schema a1_send_delete_runtime_20261026 --out target/mycarlos-sender-credentials.json
   ```

   If Maven reaches the database by another address (from a container, say), add
   `--jdbc-url jdbc:mariadb://<that address>/a1_send_delete_runtime_20261026`.

4. Run the two classes **one at a time, in this order** (they share the seeded rows), and check that
   **no test was skipped**.

   ```bash
   for class in PortalMyCarlosDeliveryMariaIntegrationTest PortalMyCarlosDeliverySyncMariaIntegrationTest; do
     mvn test -Dtest="$class" -Dtest.forkCount=1 \
       -Dmycarlos.sender.test.credentials="$PWD/target/mycarlos-sender-credentials.json"
   done
   ```

   `mvn clean` removes `target/`, so write the file after any clean and do not add `clean` to this
   command.

The seed is for one run of each class on a freshly migrated schema. The script refuses a schema that
already holds a patient binding; to run again, start from a new one.

## The device approval test

`PortalMyCarlosDeviceApprovalDatabaseIntegrationTest` is different: without a property it runs on
H2. Its MariaDB mode is described in its own class comment.
