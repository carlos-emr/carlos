/**
 * Copyright (c) 2026 CARLOS Contributors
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
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA  02110-1301, USA.
 *
 * CARLOS EMR
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Pins the output encoding of the views that render clinician prose whose WAF inspection the
 * packaged exclusions relax.
 *
 * <p>Each row is a legacy view that wrote a stored value straight into HTML. With the CRS
 * prose-scoring rules removed from the argument that feeds it, the application's own encoder
 * is the only thing between a stored payload and the next reader, so the raw form must not
 * come back.
 *
 * @since 2026-09-11
 */
@Tag("unit")
@Tag("security")
class ProseSinkEncodingRegressionTest extends CarlosUnitTestBase {

    static Stream<Arguments> sinks() {
        return Stream.of(
                Arguments.of("src/main/webapp/WEB-INF/jsp/casemgmt/showHistory.jsp",
                        "${note.note}", "${carlos:forHtmlContentWithBreaks(entry.noteText)}"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/casemgmt/showHistory.jsp",
                        "${note.history}", "${carlos:forHtmlContentWithBreaks(entry.historyText)}"),
                Arguments.of("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotePrintController.java",
                        ".replace(\"\\n\", \"<br/>\")", "SafeEncode.forHtmlContent(text).replace(\"\\n\", \"<br>\")"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerDemoMain.jsp",
                        "<%=t.getMessage()%>", "<carlos:encode value=\"${row.message}\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerDemoMain.jsp",
                        "<%=tc.getMessage()%>", "<carlos:encode value=\"${comment.message}\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/common/rxRecordDetails.jspf",
                        "<%= drug.getCustomName()%>", "<carlos:encode value=\"${rxRecordDetails.customName}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/common/rxRecordDetails.jspf",
                        "<%= drug.getSpecial()%>", "<carlos:encode value=\"${rxRecordDetails.rxText}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/common/rxRecordDetails.jspf",
                        "<%= drug.getSpecialInstruction()%>",
                        "<carlos:encode value=\"${rxRecordDetails.specialInstructions}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/rx/SelectReason.jsp",
                        "<%=drugReason.getComments() %>",
                        "<carlos:encode value=\"${drugReason.comments}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp",
                        "value=\"<%= f.getCustomName() %>\"",
                        "value=\"${carlos:forHtmlAttribute(fav.customName)}\""),
                Arguments.of("src/main/webapp/WEB-INF/jsp/rx/EditFavorites2.jsp",
                        "rows=5><%=s.trim()%>",
                        "rows=\"5\"><carlos:encode value=\"${fav.special}\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/demographic/edit-form-clinical.jsp",
                        "rows=\"8\"><%=alert%>", "<carlos:encode value=\"${editPage.alert}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/demographic/edit-form-clinical.jsp",
                        "rows=\"8\"><%=notes%>", "<carlos:encode value=\"${editPage.notes}\" context=\"html\"/>"),
                // The provider encounter-note template body (exclusion 1142). These two already
                // encode; the rows are here so they cannot quietly stop, now that the packaged
                // rules no longer score six signature families on the argument that fills them.
                Arguments.of("src/main/webapp/WEB-INF/jsp/admin/providertemplate.jsp",
                        "<%=tValue%>", "<carlos:encode value=\"${editTemplate.encounterTemplateValue}\" context=\"html\"/>"),
                Arguments.of("src/main/webapp/WEB-INF/jsp/provider/providerencountersingle.jsp",
                        "out.println(val)", "<carlos:encode value=\"${templateValue}\" context=\"html\"/>"));
    }

    /**
     * The fourth sink for a template body writes it with no encoder at all, and is safe only
     * because of the line this pins.
     *
     * <p>{@code InsertTemplate2.jsp} is the AJAX feed the chart calls to drop a template into the
     * encounter note. It renders the stored value raw, which is correct for what it is: the
     * response is {@code text/plain} and {@code writeToEncounterNote()} assigns it to the note
     * textarea's {@code value}, so nothing parses it as markup and encoding it would corrupt the
     * clinician's own text. Change the content type to HTML and that raw write becomes a stored
     * XSS sink on a value the WAF no longer fully scores, so the declaration is the control.
     */
    @Test
    @DisplayName("the template insert feed should stay text/plain, because it writes the body unencoded")
    void shouldStayPlainText_forTemplateInsertFeed() throws IOException {
        String source = Files.readString(
                resolveProjectPath(Path.of(
                        "src/main/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctInsertTemplateController.java")),
                StandardCharsets.UTF_8);

        assertThat(source)
                .as("EctInsertTemplateController sets a non-markup content type for version=2")
                .contains("response.setContentType(\"text/plain; charset=UTF-8\")")
                .as("EctInsertTemplateController writes the raw feed directly instead of an HTML page")
                .doesNotContain("text/html")
                .doesNotContain("InsertTemplate2");
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("sinks")
    @DisplayName("each prose sink should render through the null-safe encoder")
    void shouldEncodeStoredProse_atSink(String file, String rawForm, String encodedForm) throws IOException {
        String source = Files.readString(resolveProjectPath(Path.of(file)), StandardCharsets.UTF_8);

        assertThat(source)
                .as("%s renders through the encoder", file)
                .contains(encodedForm)
                .doesNotContain(rawForm);
    }

    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            Path candidate = current.resolve(relativePath);
            if (Files.exists(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Could not resolve " + relativePath);
    }
}
