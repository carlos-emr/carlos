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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.FormOperation;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.form.engine.store.RecordRef;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The browser tests make their own page data. A fixture says which keys the page gets from the server and which kinds of value each of them
 * can have, for a new and for a saved record. This test compares it with {@link FormPageAssembler}; {@code page-data.js} compares its data
 * with it. So no browser test can pass with data that the server never sends.
 *
 * <p>After a change of the page data write the fixture again with {@code -Dcarlos.nativeForm.writePageData=true}.
 */
@Tag("unit")
class PageDataFixtureUnitTest {
    private static final Path FIXTURE = Path.of("scripts/fixtures/native-form/page-data.json");
    /** The names in these objects come from the package or the chart: every member has the same description. */
    private static final Set<String> NAMED = Set.of("questions", "groups", "reports", "results", "links", "answers.rows", "storedTexts");
    /** What is in these is described by the contract of the package or by the type of a value. */
    private static final Set<String> WHOLE = Set.of("layout", "behaviour", "plots", "messages", "facts", "parameters", "types", "initial", "waiting", "answers.values",
            "answers.rows.*[].values", "draft.set", "draft.rows", "results.*.rows", "chartRefresh[].answer");
    /** A text, a key of a locale or an expression, as the package wrote it. */
    private static final Set<String> WORDING = Set.of("reports.*.title", "reports.*.selections[].label", "reports.*.selections[].when");

    private final FactSource facts = mock(FactSource.class);
    private final OperationCatalogue operations = mock(OperationCatalogue.class);
    private final FormPlan plan = WebFixture.plan();

    @Test
    void shouldNameEveryKeyAndKind_thatAPageGetsFromTheServer() throws Exception {
        var expected = WebFixture.JSON.createObjectNode();
        // The address names no page, no user has chosen one: this is what a page gets when a clinician opens a form from the list.
        expected.set("newRecord", data(null, null, "token").get("record"));
        expected.set("new", kinds(data(null, null, null), data(null, "second", "token"), full(null, null), full(null, "FAKE older")));
        expected.set("saved", kinds(data(bare(), null, null), data(kept(), "second", "token"), full(kept(), null), full(kept(), "FAKE older")));
        String text = WebFixture.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(expected).replace("\r\n", "\n") + "\n";
        if (Boolean.getBoolean("carlos.nativeForm.writePageData")) {
            Files.createDirectories(FIXTURE.getParent());
            Files.writeString(FIXTURE, text);
        }

        assertThat(Files.readString(FIXTURE)).as("scripts/fixtures/native-form/page-data.json against FormPageAssembler").isEqualTo(text);
        assertThat(expected.get("newRecord").get("page").isNull()).as("no page of a new record that nobody has named").isTrue();
        assertThat(expected.get("saved").get("record.page")).isEqualTo(WebFixture.json("['null','string']"));
    }

    private StoredRecord kept() {
        StoredRecord kept = WebFixture.record(new RecordRef("fakeSource", 41), new Answers(Map.of("note", Answer.of("FAKE")), Map.of("items", List.of(new Answers.Row("7", Map.of("itemName", Answer.NULL))))),
                List.of(new StoredRecord.Undisplayed("old_column", null, "kept"), new StoredRecord.Undisplayed("old_day", "Day", "2020-02-31", true, KeptGroup.DETAILS)), true);
        return new StoredRecord(kept.ref(), kept.demographicNo(), kept.author(), kept.created(), kept.edited(), kept.manifest(), kept.origin(), kept.answers(), kept.undisplayed(), kept.fingerprint(),
                kept.latest(), kept.readOnly(), kept.complete(), kept.beginning(), kept.page(), Set.of("size"), kept.revisionOrigin(), Map.of("note", "1/6/2026"));
    }

    /** A row of the original program in a table without columns for its author and its moment. */
    private StoredRecord bare() {
        return new StoredRecord(new RecordRef("fakeSource", 40), WebFixture.PATIENT, null, null, null, null, "oscar19", Answers.EMPTY, List.of(), "f".repeat(64), false, true, null,
                StoredRecord.Beginning.EARLIER_PROGRAM);
    }

    /** As little as a page can have: no entry, nothing from the chart, no draft. */
    private ObjectNode data(StoredRecord record, String page, String token) {
        return assemble(new OpenedForm(plan, null, page, WebFixture.PATIENT, record, Map.of(), Map.of(), List.of(), Set.of(), token, token == null ? "reading" : null,
                Map.of(), Map.of("recent", new OperationResult(OperationResult.State.FAILED, List.of(), "FAKE message")), Set.of(), Map.of(), Map.of(), List.of(),
                List.of(new OpenedForm.Notice("info", "FAKE notice")), null, LocalDate.of(2026, 1, 31), WebFixture.NOW, WebFixture.ZONE, "en"));
    }

    /** Something for every list. */
    private ObjectNode full(StoredRecord record, String notice) {
        var results = Map.of("recent", new OperationResult(OperationResult.State.OK, List.of(Map.of("value", new BigDecimal("1"), "taken", LocalDate.of(2026, 1, 2))), null));
        var draft = new OpenedForm.OfferedDraft(new AnswerPatch(Map.of("note", Answer.NULL), Map.of()), LocalDateTime.of(2026, 1, 30, 9, 5), "second", notice);
        return assemble(new OpenedForm(plan, "visit", "second", WebFixture.PATIENT, record, Map.of("note", Answer.BLANK), Map.of("note", "second"),
                List.of(new OpenedForm.Outdated("size", null), new OpenedForm.Outdated("itemName", "2")), Set.of("size"), "token", null, Map.of("fake.name", "FAKE-Patient"), results, Set.of("task"),
                Map.of("reason", "a"), Map.of("chart", "/casemgmt/forward?x=1", "site", "https://example.org/a?b=1"), List.of(new OpenedForm.ChartChange("note", "Note", "old", "new", Answer.of("new"))),
                List.of(new OpenedForm.Notice("warning", "FAKE notice", "/form/native?form=fake-visit")), draft, LocalDate.of(2026, 1, 31), WebFixture.NOW, WebFixture.ZONE, "en"));
    }

    private ObjectNode assemble(OpenedForm opened) {
        when(facts.type(anyString())).thenAnswer(call -> WebFixture.factType(call.getArgument(0)));
        FormOperation recent = mock(FormOperation.class);
        when(recent.output()).thenReturn(Map.of("value", ValueType.DECIMAL, "taken", ValueType.DATE));
        when(operations.find("fake.recent@1")).thenReturn(Optional.of(recent));
        return new FormPageAssembler(facts, operations).data(opened, "/carlos", "edit");
    }

    /** Path of every key with the kinds of value that it has in these pages; {@code absent} when an object can be without it. */
    private static ObjectNode kinds(ObjectNode... pages) {
        var kinds = new TreeMap<String, TreeSet<String>>();
        var objects = new TreeMap<String, Integer>();
        var seen = new TreeMap<String, Integer>();
        for (ObjectNode page : pages) describe("", page, kinds, objects, seen);
        ObjectNode result = WebFixture.JSON.createObjectNode();
        kinds.forEach((path, found) -> {
            int dot = path.lastIndexOf('.');
            String parent = dot < 0 ? "" : path.substring(0, dot);
            if (!path.endsWith("*") && !path.endsWith("[]") && seen.get(path) < objects.get(parent)) found.add("absent");
            var list = result.putArray(path);
            found.forEach(list::add);
        });
        return result;
    }

    private static void describe(String path, JsonNode node, Map<String, TreeSet<String>> kinds, Map<String, Integer> objects, Map<String, Integer> seen) {
        if (!path.isEmpty()) {
            kinds.computeIfAbsent(path, _ -> new TreeSet<>()).add(WORDING.contains(path) ? "any" : node.getNodeType().name().toLowerCase(Locale.ROOT));
            seen.merge(path, 1, Integer::sum);
        }
        if (WHOLE.contains(path) || WORDING.contains(path)) return;
        if (node.isObject()) {
            objects.merge(path, 1, Integer::sum);
            node.properties().forEach(member -> describe(NAMED.contains(path) ? path + ".*" : path.isEmpty() ? member.getKey() : path + "." + member.getKey(), member.getValue(), kinds, objects, seen));
        } else if (node.isArray()) {
            node.forEach(member -> describe(path + "[]", member, kinds, objects, seen));
        }
    }
}
