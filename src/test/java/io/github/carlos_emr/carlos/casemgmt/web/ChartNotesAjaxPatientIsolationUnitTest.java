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

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the notes list ({@code ChartNotesAjax.jsp}) to the patient its own request names
 * (issue #4673).
 *
 * <p>The list is rendered into every chart window when its notes load. It took the "someone
 * else's unsigned note" provider and, for layouts that pass no {@code pendingEncounterMessage},
 * the pending message from the login-wide {@code EctSessionBean}, which IncomingEncounter rewrites
 * for whichever chart was entered last; it then cleared that shared bean's message and reason, so
 * loading A's notes could append B's message to A's note and drop it from B's chart. The same
 * own-chart rule as {@code ChartNotes.jsp} ({@link ChartNotesPatientIsolationUnitTest}) applies.</p>
 *
 * @since 2026-10-16
 */
@DisplayName("eChart notes list patient isolation")
@Tag("unit")
@Tag("casemgmt")
class ChartNotesAjaxPatientIsolationUnitTest extends CarlosUnitTestBase {

    private static final Path CHART_NOTES_AJAX_JSP = Path.of(System.getProperty("basedir", ""))
            .toAbsolutePath().resolve("src/main/webapp/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp");
    private static final Path CHART_NOTES_AJAX_VIEW_MODEL = Path.of(System.getProperty("basedir", ""))
            .toAbsolutePath().resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesAjaxViewModel.java");
    private static final Path CHART_NOTES_PAGE_CONTROLLER = Path.of(System.getProperty("basedir", ""))
            .toAbsolutePath().resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ChartNotesPageController.java");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

    /** Executable source: JSP and full-line Java comments explain intent, not behaviour. */
    private static String source() throws IOException {
        return executableSource(CHART_NOTES_AJAX_JSP);
    }

    private static String executableSource(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        return JAVA_LINE_COMMENT.matcher(JSP_COMMENT.matcher(text).replaceAll("")).replaceAll("");
    }

    @Test
    @DisplayName("should take entry metadata only from this chart's own patient")
    void shouldUsePatientMetadata_whenAnotherChartIsOpen() throws IOException {
        String jsp = source();
        String controller = executableSource(CHART_NOTES_PAGE_CONTROLLER);
        String viewModel = executableSource(CHART_NOTES_AJAX_VIEW_MODEL);

        assertThat(jsp)
                .doesNotContainPattern("<%(?!--|@)")
                .doesNotContain("session.getAttribute(\"EctSessionBean\")",
                        "provNo = ownChartBean", "String provNo = bean.providerNo;");
        assertThat(controller)
                .contains("String patient = EncounterPatientContext.requireDemographicNo(request);");
        assertThat(viewModel)
                .contains("EncounterPatientContext.entryOrLoggedIn(request, loggedInInfo, chartPatientNo)")
                .contains("String provNo = EncounterPatientContext.entryProvider(request, loggedInInfo, chartPatientNo);")
                .doesNotContain("session.getAttribute(\"EctSessionBean\")",
                        "provNo = ownChartBean", "String provNo = bean.providerNo;");
    }

    @Test
    @DisplayName("should leave the pending message with the requesting chart window")
    void shouldUseWindowMessage_whenNotesListLoads() throws IOException {
        assertThat(Files.readString(CHART_NOTES_AJAX_JSP.resolveSibling("../../../js/chartNotes.js")))
                .contains("pendingEncounterMessage").doesNotContain("bean.oscarMsg");
        assertThat(source())
                .doesNotContain("bean.oscarMsg", "bean.reason =");
    }

    @Test
    @DisplayName("should list encounter templates even when the session bean carries none")
    void shouldListTemplates_whenSessionBeanHasNone() throws IOException {
        assertThat(executableSource(CHART_NOTES_AJAX_VIEW_MODEL))
                .contains("initialBatch && bean != null && bean.templateNames != null",
                        "List.copyOf(bean.templateNames)")
                .doesNotContain("bean.templateNames.size()");
        assertThat(source())
                .contains("<c:forEach var=\"templateName\" items=\"${page.templateNames}\">")
                .doesNotContain("bean.templateNames.size()");
    }

    @Test
    @DisplayName("should use the canonical patient for session keys and form fields")
    void shouldUseCanonicalPatient_whenAliasIsAccepted() throws IOException {
        assertThat(executableSource(CHART_NOTES_PAGE_CONTROLLER))
                .contains("String patient = requireReadableChart(user, request);")
                .contains("String patient = EncounterPatientContext.requireDemographicNo(request);")
                .contains("request, user, patient, found.getNotes()")
                .doesNotContain("request.getParameter(\"demographicNo\")");
        assertThat(source()).doesNotContain("request.getParameter(\"demographicNo\")");
        assertThat(executableSource(CHART_NOTES_AJAX_VIEW_MODEL))
                .doesNotContain("request.getParameter(\"demographicNo\")");
    }

}
