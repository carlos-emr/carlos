/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.tickler;

import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewConsultationRequestsUtil;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Issue #4999. The Consultations list's overdue "Add ticklers" link and the Add Tickler form are
 * two pages that only meet through a query string. These tests pin the meeting point from both
 * sides across {@code TicklerWindowController}, {@code TicklerAddViewModelAssembler}, and
 * {@code ticklerAdd.jsp}.
 */
@DisplayName("Overdue consultation Add Tickler handoff (#4999)")
@Tag("unit")
@Tag("tickler")
class TicklerAddOverdueConsultationJspRegressionTest {

    private static final Path TICKLER_ADD_JSP = Path.of("src/main/webapp/WEB-INF/jsp/tickler/ticklerAdd.jsp");
    private static final Path WINDOW_CONTROLLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerWindowController.java");
    private static final Path ADD_ASSEMBLER =
            Path.of("src/main/java/io/github/carlos_emr/carlos/tickler/pageUtil/TicklerAddViewModelAssembler.java");
    private static final Path PATIENT_READ_ACCESS =
            Path.of("src/main/java/io/github/carlos_emr/carlos/demographic/PatientReadAccess.java");
    private static final Path CONSULTATION_LIST_JSP = Path.of(
            "src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ViewConsultationRequests.jsp");

    @Test
    @DisplayName("should read every parameter the overdue link carries in the Add Tickler controller")
    void shouldReadEveryLinkParameter_inTicklerAddForm() throws IOException {
        String controller = Files.readString(WINDOW_CONTROLLER, StandardCharsets.UTF_8);
        String link = EctViewConsultationRequestsUtil.overdueTicklerPath("/carlos", "42");

        List<String> names = new ArrayList<>();
        for (String pair : link.substring(link.indexOf('?') + 1).split("&")) {
            names.add(URLDecoder.decode(pair.substring(0, pair.indexOf('=')), StandardCharsets.UTF_8));
        }

        assertThat(names).isNotEmpty();
        for (String name : names) {
            if ("demographic_no".equals(name)) {
                assertThat(controller).as("TicklerWindowController must read the overdue link's patient through PatientReadAccess")
                        .contains("PatientReadAccess.requestedPatient(request, false)")
                        .contains("PatientReadAccess.authorizedOptionalPatient(request,");
                assertThat(Files.readString(PATIENT_READ_ACCESS, StandardCharsets.UTF_8)).contains("\"demographic_no\"");
                continue;
            }
            assertThat(controller).as("TicklerWindowController must read the '%s' parameter the overdue link sends", name)
                    .contains("request.getParameter(\"" + name + "\")");
        }
    }

    @Test
    @DisplayName("should start the message textarea from the suggested message, encoded for HTML content")
    void shouldFillMessageTextarea_fromEncodedSuggestion() throws IOException {
        String assembler = Files.readString(ADD_ASSEMBLER, StandardCharsets.UTF_8);
        String form = Files.readString(TICKLER_ADD_JSP, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("String suggestedMessage = Objects.toString(params.ticklerMessage(), \"\");");
        // The textarea is written inline: any whitespace between the tags would become part of the submitted text.
        assertThat(form)
                .contains("<textarea name=\"ticklerMessage\" id=\"ticklerMessage\" class=\"form-control\">"
                        + "<carlos:encode value=\"${page.suggestedMessage}\"/></textarea>")
                .doesNotContain("class=\"form-control\"></textarea>");
    }

    @Test
    @DisplayName("should associate the Reminder Message text with its box so assistive technology names it")
    void shouldLabelMessageTextarea_forAssistiveTechnology() throws IOException {
        String form = Files.readString(TICKLER_ADD_JSP, StandardCharsets.UTF_8);

        assertThat(form).contains("<td class=\"tickler-label\"><label for=\"ticklerMessage\">"
                + "<fmt:message key=\"tickler.ticklerAdd.formReminder\"/>:</label></td>");
    }

    @Test
    @DisplayName("should build the overdue link with the helper instead of hand-written parameter names")
    void shouldBuildOverdueLink_withHelper() throws IOException {
        String assembler = Files.readString(Path.of(
                "src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/"
                        + "CarlosConsultationListViewModelAssembler.java"), StandardCharsets.UTF_8);
        String list = Files.readString(CONSULTATION_LIST_JSP, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("EctViewConsultationRequestsUtil.overdueTicklerPath(")
                .doesNotContain("\"demo=").doesNotContain("&demo=").doesNotContain("&message=");
        assertThat(list).doesNotContain("\"demo=").doesNotContain("&demo=").doesNotContain("&message=");
    }
}
