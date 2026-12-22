/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PROVIDER;
import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Six FAKE records of a real form that OSCAR 19 stored only in part, in the real relations of both provinces.
 *
 * <p>The sample package has the fields of these rows with invented wording. {@value #PACKAGE} can name the directory of the
 * published package of the form instead. What is expected comes from the rows and from the plain storage.json, not from the
 * compiled plan.
 */
@Tag("integration")
@EnabledIfSystemProperty(named = StoreDatabase.PROPERTY, matches = ".+")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class PartlyStoredRecordsIntegrationTest {
    static final String PACKAGE = "native.forms.store.test.package";
    private static final String KEY = "formBCAR2020";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 9, 8, 7);
    /** Page and field of a cell. */
    private record Place(String page, String field) { }

    @Parameter
    String mode;
    private StoreDatabase database;
    private FormPlan plan;
    private JsonNode fields;
    /** Stored cells of each record, by the number that OSCAR 19 gave it. */
    private final Map<String, Map<Place, String>> stored = new TreeMap<>();
    private final Map<String, Integer> records = new HashMap<>();

    @BeforeEach
    void open() throws Exception {
        String published = System.getProperty(PACKAGE);
        Path directory = published == null ? SamplePackage.directory("partly-stored") : Path.of(published);
        plan = SamplePackage.compiler().compile(directory);
        fields = new ObjectMapper().readTree(directory.resolve("assets/storage.json").toFile()).get("fields");
        database = new StoreDatabase(mode);
        database.sql("CREATE TEMPORARY TABLE kept_source AS SELECT * FROM native_form_source WHERE source_key = ?", KEY);
        database.sql("DELETE FROM native_form_source WHERE source_key = ?", KEY);
        remove();
        database.grant(SamplePackage.parse("""
                {'format':1,'sources':[{'key':'formBCAR2020','label':'BC-AR 2020','names':['BC-AR 2020'],'write':'append','relations':{
                 'record':{'table':'formBCAR2020','id':'id','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'short':{'table':'formBCAR2020Data'},'long':{'table':'formBCAR2020Text'}}}]}"""));
        fill();
    }

    @AfterEach
    void close() throws Exception {
        remove();
        database.sql("DELETE FROM native_form_source WHERE source_key = ?", KEY);
        database.sql("INSERT INTO native_form_source SELECT * FROM kept_source");
        database.close();
    }

    private void remove() {
        for (String child : List.of("formBCAR2020Data", "formBCAR2020Text")) {
            database.sql("DELETE FROM " + child + " WHERE form_id IN (SELECT id FROM formBCAR2020 WHERE demographic_no = ?)", PATIENT);
        }
        database.sql("DELETE FROM formBCAR2020 WHERE demographic_no = ?", PATIENT);
    }

    private void fill() throws Exception {
        List<String> lines;
        try (var input = getClass().getResourceAsStream("/native-forms/store/bc-ar-2020-partly-stored.tsv")) {
            lines = new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().filter(line -> !line.startsWith("#")).toList();
        }
        for (String line : lines) {
            String[] cell = line.split("\t", -1);
            if (cell[0].equals(KEY)) {
                records.put(cell[1], database.sql("INSERT INTO formBCAR2020 (demographic_no, provider_no, formCreated, formEdited) VALUES (?, ?, ?, ?)", PATIENT, PROVIDER, cell[2], cell[3]));
                stored.put(cell[1], new LinkedHashMap<>());
            } else {
                database.sql("INSERT INTO " + cell[0] + " (form_id, provider_no, page_no, field, val, field_edited) VALUES (?, ?, ?, ?, ?, ?)", records.get(cell[1]), PROVIDER, cell[2], cell[3], cell[4], cell[5]);
                stored.get(cell[1]).put(new Place(cell[2], cell[3]), cell[4]);
            }
        }
        assertThat(stored.values()).extracting(Map::size).containsExactly(50, 50, 50, 64, 78, 81);
    }

    private StoredRecord read(int id) {
        return database.commit(() -> database.mapped.read(plan, PATIENT, new RecordRef(KEY, id))).orElseThrow();
    }

    /** What the clinician must see for each stored cell, by question. */
    private Map<String, String> expected(Map<Place, String> cells) {
        var expected = new HashMap<String, String>();
        fields.properties().forEach(field -> {
            String raw = cells.get(new Place(field.getValue().at("/key/0").asText(), field.getValue().at("/key/1").asText()));
            if (raw == null) return;
            expected.put(field.getKey(), switch (field.getValue().path("codec").asText("text")) {
                case "flagText" -> raw.equals("X") ? "true" : raw;
                case "dateText" -> LocalDate.parse(raw, DateTimeFormatter.ofPattern("dd/MM/yyyy")).toString();
                default -> raw;
            });
        });
        return expected;
    }

    /** Every cell of a record with all columns, except the number of the record. */
    private List<String> cells(int id) {
        var cells = new ArrayList<String>();
        for (String child : List.of("formBCAR2020Data", "formBCAR2020Text")) {
            database.rows("SELECT CONCAT_WS('|', '" + child + "', page_no, field, HEX(val), provider_no, UNIX_TIMESTAMP(field_edited)) AS cell FROM " + child + " WHERE form_id = ? ORDER BY page_no, BINARY field", id)
                    .forEach(row -> cells.add(row.get("cell")));
        }
        return cells;
    }

    @Test
    void shouldShowStoredCells_andNothingForTheMissingOnes() {
        stored.forEach((name, cells) -> {
            var record = read(records.get(name));
            var expected = expected(cells);

            assertThat(expected).as("every cell of record %s has a question", name).hasSameSizeAs(cells);
            var shown = new HashMap<String, String>();
            record.answers().values().forEach((linkId, answer) -> shown.put(linkId, answer.text()));
            assertThat(shown).as("record %s", name).isEqualTo(expected);
            assertThat(record.answers().rows()).isEmpty();
            assertThat(record.undisplayed()).isEmpty();
        });
    }

    @Test
    void shouldChangeOneCell_whenOneAnswerIsEdited() {
        records.forEach((name, id) -> {
            var original = cells(id);
            var head = database.only(KEY, "id = " + id);
            var base = read(id);
            var answers = new HashMap<>(base.answers().values());
            answers.put("t_occupation", Answer.of("FAKE other work"));

            var saved = save(base, answers);

            assertThat(saved.answers().values()).isEqualTo(answers);
            assertThat(read(saved.ref().id())).isEqualTo(saved);
            var changed = cells(saved.ref().id());
            assertThat(changed).hasSameSizeAs(original);
            assertThat(changed.stream().filter(cell -> !original.contains(cell)).toList()).singleElement().asString()
                    .startsWith("formBCAR2020Data|1|t_occupation|" + hex("FAKE other work") + "|" + PROVIDER + "|");
            assertThat(original.stream().filter(cell -> !changed.contains(cell)).toList()).singleElement().asString().startsWith("formBCAR2020Data|1|t_occupation|");
            assertThat(cells(id)).isEqualTo(original);
            assertThat(database.only(KEY, "id = " + id)).isEqualTo(head);
        });
    }

    @Test
    void shouldAddOneCell_whenMissingAnswerIsRecorded() {
        // Records 2 and 3 have no cell of the pages that failed.
        for (String name : List.of("2", "3")) {
            int id = records.get(name);
            assertThat(stored.get(name).keySet()).extracting(Place::page).containsOnly("0", "1");
            for (String page : List.of("2", "3")) {
                var original = cells(id);
                var base = read(id);
                var question = plan.questions().values().stream().filter(each -> each.type() == Type.STRING && each.maxLength() != 1
                        && fields.at("/" + each.linkId() + "/key/0").asText().equals(page) && !fields.get(each.linkId()).has("codec")).findFirst().orElseThrow();
                String field = fields.at("/" + question.linkId() + "/key/1").asText();
                assertThat(base.answers().values()).doesNotContainKey(question.linkId());
                var answers = new HashMap<>(base.answers().values());
                answers.put(question.linkId(), Answer.of("7"));

                var saved = save(base, answers);

                var changed = cells(saved.ref().id());
                assertThat(changed).hasSize(original.size() + 1).containsAll(original);
                assertThat(changed.stream().filter(cell -> !original.contains(cell)).toList()).singleElement().asString().startsWith("formBCAR2020Data|" + page + "|" + field + "|37|");
                assertThat(read(saved.ref().id()).answers().values()).isEqualTo(answers);
            }
        }
    }

    private StoredRecord save(StoredRecord base, Map<String, Answer> answers) {
        return database.save(database.mapped, plan, StoreDatabase.revision(base, new Answers(answers, base.answers().rows()), Map.of(), NOW));
    }

    private static String hex(String text) {
        return java.util.HexFormat.of().withUpperCase().formatHex(text.getBytes(StandardCharsets.UTF_8));
    }
}
