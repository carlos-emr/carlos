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
import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.spec.JsonSchema;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.hibernate.query.sql.internal.ParameterParser;
import org.hibernate.query.sql.internal.ParameterRecognizerImpl;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Names of relations and columns cannot be bound, so they are the one part of a statement that is text. A package cannot name
 * a relation at all. The columns that it cites pass three gates: the schema, the live relation, and the quoting.
 */
@Tag("unit")
class HostileNamesUnitTest {
    private static final String HOSTILE = "area` = 1 WHERE 1 = 1; DROP TABLE demographic; -- ";
    /** Everything that a package can name, on relations that have it all. */
    private static final Map<String, String> CITED = Map.of("formFakeShapes", "ID demographic_no provider_no formCreated formEdited measured_on shape_size outline edge_sum area remark layout_version locked page_name",
            "formFakeShapeMarks", "shape_id form_class field_name val", "formFakeShapeCells", "shape_id page_no row_no col_no content cell_id cell_order cell_author cell_edited");
    @TempDir
    private Path directory;

    @Test
    void shouldRetainOnlyKnownParsingModesAndKeepPlaceholders() {
        String statement = "UPDATE formFakeShapes SET remark = ? WHERE ID = ?";
        String mode = "ANSI_QUOTES,NO_ZERO_DATE,IGNORE_SPACE,ANSI_QUOTES,NO_BACKSLASH_ESCAPES,UNKNOWN";
        assertThat(FormPersistence.strictMutation(statement, mode)).isEqualTo(
                "SET STATEMENT sql_mode='STRICT_ALL_TABLES,ALLOW_INVALID_DATES,NO_BACKSLASH_ESCAPES,ANSI_QUOTES,IGNORE_SPACE' FOR " + statement);
    }

    // ---- the schema

    /** One place for each {@code column} of the schema. {@code H} is the hostile name. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {"/source|'H'", "/record/id|'H'", "/record/patient|'H'", "/record/author/column|'H'", "/record/created/column|'H'",
            "/record/edited/column|'H'", "/record/page|{'column':'H','codes':{'map':'1'}}", "/record/readOnlyWhen|{'column':'H','not':[]}", "/children/marks/owner|'H'",
            "/children/marks/patient|'H'", "/children/marks/match|{'H':1}", "/children/cells/key/0|'H'", "/children/cells/value|'H'", "/children/cells/id|'H'", "/children/cells/order|'H'",
            "/children/cells/author|'H'", "/children/cells/edited|'H'", "/fields/area/column|'H'", "/columns|{'H':{'set':'create','value':'2'}}", "/retained/0/column|'H'"})
    void shouldRefusePackage_forHostileName(String place, String value) {
        SamplePackage.of("shape-map").set("storage", place, value.replace("H", HOSTILE)).write(directory);
        assertRefused(place);
    }

    @Test
    void shouldRefusePackage_forHostileNameOfList() {
        FakePlans.listSample().set("storage", "/children/list/column", "'" + HOSTILE + "'").write(directory);
        assertRefused("/children/list/column");
    }

    /** Relations are named by the site alone. A package has no place for one, not even for a harmless one. */
    @ParameterizedTest
    @ValueSource(strings = {"/table", "/record/table", "/children/cells/table", "/fields/area/table"})
    void shouldRefusePackage_thatNamesRelation(String place) {
        SamplePackage.of("shape-map").set("storage", place, "'formFakeShapes'").write(directory);
        assertRefused(place);
    }

    /** A column may begin with digits, as some of the earliest relations have it, but it is never a number alone. */
    @ParameterizedTest
    @ValueSource(strings = {"12", "1 OR 1=1", "1`; --", "12-1", "0x41;", "123456789a", "1.e5", "1e5+1", "é1", "1é", "", " area", "area ", "area\\n"})
    void shouldRefusePackage_forNameThatIsNoColumn(String name) {
        SamplePackage.of("shape-map").set("storage", "/fields/area/column", "'" + name + "'").write(directory);
        assertRefused(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2nd_visit", "1e5", "0x41", "12345678a", "1_"})
    void shouldQuoteName_thatBeginsWithDigits(String name) throws Exception {
        SamplePackage.of("shape-map").set("storage", "/fields/area/column", "'" + name + "'").write(directory);
        FormPlan plan = SamplePackage.compiler().compile(directory);

        assertThat(resolve(plan, null, name).answers().get("area").column().quoted()).isEqualTo('`' + name + '`');
        assertThat(catchThrowableOfType(StorageMismatch.class, () -> resolve(plan, null)).reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING);
    }

    private void assertRefused(String place) {
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
        assertThat(refusal).as(place).isNotNull();
        assertThat(refusal.code()).isEqualTo(SpecException.Code.SCHEMA);
        assertThat(refusal.file()).isEqualTo("assets/storage.json");
    }

    @ParameterizedTest
    @ValueSource(strings = {"table", "id", "patient", "owner", "created", "edited", "author", "match"})
    void shouldRefuseInventory_forHostileName(String property) {
        var inventory = FakePlans.source("fakeShapes", "formFakeShapes", "append");
        assertThatNoException().isThrownBy(() -> JsonSchema.of("inventory").check(inventory, "inventory.json"));
        var relation = (com.fasterxml.jackson.databind.node.ObjectNode) inventory.at("/sources/0/relations/record");
        if (property.equals("match")) relation.putObject(property).put(HOSTILE, 1);
        else relation.put(property, HOSTILE);
        assertThatThrownBy(() -> JsonSchema.of("inventory").check(inventory, "inventory.json")).isInstanceOf(SpecException.class);
    }

    // ---- the live relation

    /** Every cited name is looked up, so that a statement can only have names that the database itself has given. */
    @Test
    void shouldRefuseLayout_forEachCitedColumnThatIsMissing() throws Exception {
        SamplePackage.of("shape-map").set("storage", "/record/readOnlyWhen", "{'column':'locked','not':[]}").set("storage", "/record/page", "{'column':'page_name','codes':{'map':'1'}}")
                .set("storage", "/children/cells/id", "'cell_id'").set("storage", "/children/cells/order", "'cell_order'").set("storage", "/children/cells/author", "'cell_author'")
                .set("storage", "/children/cells/edited", "'cell_edited'").write(directory);
        FormPlan plan = SamplePackage.compiler().compile(directory);
        assertThatNoException().isThrownBy(() -> resolve(plan, null));
        CITED.forEach((relation, columns) -> {
            for (String column : columns.split(" ")) {
                var mismatch = catchThrowableOfType(StorageMismatch.class, () -> resolve(plan, relation + '.' + column));
                assertThat(mismatch).as(relation + '.' + column).isNotNull().hasMessageContaining(column);
                assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING);
            }
        });
    }

    /** The schema is not the only gate: a plan that never passed it fails as well. */
    @Test
    void shouldRefuseLayout_forHostileNameWithoutSchema() {
        FormPlan plan = SamplePackage.plan("shape-map");
        var storage = plan.storage();
        var fields = new LinkedHashMap<>(storage.fields());
        fields.put("area", new Storage.Field("area", HOSTILE, null, List.of(), Storage.Codec.TEXT, null, null, null, null, null, false, Set.of(), false));
        FormPlan changed = FakePlans.with(plan, plan.manifest(), List.copyOf(plan.questions().values()),
                new Storage(storage.backend(), storage.source(), storage.record(), storage.children(), fields, storage.columns(), storage.retained(), storage.xmlArchive()));
        assertThat(catchThrowableOfType(StorageMismatch.class, () -> resolve(changed, null)).reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING);
    }

    /**
     * @param missing relation and column that the database does not have
     * @param more further columns of the record
     */
    private static MappedLayout resolve(FormPlan plan, String missing, String... more) throws StorageMismatch {
        var tables = mock(LiveTableLoader.class);
        when(tables.find(anyString())).thenReturn(Optional.empty());
        CITED.forEach((relation, names) -> {
            var columns = new LinkedHashMap<String, Column>();
            for (String name : names.split(" ")) if (!(relation + '.' + name).equals(missing)) columns.put(name, column(name));
            if (relation.equals("formFakeShapes")) for (String name : more) columns.put(name, column(name));
            when(tables.find(relation)).thenReturn(Optional.of(new LiveTable(relation, true, columns)));
        });
        var relations = Map.of("record", new HistorySource.Relation("formFakeShapes", "ID", "demographic_no", null, "formCreated", "formEdited", "provider_no", Map.of()),
                "marks", new HistorySource.Relation("formFakeShapeMarks", null, null, "shape_id", null, null, null, Map.of("form_class", "FakeShapes")),
                "cells", new HistorySource.Relation("formFakeShapeCells", null, null, "shape_id", null, null, null, Map.of()));
        return MappedLayout.resolve(plan, new HistorySource("fakeShapes", "FAKE", Set.of(), null, relations, false, new HistorySource.Access(List.of(), Set.of(), false),
                HistorySource.Listing.LISTED, HistorySource.Write.APPEND, 0), tables);
    }

    private static Column column(String name) {
        String type = switch (name) {
            case "ID", "demographic_no", "shape_id", "page_no", "row_no", "col_no", "cell_id", "cell_order" -> "int";
            case "outline", "val" -> "tinyint";
            case "formCreated", "measured_on" -> "date";
            case "formEdited", "cell_edited" -> "datetime";
            default -> "varchar";
        };
        boolean isText = type.equals("varchar");
        return new Column(name, type, false, true, null, name.equals("ID") || name.equals("cell_id"), false, isText ? "utf8mb4" : null, isText ? 255 : 0, isText ? 1020 : 0, 10, 0);
    }

    // ---- the quoting

    @Test
    void shouldStayOneName_whenItHoldsBackticks() {
        var parser = new ParameterRecognizerImpl();
        ParameterParser.parse(column("a`b``; -- ").quoted() + " = ?", parser, false);
        assertThat(parser.getAdjustedSqlString()).isEqualTo("`a``b````; -- ` = ?");
        assertThat(parser.getParameterList()).hasSize(1);
        assertThat(new LiveTable("t`; DROP TABLE x", true, Map.of()).quoted()).isEqualTo("`t``; DROP TABLE x`");
    }
}
