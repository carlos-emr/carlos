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
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@DisplayName("case management empty-state regressions")
@Tag("unit")
@Tag("casemgmt")
class CaseManagementEmptyStateRegressionTest {

    private static final String BASEDIR_PROPERTY = "basedir";
    private static final Path SHOW_HISTORY_JSP =
            resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/showHistory.jsp"));
    private static final Path VIEW_NOTES_JSP =
            resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/viewNotes.jsp"));
    private static final Path ENCOUNTER_STYLES =
            resolveProjectPath(Path.of("src/main/webapp/css/encounterStyles.css"));
    private static final Path NEW_ENCOUNTER_LAYOUT =
            resolveProjectPath(Path.of("src/main/webapp/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp"));
    private static final Path RESOURCES_DIRECTORY = resolveProjectPath(Path.of("src/main/resources"));
    private static final String[] LOCALES = {"en", "es", "fr", "pl", "pt_BR"};

    /**
     * The English text, written once. Both the "en says exactly this" assertion and the
     * "no other locale says this" assertion read these, so a reworded English string cannot
     * leave the absence check guarding a sentence the product no longer ships.
     */
    private static final String ENGLISH_NO_HISTORY =
            "casemgmt.showHistory.msgNoHistory=No history has been recorded for this issue.";
    /** The retired CPP-panel placeholder; an empty section is blank, so nothing may bring it back. */
    private static final String RETIRED_NO_NOTES_KEY = "casemgmt.viewNotes.msgNoNotes";

    @Test
    @DisplayName("issue history popup should explain when no history exists")
    void shouldRenderHistoryEmptyState_whenHistoryIsEmpty() throws IOException {
        String jsp = Files.readString(SHOW_HISTORY_JSP, StandardCharsets.UTF_8);

        assertConditionalMessage(jsp, "page.entries", "casemgmt.showHistory.msgNoHistory");
        assertThat(jsp).contains("<c:forEach var=\"entry\" items=\"${page.entries}\"");
    }

    @Test
    @DisplayName("CPP panel should stay blank when no notes exist")
    void shouldRenderBlankNotesPanel_whenNotesAreEmpty() throws IOException {
        String jsp = Files.readString(VIEW_NOTES_JSP, StandardCharsets.UTF_8);
        String model = Files.readString(
                resolveProjectPath(Path.of("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CppBoxViewModel.java")),
                StandardCharsets.UTF_8);

        // An empty section is one blank row, as in the navbar modules: no placeholder sentence.
        assertThat(jsp)
                .doesNotContain(RETIRED_NO_NOTES_KEY)
                .doesNotContain("cpp-empty-state")
                .contains("<c:if test=\"${empty cppBox.notes}\"><li>&nbsp;</li></c:if>")
                .contains("<c:forEach var=\"note\" items=\"${cppBox.notes}\">")
                .contains("${carlos:forHtmlContentWithBreaks(note.displayText)}");
        assertThat(model)
                .contains("for (int i = 0; i < noteList.size(); i++)")
                .contains("String displayText = rawNote + Objects.toString(addlData, \"\");");
    }

    @Test
    @DisplayName("CPP panels should keep their list styling without an empty-state rule")
    void shouldStyleNotesPanels_withoutEmptyStateRule() throws IOException {
        String css = Files.readString(ENCOUNTER_STYLES, StandardCharsets.UTF_8);
        String layout = Files.readString(NEW_ENCOUNTER_LAYOUT, StandardCharsets.UTF_8);

        assertThat(css)
                .contains("#cppBoxes .topBox-notes")
                .contains("#rightNavBar .topBox-notes")
                .doesNotContain("cpp-empty-state");
        assertThat(layout).contains("/css/encounterStyles.css");
    }

    @Test
    @DisplayName("empty states should provide messages in every supported locale")
    void shouldProvideMessages_forAllSupportedLocales() throws IOException {
        for (String locale : LOCALES) {
            String resources = Files.readString(
                    RESOURCES_DIRECTORY.resolve("oscarResources_" + locale + ".properties"),
                    StandardCharsets.UTF_8);

            // Key presence is not enough: "key=" or a whitespace-only value satisfies a
            // contains() check while <fmt:message> renders nothing, so require a real value.
            assertThat(resources)
                    .as("localized empty-state messages for %s", locale)
                    // Spaces and tabs only: \s would swallow the line break after an empty
                    // value and let \S match the first character of the next property.
                    .containsPattern("(?m)^[ \\t]*casemgmt\\.showHistory\\.msgNoHistory[ \\t]*[=:][ \\t]*\\S")
                    .doesNotContain(RETIRED_NO_NOTES_KEY);
        }

        String english = Files.readString(
                RESOURCES_DIRECTORY.resolve("oscarResources_en.properties"),
                StandardCharsets.UTF_8);
        assertThat(english).contains(ENGLISH_NO_HISTORY);
    }

    @Test
    @DisplayName("empty states should be translated, not English copied into every bundle")
    void shouldTranslateEmptyStates_forNonEnglishLocales() throws IOException {
        // The keys shipped present-but-English in all five bundles, each behind a
        // translate-me marker, so a French or Spanish CPP panel rendered the English
        // sentence. Key presence alone cannot catch that — assert the English string is
        // absent from every non-English bundle.
        for (String locale : LOCALES) {
            if ("en".equals(locale)) {
                continue;
            }
            String resources = Files.readString(
                    RESOURCES_DIRECTORY.resolve("oscarResources_" + locale + ".properties"),
                    StandardCharsets.UTF_8);

            assertThat(resources)
                    .as("empty-state messages for %s must not fall back to the English text", locale)
                    // The English sentence itself, so a copied value survives no formatting
                    // difference around the key or the separator.
                    .doesNotContain(ENGLISH_NO_HISTORY.substring(ENGLISH_NO_HISTORY.indexOf('=') + 1));
        }
    }

    private void assertConditionalMessage(String jsp, String collection, String messageKey) {
        String condition = "<c:if test=\"${empty " + collection + "}\">";
        int conditionStart = jsp.indexOf(condition);
        int conditionEnd = jsp.indexOf("</c:if>", conditionStart);
        int messagePosition = jsp.indexOf("<fmt:message key=\"" + messageKey + "\"/>");

        assertThat(conditionStart).as("empty-state condition for %s", collection).isGreaterThanOrEqualTo(0);
        assertThat(conditionEnd).as("closing empty-state condition for %s", collection).isGreaterThan(conditionStart);
        assertThat(messagePosition)
                .as("%s must render only inside its empty-state condition", messageKey)
                .isBetween(conditionStart, conditionEnd);
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate) || Files.isDirectory(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath + " from "
                + System.getProperty(BASEDIR_PROPERTY, System.getProperty("user.dir")));
    }
}
