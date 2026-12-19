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
package io.github.carlos_emr.carlos.form.structured.assembler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Tag("unit")
@Tag("form")
class NativeFormLabelsUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static ObjectNode display() throws IOException {
        return (ObjectNode) JSON.readTree("""
                {"id":"new-questionnaire","title":"Study","fields":{"sample":{"invalidMessage":"Invalid entry"}},
                 "pages":[{"label":"Page 1","items":["Answer","Answer",{"kind":"cell","items":["Answer"]}]}]}
                """);
    }

    private static ObjectNode presentation() throws IOException {
        return (ObjectNode) JSON.readTree("""
                {"format":1,"layout":{"answerHeight":5000,"studyOffset":-1},
                 "labels":{"/title":["form.internetAccess.title"],"/pages/0/items/1":["global.yes"],
                 "/pages/0/label":["global.no"],"/fields/sample/invalidMessage":["form.2MinWalk.msgDistanceFormat"],
                 "/pages/0/items/2/items/0":[" ","form.internetAccess.other","; ","form.internetAccess.specifyWhere"," "]},
                 "buttons":{"studyId":"form.common.studyId"}}
                """);
    }

    @Test
    void labelsAreExplicitEvenForIdenticalSourceTextAndUnknownFormIds() throws IOException {
        var display = display();
        var presentation = presentation();
        NativeFormLabels.validate(display, presentation);
        assertThat(display).isEqualTo(display());
        var french = new NativeFormLabels(Locale.CANADA_FRENCH);
        french.localize(display, presentation);
        assertThat(display.at("/id").textValue()).isEqualTo("new-questionnaire");
        assertThat(display.at("/pages/0/label").textValue()).isEqualTo("Non");
        assertThat(display.at("/pages/0/items/0").textValue()).isEqualTo("Answer");
        assertThat(display.at("/pages/0/items/1").textValue()).isEqualTo("Oui");
        assertThat(display.at("/pages/0/items/2/items/0").textValue()).isEqualTo(" Autre; Précisez où ");
        assertThat(display.at("/fields/sample/invalidMessage").textValue()).isNotEqualTo("Invalid entry");
        assertThat(french.buttons(presentation)).containsEntry("studyId", "ID de l'étude");
        assertThat(NativeFormLabels.layout(presentation)).isEqualTo(Map.of("answerHeight", 5000, "studyOffset", -1));
        assertThat(presentation).isEqualTo(presentation());
    }

    @Test
    void acceptsOnlyKnownPdfCaptionsAndTheExplicitSavePolicy() throws IOException {
        var presentation = presentation();
        var buttons = (ObjectNode) presentation.get("buttons");
        var layout = (ObjectNode) presentation.get("layout");
        layout.put("directSave", 1);
        for (String caption : new String[]{"Print Pdf", "Print PDF"}) {
            buttons.put("browserPrint", caption);
            NativeFormLabels.validate(display(), presentation);
            assertThat(new NativeFormLabels(Locale.ENGLISH).buttons(presentation))
                    .containsEntry("browserPrint", caption);
        }
        buttons.put("browserPrint", "Save");
        var screen = display();
        assertThatThrownBy(() -> NativeFormLabels.validate(screen, presentation))
                .isInstanceOf(IllegalArgumentException.class);
        layout.put("directSave", 2);
        assertThatThrownBy(() -> NativeFormLabels.layout(presentation))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void defaultLabelsAndUnsupportedLocalesAreDeterministic() throws IOException {
        var display = display();
        var french = new NativeFormLabels(Locale.FRENCH);
        french.localize(display, null);
        assertThat(display).isEqualTo(display());
        assertThat(french.buttons(null)).containsEntry("save", "Enregistrer").containsEntry("studyId", "Study ID");
        assertThat(NativeFormLabels.layout(null)).isEmpty();
        var defaultLabels = new NativeFormLabels(Locale.forLanguageTag("zz"));
        defaultLabels.localize(display, presentation());
        assertThat(defaultLabels.language()).isEqualTo("en");
        assertThat(display.at("/pages/0/items/1").textValue()).isEqualTo("Yes");
    }

    @Test
    void rejectsMissingLocationsNonTextAndChangesToKeysOrBindings() throws IOException {
        for (String location : List.of("/id", "/fields/sample/type", "/actions/0", "/pages/0/items/01",
                "/pages/0/items/3", "/pages/0/items/2", "/pages/0/items/2/kind", "/pages/1/label",
                "/pages/0/items/1/~1key", "/fields/unknown/invalidMessage")) {
            var presentation = presentation();
            ((ObjectNode) presentation.get("labels")).putArray(location).add("global.yes");
            var screen = display();
            assertThatThrownBy(() -> NativeFormLabels.validate(screen, presentation))
                    .as(location).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void acceptsBoundedScreenMetricsAndKeepsTheOriginalUnits() throws IOException {
        var presentation = presentation();
        var layout = (ObjectNode) presentation.get("layout");
        layout.put("sheetWidth", 740).put("minWidth", 240).put("fontSizePt", 12).put("fontFamily", "verdana")
                .put("actionWidth", "auto").put("actionPosition", "bottom").put("actionGap", 446);
        NativeFormLabels.validate(display(), presentation);
        assertThat(NativeFormLabels.layout(presentation)).containsAllEntriesOf(Map.of(
                "sheetWidth", 740, "minWidth", 240, "fontSizePt", 12, "fontFamily", "verdana",
                "actionWidth", "auto", "actionPosition", "bottom", "actionGap", 446));
        layout.put("actionWidth", 100).put("actionPosition", "both").put("fontFamily", "arial");
        assertThat(NativeFormLabels.layout(presentation)).containsEntry("actionWidth", 100)
                .containsEntry("actionPosition", "both").containsEntry("fontFamily", "arial");
        layout.put("actionPosition", "top").put("fontFamily", "helvetica");
        assertThat(NativeFormLabels.layout(presentation)).containsEntry("actionPosition", "top")
                .containsEntry("fontFamily", "helvetica");
    }

    @Test
    void rejectsUnboundedScreenMetricsAndConflictingActionPositions() throws IOException {
        for (String invalid : List.of(
                "\"sheetWidth\":239", "\"sheetWidth\":2401", "\"minWidth\":0", "\"minWidth\":\"740px\"",
                "\"fontSizePt\":7", "\"fontSizePt\":25", "\"fontSizePt\":10.5", "\"fontFamily\":1",
                "\"fontFamily\":\"Arial,sans-serif\"", "\"fontFamily\":\"inherit\"", "\"actionPosition\":\"none\"",
                "\"actionWidth\":47", "\"actionWidth\":321", "\"actionWidth\":\"48\"", "\"actionGap\":-1",
                "\"actionGap\":3201", "\"stepTable\":1,\"sequential\":1,\"actionPosition\":\"both\"")) {
            var presentation = presentation();
            presentation.set("layout", JSON.readTree("{" + invalid + "}"));
            assertThatThrownBy(() -> NativeFormLabels.layout(presentation))
                    .as(invalid).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsMalformedTokensUnsupportedKeysAndUnboundedLayout() throws IOException {
        for (String invalid : List.of(
                "{\"labels\":{\"/title\":[\"global.btnExit\"]}}",
                "{\"labels\":{\"/title\":[\"form.unknown\"]}}",
                "{\"labels\":{\"/title\":[\"; \"]}}",
                "{\"labels\":{\"/title\":[true]}}",
                "{\"labels\":{\"/title\":[]}}",
                "{\"buttons\":{\"exit\":\"global.save\"}}",
                "{\"buttons\":{\"studyId\":\"global.no\"}}",
                "{\"format\":2}", "{\"extra\":true}", "{\"layout\":null}",
                "{\"layout\":{\"studyOffset\":-5}}", "{\"layout\":{\"answerHeight\":10001}}",
                "{\"layout\":{\"nestedHeight\":641}}", "{\"layout\":{\"subjectHeight\":9}}",
                "{\"layout\":{\"fluidWidth\":2}}", "{\"layout\":{\"fluidWidth\":1.0}}",
                "{\"layout\":{\"fluidWidth\":4294967297}}", "{\"layout\":{\"width\":\"100%\"}}")) {
            var presentation = presentation();
            presentation.setAll((ObjectNode) JSON.readTree(invalid));
            var screen = display();
            assertThatThrownBy(() -> NativeFormLabels.validate(screen, presentation))
                    .as(invalid).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
