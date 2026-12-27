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

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.store.HistorySource.Listing;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Forms that CARLOS took out of its lists before there was an engine. Their records stay out of the chart by a setting that
 * the migration makes and that only the inventory of a site changes.
 */
@Tag("integration")
class SuppressedSourcesIntegrationTest {
    /** Registered in every CARLOS database, only a relation, and nothing at all. */
    private static final String REGISTERED = "formDischargeSummary";
    private static final String RELATION = "formreceptionassessment";
    private static final String ABSENT = "formcounsellorassessment";
    private static final List<String> ALL = List.of(REGISTERED, RELATION, ABSENT);
    private StoreDatabase database;
    private List<Map<String, String>> before;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.STRICT);
        before = settings();
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.sql("DROP TABLE IF EXISTS " + ABSENT);
        database.sql("DELETE FROM encounterForm WHERE form_value LIKE '../form/fake%'");
        database.sql("DELETE FROM native_form_source WHERE source_key LIKE 'formFake%'");
        for (Map<String, String> row : before) {
            database.sql("UPDATE native_form_source SET listed = ?, form_names = ?, label = ?, lastUpdateUser = ? WHERE source_key = ?",
                    row.get("listed"), row.get("form_names"), row.get("label"), row.get("lastUpdateUser"), row.get("source_key"));
        }
        database.close();
    }

    private List<Map<String, String>> settings() {
        return database.rows("SELECT source_key, label, form_names, listed, lastUpdateUser FROM native_form_source ORDER BY source_key");
    }

    private Listing listing(String source) {
        return database.inventory.find(source).orElseThrow().listing();
    }

    /** The last two statements of the migration, as a repeated or repaired run would execute them. */
    private void repeatMigration() throws Exception {
        Path root = Path.of(getClass().getResource("/native-forms/samples/inventory.json").toURI());
        while (!Files.isDirectory(root.resolve("database/mysql/migration"))) root = root.getParent();
        String migration = Files.readString(root.resolve("database/mysql/migration/common/V1.0.59.104__native_form_store.sql"));
        String end = migration.substring(migration.lastIndexOf("DROP PROCEDURE")).replaceAll("(?m)^--.*$", "");
        String[] statements = end.split(";\\s*\\n");
        assertThat(statements).hasSize(3);
        database.sql(statements[1]);
        database.sql(statements[2]);
    }

    private void register(String name, String table) {
        database.sql("INSERT INTO encounterForm (form_name, form_value, form_table, hidden) VALUES (?, ?, ?, 1)", name,
                "../form/fake" + name.replace(" ", "") + table + ".jsp?demographic_no=", table);
    }

    @Test
    void shouldBeSuppressed_afterTheMigration() throws Exception {
        for (String source : ALL) {
            assertThat(listing(source)).as(source).isEqualTo(Listing.SUPPRESSED);
        }
        assertThat(before.stream().filter(row -> !row.get("listed").equals("listed")).map(row -> row.get("source_key"))).containsExactlyInAnyOrderElementsOf(ALL);

        repeatMigration();

        assertThat(settings()).isEqualTo(before);
    }

    /** INSERT IGNORE turns a failed CHECK or a cut text into a warning, so only the stored rows tell whether it worked. */
    @Test
    void shouldStoreBothRowsAsWritten_whateverModeTheServerHas() throws Exception {
        String rows = "SELECT source_key, label, form_names, origin, relations, access_policy, counts, listed, write_mode, high_water_id, next_id, lastUpdateUser "
                + "FROM native_form_source WHERE source_key IN ('%s', '%s') ORDER BY source_key DESC".formatted(RELATION, ABSENT);
        var expected = List.of(suppressed(RELATION, "Reception Assessment"), suppressed(ABSENT, "Counsellor Assessment"));
        assertThat(database.rows(rows)).isEqualTo(expected);
        for (String mode : List.of("", StoreDatabase.STRICT, StoreDatabase.TRADITIONAL)) {
            database.sql("SET SESSION sql_mode='" + mode + "'");
            database.sql("START TRANSACTION");
            try {
                database.sql("DELETE FROM native_form_source WHERE source_key IN (?, ?)", RELATION, ABSENT);
                assertThat(database.rows(rows)).isEmpty();
                repeatMigration();
                assertThat(database.rows(rows)).as(mode).isEqualTo(expected);
            } finally {
                database.sql("ROLLBACK");
            }
        }
    }

    @Test
    void shouldLeaveRowAsItIs_whenTheInventoryHasSetIt() throws Exception {
        String row = "SELECT * FROM native_form_source WHERE source_key = '" + ABSENT + "'";
        database.sql("START TRANSACTION");
        try {
            database.sql("UPDATE native_form_source SET label = 'FAKE label', form_names = '[\"FAKE\"]', origin = 'imported', relations = ?, counts = 'records', "
                    + "listed = 'direct', write_mode = 'frozen', high_water_id = 7, next_id = 9, lastUpdateUser = 'inventory', lastUpdateDate = '2020-01-02 03:04:05' "
                    + "WHERE source_key = ?", "{\"record\":{\"table\":\"formFakeOther\"}}", ABSENT);
            var inventory = database.rows(row);
            assertThat(inventory).hasSize(1);

            repeatMigration();

            assertThat(database.rows(row)).isEqualTo(inventory);
        } finally {
            database.sql("ROLLBACK");
        }
    }

    private static Map<String, String> suppressed(String table, String name) {
        var row = new LinkedHashMap<String, String>();
        row.put("source_key", table);
        row.put("label", name);
        row.put("form_names", "[\"" + name + "\"]");
        row.put("origin", "carlos");
        row.put("relations", "{\"record\":{\"table\":\"" + table
                + "\",\"id\":\"ID\",\"patient\":\"demographic_no\",\"created\":\"formCreated\",\"edited\":\"formEdited\",\"author\":\"provider_no\"}}");
        row.put("access_policy", "{}");
        row.put("counts", "revisions");
        row.put("listed", "suppressed");
        row.put("write_mode", "none");
        row.put("high_water_id", null);
        row.put("next_id", null);
        row.put("lastUpdateUser", "system");
        return row;
    }

    @Test
    void shouldStaySuppressed_whenAnImportAddsTheRelationLater() throws Exception {
        database.sql("CREATE TABLE " + ABSENT + " LIKE " + RELATION);
        register("Counsellor Assessment", ABSENT);
        register("Reception Assessment", RELATION);

        assertThat(database.inventory.apply(null, "ON")).isEmpty();

        assertThat(settings()).isEqualTo(before);
        assertThat(database.directory.usage(database.inventory.find(ABSENT).orElseThrow()).records()).isZero();
    }

    @Test
    void shouldBeListedAgain_whenTheInventorySaysSo() throws Exception {
        JsonNode inventory = new ObjectMapper().readTree("""
                {"sources": [{"key": "%1$s", "label": "FAKE label", "relations": {"record": {"table": "%1$s"}}, "listed": "listed"}]}""".formatted(REGISTERED));

        assertThat(database.inventory.apply(inventory, "ON")).isEmpty();
        repeatMigration();

        assertThat(listing(REGISTERED)).isEqualTo(Listing.LISTED);
        assertThat(listing(RELATION)).isEqualTo(Listing.SUPPRESSED);
        assertThat(database.inventory.siteKeys()).contains(REGISTERED).doesNotContain(RELATION);
    }

    @Test
    void shouldBeListed_whenALaterFormHasOneOfTheNames() throws Exception {
        database.table("CREATE TABLE formFakeLater LIKE " + RELATION);
        register("Discharge Summary", "formFakeLater");

        assertThat(database.inventory.apply(null, "ON")).isEmpty();

        assertThat(listing("formFakeLater")).isEqualTo(Listing.LISTED);
    }

    @Test
    void shouldStayListed_whenTheClinicGaveTheRelationAnotherNameToo() throws Exception {
        database.table("CREATE TABLE formFakeShared LIKE " + RELATION);
        register("Discharge Summary", "formFakeShared");
        register("FAKE own name", "formFakeShared");
        database.inventory.apply(null, "ON");

        repeatMigration();

        assertThat(listing("formFakeShared")).isEqualTo(Listing.LISTED);
    }
}
