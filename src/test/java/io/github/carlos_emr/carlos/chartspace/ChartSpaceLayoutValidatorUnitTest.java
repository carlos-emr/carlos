/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link ChartSpaceLayoutValidator} (#4349): the only way a submitted or stored
 * layout becomes a {@link ChartSpaceLayout}.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpaceLayoutValidator")
class ChartSpaceLayoutValidatorUnitTest {

    private final ChartSpaceLayoutValidator validator = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(),
            List.of(ChartSpaceTestBlocks.widgetType("latestResult", false), ChartSpaceTestBlocks.widgetType("ocean", true)));

    private ChartSpaceLayout parse(String json) {
        return validator.parse(json).orElseThrow();
    }

    private static List<String> placed(ChartSpaceLayout layout) {
        return Stream.of(layout.top(), layout.left(), layout.right()).flatMap(List::stream).toList();
    }

    @Test
    @DisplayName("should round-trip the provider guide's photo layout with its selected header and positions")
    void shouldRoundTripGuideLayout_withHeaderAndPositions() {
        var layouts = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(), List.of(new PhotoWidgetType(
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class))));
        String example = """
                {
                  "version": 2,
                  "preset": "familyPractice",
                  "top": ["medicalHistory", "concerns"],
                  "left": ["labs", "documents"],
                  "right": ["w1", "allergies"],
                  "widgets": {
                    "w1": { "type": "photos", "title": "Photo", "settings": {} }
                  },
                  "boxes": {
                    "labs": { "mode": "always", "rows": 6, "color": "#874e95", "bold": true }
                  },
                  "sizes": { "left": 24, "right": 22, "topRows": 10, "topColumns": 2 },
                  "header": [
                    ["name", "age", "dob", "editLayout", "spacer", "search", "legacyChart"],
                    ["layoutName", "phone", "city"]
                  ]
                }
                """;
        var saved = layouts.parseSubmitted(example).orElseThrow();
        assertThat(saved.widgets().get("w1").type()).isEqualTo("photos");
        assertThat(saved.right()).startsWith("w1", "allergies");
        assertThat(saved.header().getLast()).containsExactly("layoutName", "phone", "city");
        assertThat(layouts.parseSubmitted(ChartSpaceLayoutValidator.toJson(saved))).contains(saved);
    }

    @Nested
    @DisplayName("refusing a document")
    class Refusing {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {" ", "{", "[]", "\"text\"", "{\"left\":[]}", "{\"version\":1,\"left\":[]}",
                "{\"version\":\"2\"}", "{\"version\":2.0}", "{\"version\":3}"})
        @DisplayName("should refuse no text, bad JSON, a non-object and any version but the current one")
        void shouldRefuse_forUnreadableOrOtherVersion(String json) {
            assertThat(validator.parse(json)).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"{\"version\":2,\"version\":3}", "{\"version\":3,\"version\":2}",
                "{\"version\":2,\"boxes\":{\"allergies\":{\"rows\":3,\"rows\":9}}}",
                "{\"version\":2} trailing words", "{\"version\":2}{\"version\":2}", "{\"version\":2}]"})
        @DisplayName("should refuse a name given twice, or text after the layout, rather than guess which was meant")
        void shouldRefuse_whenAmbiguous(String json) {
            assertThat(validator.parse(json)).isEmpty();
        }

        @Test
        @DisplayName("should refuse a document longer than the limit before parsing it")
        void shouldRefuse_whenTooLong() {
            String padding = " ".repeat(ChartSpaceLayoutValidator.MAX_JSON_LENGTH);
            assertThat(validator.parse("{\"version\":2}" + padding)).isEmpty();
        }
    }

    @Nested
    @DisplayName("regions")
    class Regions {

        @Test
        @DisplayName("should drop unknown and repeated ids, the first of top, left and right winning")
        void shouldDropUnknownAndRepeatedIds_firstRegionWins() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"top\":[\"labs\",\"bogus\"],"
                    + "\"left\":[\"labs\",\"ticklers\",7,null],\"right\":[\"ticklers\",\"<img>\",\"allergies\"]}");

            assertThat(layout.top()).containsExactly("labs");
            assertThat(layout.left()).containsExactly("ticklers");
            assertThat(layout.right()).startsWith("allergies");
        }

        @Test
        @DisplayName("should keep at most twelve boxes above the notes and move the rest to the start of the right column")
        void shouldCapTop_andMoveOverflowRight() {
            List<String> ids = ChartSpaceTestBlocks.BUILT.stream().filter(id -> !id.equals("allergies")).limit(14).toList();
            String top = String.join("\",\"", ids);
            ChartSpaceLayout layout = parse("{\"version\":2,\"top\":[\"" + top + "\"],\"right\":[\"allergies\"]}");

            assertThat(ChartSpaceLayoutValidator.TOP_MAX).isEqualTo(12);
            assertThat(layout.top()).containsExactlyElementsOf(ids.subList(0, 12));
            assertThat(layout.right()).startsWith(ids.get(12), ids.get(13), "allergies");
        }

        @Test
        @DisplayName("should put every block the layout leaves out at the end of the right column, in More boxes")
        void shouldTuckUnplacedBlocks_atEndOfRight() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"left\":[\"labs\"]}");

            assertThat(placed(layout)).containsExactlyInAnyOrderElementsOf(ChartSpaceTestBlocks.BUILT);
            assertThat(layout.right()).doesNotContain("labs");
            layout.right().forEach(id -> assertThat(layout.box(id).mode()).as(id).isEqualTo(ChartSpaceBoxMode.TUCK));
            assertThat(layout.box("labs")).isEqualTo(ChartSpaceBoxSettings.DEFAULT);
        }

        @Test
        @DisplayName("should ignore regions that are not arrays and fields it does not know")
        void shouldIgnoreBadRegions_withUnknownFields() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"top\":\"labs\",\"left\":{},\"hidden\":[\"labs\"],\"css\":\"x\"}");

            assertThat(layout.top()).isEmpty();
            assertThat(layout.left()).isEmpty();
            assertThat(placed(layout)).containsExactlyInAnyOrderElementsOf(ChartSpaceTestBlocks.BUILT);
        }

        @Test
        @DisplayName("should keep the preset a layout started from, or Family practice when unknown")
        void shouldKeepKnownPreset_orDefault() {
            assertThat(parse("{\"version\":2,\"preset\":\"eyeCare\"}").preset()).isEqualTo("eyeCare");
            assertThat(parse("{\"version\":2,\"preset\":\"../x\"}").preset()).isEqualTo("familyPractice");
            assertThat(parse("{\"version\":2}").preset()).isEqualTo("familyPractice");
        }
    }

    @Nested
    @DisplayName("box settings")
    class Boxes {

        @Test
        @DisplayName("should keep valid settings, lower-casing the colour")
        void shouldKeepSettings_whenValid() {
            ChartSpaceBoxSettings labs = parse("{\"version\":2,\"left\":[\"labs\"],\"boxes\":{\"labs\":"
                    + "{\"mode\":\"always\",\"rows\":12,\"color\":\"#A0509C\",\"text\":\"lg\",\"bold\":true}}}").box("labs");

            assertThat(labs).isEqualTo(new ChartSpaceBoxSettings(ChartSpaceBoxMode.ALWAYS, 12, "#a0509c", "lg", true));
        }

        @Test
        @DisplayName("should keep rows 0 as no limit, and store it")
        void shouldKeepNoLimitRows_whenZero() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"left\":[\"labs\"],\"boxes\":{\"labs\":{\"rows\":0}}}");

            assertThat(layout.box("labs").rows()).isEqualTo(ChartSpaceLayoutValidator.ROWS_NO_LIMIT);
            assertThat(ChartSpaceLayoutValidator.toJson(layout)).contains("\"labs\":{\"mode\":\"auto\",\"rows\":0}");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"mode\":\"hidden\"}", "{\"mode\":1}", "{\"rows\":-1}", "{\"rows\":31}", "{\"rows\":2.5}",
                "{\"rows\":\"8\"}", "{\"color\":\"red\"}", "{\"color\":\"#abc\"}",
                "{\"color\":\"#abcdef;background:url(x)\"}", "{\"text\":\"md\"}", "{\"text\":\"huge\"}",
                "{\"bold\":\"true\"}", "{\"bold\":false}", "\"tuck\"", "[]"})
        @DisplayName("should fall back to the default for any value outside the lists")
        void shouldFallBackToDefault_forValuesOutsideTheLists(String settings) {
            ChartSpaceLayout layout = parse("{\"version\":2,\"left\":[\"labs\"],\"boxes\":{\"labs\":" + settings + "}}");

            assertThat(layout.box("labs")).isEqualTo(ChartSpaceBoxSettings.DEFAULT);
            assertThat(layout.boxes()).doesNotContainKey("labs");
        }

        @Test
        @DisplayName("should keep settings only for boxes the layout places")
        void shouldDropSettings_forUnplacedOrUnknownBoxes() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"left\":[\"labs\"],\"boxes\":{\"bogus\":{\"rows\":5},"
                    + "\"labs\":{\"rows\":5}}}");

            assertThat(layout.boxes()).doesNotContainKey("bogus");
            assertThat(layout.box("labs").rows()).isEqualTo(5);
        }

        @Test
        @DisplayName("should write only what differs from the defaults")
        void shouldWriteSettings_onlyWhenChanged() {
            String json = ChartSpaceLayoutValidator.toJson(parse(
                    "{\"version\":2,\"left\":[\"labs\",\"forms\"],\"boxes\":{\"labs\":{\"rows\":5},\"forms\":{\"mode\":\"auto\"}}}"));

            assertThat(json).contains("\"labs\":{\"mode\":\"auto\",\"rows\":5}").doesNotContain("\"forms\":{")
                    .doesNotContain("null");
        }
    }

    @Nested
    @DisplayName("widgets")
    class Widgets {

        @Test
        @DisplayName("should keep a widget of a registered type with accepted settings, placed like a box")
        void shouldKeepWidget_whenValid() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\",\"allergies\"],\"widgets\":{\"w1\":"
                    + "{\"type\":\"latestResult\",\"title\":\"Last Holter\",\"settings\":{\"code\":\"HOLT\",\"x\":1}}}}");

            assertThat(layout.right()).startsWith("w1", "allergies");
            assertThat(layout.widgets()).containsOnlyKeys("w1");
            assertThat(layout.widgets().get("w1")).isEqualTo(new ChartSpaceWidget("latestResult", "Last Holter",
                    java.util.Map.of("code", "HOLT")));
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "\"w1\":{\"type\":\"nope\",\"settings\":{\"code\":\"ECG\"}}",
                "\"w1\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"DROP TABLE\"}}",
                "\"w1\":{\"type\":\"latestResult\"}",
                "\"labs\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}",
                "\"w0\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}",
                "\"w1x\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}",
                "\"w1\":\"latestResult\""})
        @DisplayName("should drop a widget with an unknown type, refused settings or a bad id, and its box")
        void shouldDropWidget_whenInvalid(String widget) {
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\",\"w0\",\"w1x\"],\"widgets\":{" + widget + "}}");

            assertThat(layout.widgets()).isEmpty();
            assertThat(placed(layout)).containsExactlyInAnyOrderElementsOf(ChartSpaceTestBlocks.BUILT);
        }

        @Test
        @DisplayName("should keep only the first widget of a one-per-layout type")
        void shouldKeepFirstOnly_ofOnePerLayoutType() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"ocean\",\"settings\":{\"code\":\"ECG\"}},"
                    + "\"w2\":{\"type\":\"ocean\",\"settings\":{\"code\":\"ECG\"}}}}");

            assertThat(layout.widgets()).containsOnlyKeys("w1");
            assertThat(layout.right()).doesNotContain("w2");
        }

        @Test
        @DisplayName("should remove invisible characters from a title, but those a script or emoji needs")
        void shouldRemoveInvisibleCharacters_fromTitle() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    // a right-to-left override, a zero-width space, a byte-order mark, a line
                    // separator and a lone half of a surrogate pair
                    + "\"w1\":{\"type\":\"latestResult\",\"title\":\"Holter\\u202E1\\u200B2\\uFEFF\\u2028ECG\\uD800\",\"settings\":{\"code\":\"HOLT\"}},"
                    + "\"w2\":{\"type\":\"latestResult\",\"title\":\"Heart \\u2764\\u200D\\uD83E\\uDE79\",\"settings\":{\"code\":\"ECG\"}}}}");

            assertThat(layout.widgets().get("w1").title()).isEqualTo("Holter12 ECG");
            assertThat(layout.widgets().get("w2").title()).as("an emoji sequence joined by ZWJ")
                    .isEqualTo("Heart \u2764\u200D\uD83E\uDE79");
        }

        @Test
        @DisplayName("should keep a title as plain text: control characters and runs of spaces collapsed, length capped")
        void shouldCleanTitle_toPlainCappedText() {
            String long_ = "x".repeat(ChartSpaceLayoutValidator.MAX_TITLE_LENGTH + 10);
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\",\"w2\"],\"widgets\":{"
                    + "\"w1\":{\"type\":\"latestResult\",\"title\":\"  Last\\u0000\\n  <b>Holter</b> \",\"settings\":{\"code\":\"HOLT\"}},"
                    + "\"w2\":{\"type\":\"latestResult\",\"title\":\"" + long_ + "\",\"settings\":{\"code\":\"ECG\"}}}}");

            // Markup is kept as text: the page renders titles with textContent, never as HTML.
            assertThat(layout.widgets().get("w1").title()).isEqualTo("Last <b>Holter</b>");
            assertThat(layout.widgets().get("w2").title()).hasSize(ChartSpaceLayoutValidator.MAX_TITLE_LENGTH);
        }

        @ParameterizedTest
        @ValueSource(strings = {"\"\"", "\"   \"", "7", "null"})
        @DisplayName("should use the type's own title when none is given")
        void shouldUseDefaultTitle_whenNoneGiven(String title) {
            ChartSpaceLayout layout = parse("{\"version\":2,\"right\":[\"w1\"],\"widgets\":{\"w1\":"
                    + "{\"type\":\"latestResult\",\"title\":" + title + ",\"settings\":{\"code\":\"ECG\"}}}}");

            assertThat(layout.widgets().get("w1").title()).isEqualTo("Latest ECG");
        }

        @Test
        @DisplayName("should keep at most the maximum number of widgets")
        void shouldCapWidgets_atTheLimit() {
            StringBuilder widgets = new StringBuilder();
            for (int i = 1; i <= ChartSpaceLayoutValidator.MAX_WIDGETS + 5; i++) {
                widgets.append(i == 1 ? "" : ",").append("\"w").append(i)
                        .append("\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}");
            }

            assertThat(parse("{\"version\":2,\"widgets\":{" + widgets + "}}").widgets())
                    .hasSize(ChartSpaceLayoutValidator.MAX_WIDGETS);
        }

        @Test
        @DisplayName("should tuck a widget that no region places")
        void shouldTuckWidget_whenUnplaced() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"widgets\":{\"w3\":"
                    + "{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}}}");

            assertThat(layout.right()).contains("w3");
            assertThat(layout.box("w3").mode()).isEqualTo(ChartSpaceBoxMode.TUCK);
        }
    }

    @Nested
    @DisplayName("page sizes")
    class Sizes {

        @Test
        @DisplayName("should keep column widths, the height above the notes and boxes side by side within range")
        void shouldKeepSizes_whenInRange() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"sizes\":{\"left\":25,\"right\":30,\"topRows\":18,\"topColumns\":3}}");

            assertThat(layout.sizes()).isEqualTo(new ChartSpacePageSizes(25, 30, 18, 3));
        }

        @Test
        @DisplayName("should keep a side column switched off only by false, and store nothing for on")
        void shouldKeepColumnOff_onlyWhenFalse() {
            assertThat(parse("{\"version\":2,\"sizes\":{\"leftColumn\":false,\"rightColumn\":true}}").sizes())
                    .isEqualTo(new ChartSpacePageSizes(null, null, null, null, false, null));
            assertThat(parse("{\"version\":2,\"sizes\":{\"leftColumn\":\"false\",\"rightColumn\":0}}").sizes().isDefault())
                    .as("only a JSON false switches a column off").isTrue();
        }

        @Test
        @DisplayName("should use the preset's size for a value out of range or not a whole number")
        void shouldDropSizes_whenOutOfRange() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"sizes\":{\"left\":9,\"right\":41,\"topRows\":2.5,\"topColumns\":5}}");

            assertThat(layout.sizes()).isEqualTo(ChartSpacePageSizes.DEFAULT);
            assertThat(ChartSpaceLayoutValidator.toJson(layout)).contains("\"sizes\":{}");
        }

        @Test
        @DisplayName("should keep a height of no rows above the notes, and refuse a negative one")
        void shouldKeepZeroTopRows_butNotNegative() {
            assertThat(parse("{\"version\":2,\"sizes\":{\"topRows\":0}}").sizes().topRows()).isZero();
            assertThat(parse("{\"version\":2,\"sizes\":{\"topRows\":-1}}").sizes().topRows()).isNull();
        }

        @Test
        @DisplayName("should narrow the right column so the notes keep thirty percent")
        void shouldNarrowRight_whenColumnsLeaveNotesTooLittle() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"sizes\":{\"left\":40,\"right\":40}}");

            assertThat(layout.sizes().left()).isEqualTo(40);
            assertThat(layout.sizes().right()).isEqualTo(30);
        }

        @Test
        @DisplayName("should use the preset's sizes for a layout stored before sizes existed")
        void shouldUseDefaults_whenSizesMissing() {
            assertThat(parse("{\"version\":2}").sizes()).isEqualTo(ChartSpacePageSizes.DEFAULT);
            assertThat(parse("{\"version\":2,\"sizes\":[30]}").sizes()).isEqualTo(ChartSpacePageSizes.DEFAULT);
        }
    }

    @Nested
    @DisplayName("header rows")
    class Header {

        @Test
        @DisplayName("should give a layout without a header the default one, with every required item")
        void shouldUseDefaultHeader_whenMissing() {
            assertThat(parse("{\"version\":2}").header()).isEqualTo(ChartSpaceHeaderItem.DEFAULT_ROWS);
            assertThat(ChartSpaceHeaderItem.DEFAULT_ROWS.get(0)).contains("name", "dob", "editLayout");
        }

        @Test
        @DisplayName("should keep known items once, a spacer once per row, and at most three rows")
        void shouldCleanHeaderRows_forDuplicatesAndExtraRows() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"header\":[[\"name\",\"bogus\",\"name\",\"spacer\",\"spacer\","
                    + "\"search\",7],[\"spacer\"],[\"hin\",\"editLayout\",\"dob\",\"spacer\"],[\"city\"],[\"email\"]]}");

            assertThat(layout.header()).containsExactly(List.of("name", "spacer", "search"),
                    List.of("hin", "editLayout", "dob", "spacer"), List.of("city"));
        }

        @Test
        @DisplayName("should put the required items back where a stored layout is without them")
        void shouldRestoreRequiredItems_whenStoredWithout() {
            assertThat(parse("{\"version\":2,\"header\":[[\"name\"],[\"city\"]]}").header())
                    .containsExactly(List.of("name", "dob", "editLayout"), List.of("city"));
            assertThat(parse("{\"version\":2,\"header\":[[\"search\"],[\"name\",\"age\",\"city\"]]}").header())
                    .as("the date of birth after the name and age, wherever they are")
                    .containsExactly(List.of("search", "editLayout"), List.of("name", "age", "dob", "city"));
            assertThat(parse("{\"version\":2,\"header\":[[\"city\",\"editLayout\"]]}").header())
                    .as("the name at the start of the first row")
                    .containsExactly(List.of("name", "dob", "city", "editLayout"));
        }

        @Test
        @DisplayName("should refuse to save a header without a required item, and accept one that moved them")
        void shouldRefuseSave_whenRequiredItemRemoved() {
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":[[\"name\",\"dob\",\"search\"]]}"))
                    .as("without Edit layout").isEmpty();
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":[[\"dob\",\"editLayout\"]]}"))
                    .as("without the name").isEmpty();
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":[[\"name\",\"editLayout\"]]}"))
                    .as("without the date of birth").isEmpty();
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":[[\"name\"],[\"city\",\"dob\",\"editLayout\"]]}"))
                    .get().extracting(ChartSpaceLayout::header)
                    .isEqualTo(List.of(List.of("name"), List.of("city", "dob", "editLayout")));
            assertThat(validator.parseSubmitted("{\"version\":2}")).as("an older page: the default header").isPresent();
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":null}")).as("no header, the default").isPresent();
            assertThat(validator.parseSubmitted("{\"version\":2,\"header\":\"x\"}")).isEmpty();
        }
    }

    @Nested
    @DisplayName("round trip and widget types")
    class RoundTrip {

        @Test
        @DisplayName("should read back exactly what it wrote")
        void shouldReadBack_whatItWrote() {
            ChartSpaceLayout layout = parse("{\"version\":2,\"preset\":\"eyeCare\",\"top\":[\"forms\"],\"left\":[\"labs\"],"
                    + "\"right\":[\"w1\",\"allergies\"],\"boxes\":{\"labs\":{\"mode\":\"off\",\"color\":\"#123456\"}},"
                    + "\"widgets\":{\"w1\":{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}}}");

            assertThat(parse(ChartSpaceLayoutValidator.toJson(layout))).isEqualTo(layout);
        }

        @Test
        void shouldKeepKnownBoxesButRejectLossySave_whenSettingsHaveNewFields() {
            String layout = """
                    {"version":2,"widgets":{"w1":{"type":"latestResult","settings":{"code":"ECG","units":"future"}}}}
                    """;
            assertThat(parse(layout).widgets()).containsKey("w1");
            assertThat(validator.parseSubmitted(layout)).isEmpty();
            assertThat(validator.parseSubmitted(layout.replace(",\"units\":\"future\"", ""))).isPresent();
            assertThat(validator.parseSubmitted("{\"version\":2,\"widgets\":[]}")).isEmpty();
        }

        @Test
        void shouldKeepSecondValidSingleton_whenFirstHasInvalidSettings() {
            String layout = """
                    {"version":2,"widgets":{"w1":{"type":"ocean"},"w2":{"type":"ocean","settings":{"code":"ECG"}}}}
                    """;
            assertThat(parse(layout).widgets()).containsOnlyKeys("w2");
            assertThat(validator.parseSubmitted(layout)).isEmpty();
        }

        @Test
        @DisplayName("should refuse a saved layout whose stored form would not fit its column")
        void shouldRefuseSave_whenStoredFormWouldNotFit() {
            // A widget type that keeps a free-text setting, so the layout's size is the test's to choose.
            ChartSpaceWidgetType bulky = org.mockito.Mockito.mock(ChartSpaceWidgetType.class);
            org.mockito.Mockito.when(bulky.typeId()).thenReturn("bulky");
            org.mockito.Mockito.when(bulky.cleanSettings(org.mockito.ArgumentMatchers.any())).thenAnswer(call ->
                    Optional.of(Map.<String, Object>of("text", ((JsonNode) call.getArgument(0)).get("text").textValue())));
            org.mockito.Mockito.when(bulky.defaultTitle(org.mockito.ArgumentMatchers.any())).thenReturn("Bulky");
            ChartSpaceLayoutValidator sized = new ChartSpaceLayoutValidator(ChartSpaceTestBlocks.resolver(), List.of(bulky));
            String layout = "{\"version\":2,\"right\":[\"w1\"],\"widgets\":{\"w1\":{\"type\":\"bulky\",\"settings\":{\"text\":\"%s\"}}}}";

            assertThat(sized.parseSubmitted(layout.formatted("\u20ac".repeat(1_000)))).isPresent();
            // Under the character limit, but three UTF-8 bytes each: more than the TEXT column holds.
            String euros = "\u20ac".repeat(ChartSpaceLayoutValidator.MAX_STORED_BYTES / 3 + 1);
            assertThat(layout.formatted(euros).length()).isLessThan(ChartSpaceLayoutValidator.MAX_JSON_LENGTH);
            assertThat(sized.parse(layout.formatted(euros))).as("readable").isPresent();
            assertThat(sized.parseSubmitted(layout.formatted(euros))).as("but not storable").isEmpty();
        }

        @Test
        @DisplayName("should refuse to start with an invalid or repeated widget type id")
        void shouldRefuseTypeIds_whenInvalidOrRepeated() {
            ChartSpaceBlockResolver blocks = ChartSpaceTestBlocks.resolver();
            assertThatThrownBy(() -> new ChartSpaceLayoutValidator(blocks,
                    List.of(ChartSpaceTestBlocks.widgetType("Bad Id", false))))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> new ChartSpaceLayoutValidator(blocks,
                    List.of(ChartSpaceTestBlocks.widgetType("ocean", true), ChartSpaceTestBlocks.widgetType("ocean", false))))
                    .isInstanceOf(IllegalStateException.class);
        }
    }

    @Nested
    @DisplayName("checking one issued widget again")
    class OneWidget {

        @Test
        @DisplayName("should give back a widget whose type is registered and whose settings it still accepts")
        void shouldGiveTheWidget_forAValidDefinition() {
            assertThat(validator.widget("{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}"))
                    .contains(new ChartSpaceWidget("latestResult", "Latest ECG", Map.of("code", "ECG")));
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"{", "[]", "{\"type\":\"photos\",\"settings\":{}}",
                "{\"type\":\"latestResult\",\"settings\":{\"code\":\"RETIRED\"}}", "{\"settings\":{\"code\":\"ECG\"}}"})
        @DisplayName("should give nothing for unreadable text, an unknown type or settings no longer accepted")
        void shouldGiveNothing_forADefinitionThatNoLongerValidates(String json) {
            assertThat(validator.widget(json)).isEmpty();
        }

        @Test
        @DisplayName("should give nothing for text longer than a layout may be")
        void shouldGiveNothing_whenTooLong() {
            assertThat(validator.widget("{\"type\":\"latestResult\",\"settings\":{\"code\":\"ECG\"}}"
                    + " ".repeat(ChartSpaceLayoutValidator.MAX_JSON_LENGTH))).isEmpty();
        }
    }
}
