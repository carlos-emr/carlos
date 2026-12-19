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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativeFormGeometryUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private ObjectNode layout;
    private ObjectNode definition;
    private ObjectNode workflow;
    private ArrayNode first;
    private ArrayNode second;

    @BeforeEach
    void createTwoPageForm() throws IOException {
        definition = JSON.readValue("""
                {"pages":[{},{}],"fields":{
                  "name":{"page":1,"type":"text"},
                  "visit":{"page":1,"type":"text","valueType":"date"},
                  "result":{"page":1,"type":"checkbox"},
                  "summary":{"page":2,"type":"textarea"},
                  "history":{"page":2,"type":"text"}}}
                """, ObjectNode.class);
        workflow = JSON.readValue("""
                {"pages":[{"bulkChoices":[{"keys":["result"],"before":"result","label":"Set all"}]},
                  {"multiSelect":{"key":"summary"},"imports":{"history":[]}}]}
                """, ObjectNode.class);
        layout = JSON.readValue("""
                {"format":1,"navigation":{"mode":"rows","label":"Pages","labels":["Visit","History"],"rows":[[1],[2]]},
                 "pages":[{"items":[
                   {"kind":"field","key":"name","suggestions":["Alex"],"attrs":{"placeholder":"Name"}},
                   {"kind":"field","key":"visit"},
                   {"kind":"icon","icon":"calendar","target":"visit"},
                   {"kind":"field","key":"result"},
                   {"kind":"bulk","target":"result","value":"No"},
                   {"kind":"caption","hint":"Date","items":[
                     {"kind":"element","tag":"strong","items":["Visit"]}]}
                 ]},{"items":[
                   {"kind":"mirror","key":"name"},
                   {"kind":"field","key":"summary"},
                   {"kind":"multi","target":"summary"},
                   {"kind":"field","key":"history"},
                   {"kind":"imports","target":"history"},
                   {"kind":"element","tag":"div","group":"reference","classes":["center"],"style":{"width":"100%"},
                    "items":[{"kind":"image","asset":"assets/chart.png","alt":"Chart"}]}
                 ]}]}
                """, ObjectNode.class);
        first = (ArrayNode) layout.at("/pages/0/items");
        second = (ArrayNode) layout.at("/pages/1/items");
    }

    private void verify() throws IOException {
        NativeGeometry.verify(layout, definition, workflow, Set.of("assets/chart.png"));
    }

    private void rejects(String reason) {
        assertThatThrownBy(this::verify).isInstanceOf(IOException.class).hasMessageContaining(reason);
    }

    @Test
    void supportsGroupedPageLinksAndTabsWithTheSameFieldsAndActions() throws IOException {
        verify();
        layout.set("navigation", JSON.readTree("""
                {"mode":"tabs","allLabel":"All pages","trailingNodes":1}
                """));
        verify();
        ((ObjectNode) layout.get("navigation")).put("trailingNodes", first.size() + 1);
        rejects("Invalid footer position");
    }

    @Test
    void verifiesACombinedGuideAndRejectsUnboundActionsOrImages() throws IOException {
        definition.put("profile", "visit-grid");
        workflow.removeAll().put("banner", "assets/banner.png");
        first.remove(4);  // bulk action
        second.remove(4); // imports
        second.remove(2); // multi
        var nav = JSON.readValue("""
                {"mode":"spread","secondary":["about"],"trailingNodes":1,
                 "bannerWidth":"838","bannerHeight":"53","bannerTitle":"Guide attribution",
                 "graphLinks":["Length","Head circumference"],"graphSides":[["top"],["top","bottom"]],
                 "actionLabels":[{"page":1,"side":"bottom","key":"about","text":"About","joined":true}]}
                """, ObjectNode.class);
        layout.set("navigation", nav);
        var images = Set.of("assets/chart.png", "assets/banner.png");
        NativeGeometry.verify(layout, definition, workflow, images);
        rejects("Invalid combined guide");
        nav.put("bannerWidth", "4097");
        rejects("Invalid combined banner dimensions");
        nav.put("bannerWidth", "838");
        ((ObjectNode) nav.at("/actionLabels/0")).put("text", "Save");
        rejects("Invalid action label");
        nav.remove("actionLabels");
        ((ArrayNode) nav.at("/graphSides/1")).set(1, JSON.getNodeFactory().textNode("top"));
        rejects("Repeated graph placement");
    }

    @Test
    void enforcesFieldLengthForBothSuggestionRepresentations() throws IOException {
        var name = (ObjectNode) definition.at("/fields/name");
        name.put("maxlength", 4);
        verify();
        name.put("maxlength", 3);
        rejects("Suggestion exceeds field maxlength");
        ((ArrayNode) first.at("/0/suggestions")).removeAll().addObject().put("label", "First").put("value", "Alex");
        rejects("Suggestion exceeds field maxlength");
    }

    @Test
    void mirrorCannotReplaceOriginalField() {
        first.remove(0);
        rejects("Invalid mirror");
        second.remove(0);
        rejects("Layout omits clinical fields");
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "unknown", "summary"})
    void rejectsDuplicateUnknownAndDisplacedFields(String key) {
        first.addObject().put("kind", "field").put("key", key);
        rejects("Unknown, duplicate or displaced field");
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "summary", "result", "unknown"})
    void mirrorsMustBeUniqueAndReferToAnEarlierTextField(String key) {
        second.addObject().put("kind", "mirror").put("key", key);
        rejects("Invalid mirror");
    }

    @ParameterizedTest
    @ValueSource(strings = {"icon", "bulk", "multi", "imports"})
    void calendarsAndWorkflowActionsMustAppearExactlyOnce(String kind) {
        var page = Set.of("icon", "bulk").contains(kind) ? first : second;
        var action = page.valueStream().filter(node -> kind.equals(node.path("kind").textValue()))
                .findFirst().orElseThrow();
        page.add(action.deepCopy());
        rejects("Repeated action");
        for (int index = page.size() - 1; index >= 0; index--) {
            if (action.equals(page.get(index))) page.remove(index);
        }
        rejects("Layout and workflow actions differ");
    }

    @ParameterizedTest
    @ValueSource(strings = {"[[1]]", "[[1,2],[1]]", "[[1,3]]", "[[1],[]]", "[[1,\"2\"]]"})
    void rejectsUnreachableRepeatedOrInvalidPageLinks(String rows) throws IOException {
        ((ObjectNode) layout.get("navigation")).set("rows", JSON.readTree(rows));
        assertThatThrownBy(this::verify).isInstanceOf(IOException.class);
    }

    @Test
    void requiresRoutingForEveryWorkflowPage() {
        ((ArrayNode) workflow.get("pages")).remove(1);
        rejects("Unbound navigation page");
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "summary"})
    void rejectsMissingAndOffPageControlTargets(String target) {
        first.addObject().put("kind", "caption").put("target", target).putArray("items").add("Label");
        rejects("Invalid control target");
    }

    @Test
    void rejectsActionOnAnExistingButUnconfiguredTarget() {
        first.addObject().put("kind", "icon").put("icon", "calendar").put("target", "name");
        rejects("Date action requires a date");
    }

    @Test
    void supportsOneClearButtonPerDateAlongsideItsCalendar() throws IOException {
        var clear = first.addObject().put("kind", "icon").put("icon", "clear").put("target", "visit");
        verify();
        first.add(clear.deepCopy());
        rejects("Repeated date clear");
    }

    @Test
    void rejectsConflictingOrCrossPageBulkAnswers() throws IOException {
        var fields = (ObjectNode) definition.get("fields");
        ((ObjectNode) fields.get("result")).put("type", "radio").put("group", "a");
        var field = fields.putObject("second").put("page", 1).put("type", "radio").put("group", "b");
        first.addObject().put("kind", "field").put("key", "second");
        ((ArrayNode) workflow.at("/pages/0/bulkChoices/0/keys")).add("second");
        verify();
        field.put("group", "a");
        rejects("Conflicting bulk choices");
        field.put("page", 2);
        rejects("Invalid bulk member");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0%", "101%", "80px", "auto", " 50%", "1.1%"})
    void limitsBannerSizingToValidPercentages(String width) throws IOException {
        var nav = layout.putObject("navigation").put("mode", "tabs").put("allLabel", "All")
                .put("trailingNodes", 0).put("bannerWidth", "80%");
        workflow.put("banner", "assets/chart.png");
        verify();
        nav.put("bannerWidth", width);
        rejects("Invalid banner width");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"kind\":\"script\"}",
            "{\"kind\":\"element\",\"tag\":\"script\",\"items\":[]}",
            "{\"kind\":\"element\",\"tag\":\"span\",\"items\":[],\"onclick\":\"run()\"}",
            "{\"kind\":\"notice\",\"value\":\"Note\",\"attrs\":{\"onload\":\"run()\"}}",
            "{\"kind\":\"notice\",\"value\":\"Note\",\"style\":{\"width\":\"10px;display:none\"}}",
            "{\"kind\":\"notice\",\"value\":\"Note\",\"style\":{\"background\":\"url(example)\"}}",
            "{\"kind\":\"notice\",\"value\":\"Note\",\"classes\":[\"d-none\"]}",
            "{\"kind\":\"image\",\"asset\":\"assets/unknown.png\",\"alt\":\"Unknown\"}",
            "{\"kind\":\"caption\",\"notes\":true,\"target\":\"name\",\"items\":[\"Help\"]}",
            "{\"kind\":\"icon\",\"icon\":\"calendar\"}"
    })
    void rejectsUntrustedOrAmbiguousComponents(String component) throws IOException {
        first.add(JSON.readTree(component));
        assertThatThrownBy(this::verify).isInstanceOf(IOException.class);
    }

    @Test
    void requiresAMeasurementForAnInteractiveCaption() throws IOException {
        ((ObjectNode) first.get(5)).put("target", "name");
        rejects("Missing measurement binding");
        ((ObjectNode) definition.at("/fields/name")).put("measurement", "HT");
        verify();
    }

    @Test
    void requiresAnApprovedDocumentForNotes() throws IOException {
        ((ObjectNode) first.get(5)).put("notes", true);
        rejects("Missing reference notes");
        workflow.put("referenceNotes", "assets/notes.pdf");
        verify();
    }

    @Test
    void keepsSuggestionLabelsSeparateFromStoredValues() throws IOException {
        var options = (ArrayNode) first.at("/0/suggestions");
        options.addObject().put("label", "Other").put("value", "");
        options.addObject().put("label", "Sample").put("value", "S");
        verify();
        options.add("S");
        rejects("Duplicate suggestion value");
        options.remove(3);
        options.addObject().put("label", "Sample").put("value", 1);
        rejects("Invalid suggestion value");
    }

    @Test
    void rejectsWorkflowActionsOnAnotherPage() {
        ((ObjectNode) workflow.at("/pages/1/multiSelect")).put("key", "visit");
        rejects("displaced workflow action");
    }

    @Test
    void disallowsUnitlessStyleDimensions() {
        ((ObjectNode) second.at("/5/style")).put("width", "10");
        rejects("Unsupported presentation property");
    }

    @Test
    void disallowsInteractiveContentEvenInsideAFormattedCaption() {
        var content = (ArrayNode) first.at("/5/items/0/items");
        content.addObject().put("kind", "caption").putArray("items").add("Nested");
        rejects("Nested interactive caption");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2", "\"1\"", "1.0", "null"})
    void requiresAnIntegerLayoutVersion(String version) throws IOException {
        layout.set("format", JSON.readTree(version));
        rejects("Invalid native page count or layout version");
    }

    @Test
    void rejectsExtraMetadataAndEmptyPages() {
        layout.put("source", "unexpected");
        rejects("Invalid native page count or layout version");
        layout.remove("source");
        var page = (ObjectNode) layout.path("pages").path(1);
        page.put("source", "unexpected");
        rejects("Invalid layout page");
        page.remove("source");
        second.removeAll();
        rejects("Empty layout page");
    }
}
