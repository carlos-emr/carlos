/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.FormJpa;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The storage classes on a real MariaDB, and separate connections that look at the same rows with SQL of their own.
 *
 * <p>The database has the complete CARLOS schema with all migrations. It is named by the system property {@value #PROPERTY},
 * for example {@code jdbc:mariadb://127.0.0.1:3306/fake_store?user=root}. The tests add FAKE patients and relations and
 * remove them again. Never name a database with real charts.
 */
public final class StoreDatabase implements AutoCloseable {
    public static final String PROPERTY = "native.forms.store.test.url";
    /** What the packages install, the default of the server, and the strictest one. */
    public static final String PACKAGED = "";
    public static final String STRICT = "STRICT_TRANS_TABLES,ERROR_FOR_DIVISION_BY_ZERO,NO_AUTO_CREATE_USER,NO_ENGINE_SUBSTITUTION";
    public static final String TRADITIONAL = "TRADITIONAL";
    public static final int PATIENT = 987_654_301;
    public static final int OTHER_PATIENT = 987_654_302;
    static final String PROVIDER = "999998";
    /** Makes the tables of the forms that only this province has. */
    static final String BRITISH_COLUMBIA = "bc/V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql";
    private static final ObjectMapper JSON = new ObjectMapper();

    final String mode;
    final CarlosDataSource pool = new CarlosDataSource();
    final FormJpa jpa;
    final PlatformTransactionManager manager;
    final TransactionTemplate transaction;
    final FormPersistence persistence;
    final LiveTableLoader tables;
    final SourceInventory inventory;
    final FormLedgerDao ledger;
    final ReleaseDao releases;
    final RevisionDao revisions;
    final MappedStore mapped;
    final GenericStore generic;
    final ContinuedStore continued;
    final RecordDirectoryDao directory;
    final DraftDao drafts;
    final DeliveryDao deliveries;
    private final Connection own;
    private final List<String> created = new ArrayList<>();

    /**
     * Skips the test when {@value #PROPERTY} names no database. A condition on the class would leave a parameterized class out
     * of the report altogether, so nobody would see that it did not run.
     *
     * @param mode {@code sql_mode} of every pooled connection, as the server of an installation would have it
     */
    public StoreDatabase(String mode) {
        this.mode = mode;
        String url = System.getProperty(PROPERTY);
        assumeTrue(url != null && !url.isBlank(), PROPERTY + " names no database");
        pool.setUrl(url);
        pool.setMaxTotal(8);
        pool.setConnectionInitSqls(List.of("SET SESSION sql_mode='" + mode + "'"));
        jpa = new FormJpa(pool);
        manager = jpa.transactions;
        transaction = new TransactionTemplate(manager);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        persistence = new FormPersistence();
        persistence.em = jpa.em;
        tables = new LiveTableLoader(persistence);
        inventory = new SourceInventory(persistence, tables, manager);
        ledger = new FormLedgerDao(persistence, inventory);
        releases = new ReleaseDao(persistence);
        revisions = new RevisionDao(persistence);
        var loader = new MappedRowLoader(persistence, ledger);
        mapped = new MappedStore(persistence, tables, inventory, loader, new MappedRowPersister(persistence, loader), ledger, releases);
        generic = new GenericStore(persistence, tables, inventory, revisions, releases, ledger);
        continued = new ContinuedStore(persistence, inventory, mapped, generic, revisions, ledger);
        directory = new RecordDirectoryDao(persistence, tables, inventory, revisions, releases, ledger);
        drafts = new DraftDao(persistence);
        deliveries = new DeliveryDao(persistence);
        try {
            own = DriverManager.getConnection(url);
        } catch (SQLException failure) {
            throw new IllegalStateException(failure);
        }
        // Rows of earlier releases are stored in the way that a permissive server stored them.
        sql("SET SESSION sql_mode=''");
        clean();
        for (int patient : new int[] {PATIENT, OTHER_PATIENT}) {
            sql("INSERT INTO demographic (demographic_no, last_name, first_name, sex, year_of_birth, month_of_birth, date_of_birth, patient_status, provider_no) "
                    + "VALUES (?, 'FAKE-Store', 'FAKE-Test', 'F', '1980', '01', '01', 'AC', ?)", patient, PROVIDER);
        }
    }

    /** In the order in which the application asks them. */
    public List<FormBackend> backends() {
        return List.of(mapped, generic, continued);
    }

    public SourceInventory inventory() {
        return inventory;
    }

    public RecordDirectory directory() {
        return directory;
    }

    public FormLedger ledger() {
        return ledger;
    }

    public DraftStore drafts() {
        return drafts;
    }

    public DeliveryStore deliveries() {
        return deliveries;
    }

    public PlatformTransactionManager transactions() {
        return manager;
    }

    /** For an operation of a test that writes in the transaction of the save. */
    public DataSource dataSource() {
        return pool;
    }

    /** Rows of this test, also those that a stopped run has left. The engine itself never deletes a revision. */
    private void clean() {
        String patients = " IN (" + PATIENT + "," + OTHER_PATIENT + ")";
        sql("SET SESSION foreign_key_checks=0");
        for (String table : List.of("native_form_answer", "native_form_revision", "native_form_instance", "native_form_draft", "native_form_delivery", "native_form_ledger", "native_form_note", "demographic")) {
            sql("DELETE FROM " + table + " WHERE demographic_no" + patients);
        }
        sql("SET SESSION foreign_key_checks=1");
        sql("DELETE FROM native_form_source WHERE source_key LIKE 'fake%' OR source_key LIKE 'formFake%'");
    }

    /** Runs statements of a script in the test resources. The tables it makes are dropped at the end. */
    public void script(String resource) {
        try (var input = getClass().getResourceAsStream(resource)) {
            String text = new String(input.readAllBytes(), StandardCharsets.UTF_8).replaceAll("(?m)^--.*$", "");
            for (String statement : text.split(";\\s*(\\r?\\n|$)")) if (!statement.isBlank()) table(statement);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** @param create one CREATE TABLE statement for a FAKE relation */
    public void table(String create) {
        var name = java.util.regex.Pattern.compile("CREATE TABLE (?:IF NOT EXISTS )?(formFake\\w*)").matcher(create);
        if (!name.find()) throw new IllegalArgumentException("Not a table of this test");
        sql("DROP TABLE IF EXISTS " + name.group(1));
        sql(create);
        created.add(name.group(1));
        tables.forget();
    }

    /** @param statement changes a relation that the stores may have looked at already */
    public void alter(String statement) {
        sql(statement);
        tables.forget();
    }

    public void grant(String resource) {
        try (var input = getClass().getResourceAsStream(resource)) {
            grant(JSON.readTree(input));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    public void grant(JsonNode inventoryFile) {
        var problems = inventory.apply(inventoryFile, "ON");
        if (!problems.isEmpty()) throw new IllegalStateException(problems.toString());
    }

    /** The text of a migration, from the tree of this test: a file for both provinces, or one like {@code bc/V1__name.sql}. */
    static String migration(String file) throws IOException, URISyntaxException {
        // The narrow test runner starts elsewhere and puts the test resources of the same tree on the class path.
        Path root = Path.of(StoreDatabase.class.getResource("/native-forms/samples/inventory.json").toURI());
        while (!Files.isDirectory(root.resolve("database/mysql/migration"))) root = root.getParent();
        return Files.readString(root.resolve("database/mysql/migration").resolve(file.contains("/") ? file : "common/" + file));
    }

    /** A FAKE copy of a table as a migration first made it, whatever later ones have changed. A strict InnoDB would refuse some of them. */
    void original(String file, String table, String fake) throws IOException, URISyntaxException {
        var create = java.util.regex.Pattern.compile("CREATE TABLE (?:IF NOT EXISTS )?`?" + table + "`?\\s*(\\(.*?\\n\\)[^;]*);", java.util.regex.Pattern.DOTALL).matcher(migration(file));
        if (!create.find()) throw new IllegalArgumentException(file + " does not make " + table);
        sql("SET SESSION innodb_strict_mode = OFF");
        table("CREATE TABLE " + fake + " " + create.group(1));
        sql("ALTER TABLE " + fake + " CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci, ENGINE=InnoDB ROW_FORMAT=DYNAMIC");
        tables.forget();
    }

    /** Runs the statements of a migration under the mode of this test. DELIMITER belongs to the client and not to the server. */
    void migrate(String text) {
        sql("SET SESSION sql_mode = ?", mode);
        try {
            String end = ";";
            var statement = new StringBuilder();
            for (String line : text.lines().toList()) {
                if (line.startsWith("DELIMITER ")) {
                    end = line.substring(10).strip();
                } else if (!statement.isEmpty() || !line.isBlank() && !line.startsWith("--")) {
                    statement.append(line).append('\n');
                    if (!line.endsWith(end)) continue;
                    sql(statement.substring(0, statement.length() - end.length() - 1));
                    statement.setLength(0);
                }
            }
            if (!statement.isEmpty()) throw new IllegalArgumentException("The last statement has no end");
        } finally {
            sql("SET SESSION sql_mode = ''");
        }
    }

    /** One committed transaction of the kind that the caller of the stores uses. */
    <T> T commit(Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }

    /** Saves like the engine does: patient lock, append, ledger row. */
    StoredRecord save(FormBackend backend, FormPlan plan, Revision revision) {
        return commit(() -> {
            ledger.lockPatient(revision.demographicNo());
            var stored = backend.append(plan, revision);
            ledger.write(receipt(plan, revision, stored.ref(), UUID.randomUUID()));
            return stored;
        });
    }

    /** No store writes without a transaction, or in one that does not see what others have saved since it began. */
    void refusesOutsideOfTransaction(FormBackend backend, FormPlan plan, Revision revision) {
        assertThatThrownBy(() -> backend.append(plan, revision)).isExactlyInstanceOf(IllegalStateException.class).hasMessageContaining("transaction");
        var repeatable = new TransactionTemplate(manager);
        repeatable.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        assertThatThrownBy(() -> repeatable.execute(_ -> backend.append(plan, revision))).isExactlyInstanceOf(IllegalStateException.class).hasMessageContaining("READ COMMITTED");
    }

    static FormLedger.Receipt receipt(FormPlan plan, Revision revision, RecordRef result, UUID id) {
        return new FormLedger.Receipt(id, revision.securityNo(), revision.providerNo(), revision.demographicNo(), result, revision.base() == null ? 0 : revision.base().ref().id(),
                plan.id(), plan.edition(), plan.manifest(), "ab".repeat(32));
    }

    static Revision revision(StoredRecord base, Answers answers, Map<String, String> values, LocalDateTime recorded) {
        return new Revision(base == null ? PATIENT : base.demographicNo(), base, answers, AnswerPatch.NONE, values, PROVIDER, 128, null, recorded, "save", false, "en");
    }

    // ---- independent SQL, outside of the classes under test and outside of their connections

    /** Runs a statement and returns the generated identifier or 0. */
    public int sql(String statement, Object... values) {
        try (var prepared = own.prepareStatement(statement, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            for (int i = 0; i < values.length; i++) prepared.setObject(i + 1, values[i]);
            prepared.execute();
            try (var keys = prepared.getGeneratedKeys()) {
                return keys != null && keys.next() ? keys.getInt(1) : 0;
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(statement.lines().findFirst().orElse(""), failure);
        }
    }

    public List<Map<String, String>> rows(String query, Object... values) {
        try (var prepared = own.prepareStatement(query)) {
            for (int i = 0; i < values.length; i++) prepared.setObject(i + 1, values[i]);
            var rows = new ArrayList<Map<String, String>>();
            try (var result = prepared.executeQuery()) {
                while (result.next()) {
                    var row = new LinkedHashMap<String, String>();
                    for (int i = 1; i <= result.getMetaData().getColumnCount(); i++) row.put(result.getMetaData().getColumnLabel(i), result.getString(i));
                    rows.add(row);
                }
            }
            return rows;
        } catch (SQLException failure) {
            throw new IllegalStateException(query, failure);
        }
    }

    public String one(String query, Object... values) {
        return rows(query, values).getFirst().values().iterator().next();
    }

    /** Every column of the matching rows as hexadecimal bytes: characters in the column's own set, moments also as an instant. */
    public List<Map<String, String>> bytes(String table, String condition) {
        var expressions = new ArrayList<String>();
        for (var column : rows("SELECT COLUMN_NAME AS name, DATA_TYPE AS type FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? ORDER BY ORDINAL_POSITION", table)) {
            String name = "`" + column.get("name") + "`";
            expressions.add((switch (column.get("type")) {
                case "float", "double" -> "HEX(CAST(CAST(" + name + " AS DOUBLE) AS CHAR))";
                case "timestamp" -> "CONCAT(" + name + ", ' ', UNIX_TIMESTAMP(" + name + "))";
                default -> "HEX(CAST(" + name + " AS BINARY))";
            }) + " AS " + name);
        }
        return rows("SELECT " + String.join(", ", expressions) + " FROM `" + table + "` WHERE " + condition);
    }

    public Map<String, String> only(String table, String condition) {
        var rows = bytes(table, condition);
        if (rows.size() != 1) throw new IllegalStateException(rows.size() + " rows in " + table);
        return new TreeMap<>(rows.getFirst());
    }

    /** The mode of a pooled connection after everything that has happened to it. */
    String pooledMode() {
        return commit(() -> persistence.sessionMode());
    }

    @Override
    public void close() throws SQLException {
        clean();
        for (String table : created) sql("DROP TABLE IF EXISTS " + table);
        own.close();
        jpa.close();
        pool.close();
    }
}
