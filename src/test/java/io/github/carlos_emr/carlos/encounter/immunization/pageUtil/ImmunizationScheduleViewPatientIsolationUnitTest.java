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
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the immunization schedule pages, controllers, assembler, and script to the patient their own request names
 * (issue #4673).
 *
 * <p>{@code Schedule.jsp} and {@code ScheduleConfig.jsp} previously fell back to the login-wide
 * {@code EctSessionBean}, and {@code ScheduleEdit.jsp} defaulted the "given by" provider to that bean's provider.
 * With view-model assembly moved into {@link ImmunizationScheduleViewModelAssembler}, this test verifies the
 * isolation invariants across the JSPs, Java handlers/assembler, and external script.</p>
 *
 * @since 2026-10-16
 */
@DisplayName("Immunization schedule pages patient isolation")
@Tag("unit")
@Tag("prevention")
class ImmunizationScheduleViewPatientIsolationUnitTest extends CarlosUnitTestBase {

    private static final Path ROOT = Path.of(System.getProperty("basedir", "")).toAbsolutePath();
    private static final Path PAGES = ROOT.resolve("src/main/webapp/WEB-INF/jsp/encounter/immunization");
    private static final Path JAVA = ROOT.resolve("src/main/java/io/github/carlos_emr/carlos/encounter/immunization/pageUtil");
    private static final Path JS = ROOT.resolve("src/main/webapp/js/encounter/carlosImmunizationSchedule.js");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");

    private static String source(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        return JAVA_LINE_COMMENT.matcher(JSP_COMMENT.matcher(text).replaceAll("")).replaceAll("");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Schedule.jsp", "ScheduleConfig.jsp", "ScheduleEdit.jsp"})
    @DisplayName("should never read the login-wide encounter bean or contain scriptlets")
    void shouldNotReadSessionBean_forAnyImmunizationPage(String page) throws IOException {
        assertThat(source(PAGES.resolve(page)))
                .doesNotContain("getAttribute(\"EctSessionBean\")")
                .doesNotContain("EctSessionBean")
                .doesNotContain("bean.")
                .doesNotContain("<% ");
    }

    @Test
    @DisplayName("should resolve only the request patient and check access before loading the record")
    void shouldRequireTheRequestPatient_forScheduleControllerAndAssembler() throws IOException {
        String controller = source(JAVA.resolve("ImmunizationScheduleController.java"));
        String assembler = source(JAVA.resolve("ImmunizationScheduleViewModelAssembler.java"));

        assertThat(controller)
                .doesNotContain("EctSessionBean")
                .contains("EncounterPatientContext.requireDemographicNo(request)")
                .contains("HttpStatus.BAD_REQUEST");
        assertThat(assembler)
                .doesNotContain("EctSessionBean")
                .contains("security.isAllowedAccessToPatientRecord(user, Integer.valueOf(demoNo))")
                .contains("demographicManager.getDemographic(user, demoNo)");
        assertThat(assembler.indexOf("isAllowedAccessToPatientRecord("))
                .isLessThan(assembler.indexOf("getDemographic("));
    }

    @Test
    @DisplayName("should post the patient of a delete or restore under the name the redisplayed schedule reads")
    void shouldPostDemographicNo_fromScheduleMutationForm() throws IOException {
        String source = source(PAGES.resolve("Schedule.jsp"));
        int start = source.indexOf("<form id=\"scheduleMutationForm\"");
        int end = source.indexOf("</form>", start);
        assertThat(start).isNotNegative();
        assertThat(end).isGreaterThan(start);

        assertThat(source.substring(start, end))
                .contains("<input type=\"hidden\" name=\"demographic_no\" value=\"${carlos:forHtmlAttribute(page.demoNo())}\"/>")
                .doesNotContain("name=\"demoNo\"");
    }

    @Test
    @DisplayName("should name the schedule's own patient in the window that records a dose")
    void shouldHeadDoseWindow_withTheSchedulesPatient() throws IOException {
        assertThat(source(PAGES.resolve("Schedule.jsp")))
                .contains("data-demo-no=\"${carlos:forHtmlAttribute(page.demoNo())}\"");
        assertThat(source(JS))
                .contains("'&demographic_no=' + encodeURIComponent(demoNo)");
        assertThat(source(JAVA.resolve("ImmunizationWindowController.java")))
                .doesNotContain("EctSessionBean")
                .contains("Integer patient = patients.require(request, user);")
                .contains("viewModels.assembleScheduleEdit(user, patient, node, request.getParameter(\"name\"))");
        assertThat(source(JAVA.resolve("ImmunizationScheduleViewModelAssembler.java")))
                .contains("if (headerPatientNo != null)")
                .contains("requirePatient(user, String.valueOf(headerPatientNo))");
        assertThat(source(PAGES.resolve("ScheduleEdit.jsp")))
                .contains("<c:if test=\"${page.hasHeaderPatient()}\">${carlos:forHtmlContent(page.patientLastName())}");
    }

    @Test
    @DisplayName("should default the provider who gave a dose to the logged-in provider")
    void shouldDefaultGivenByProvider_toLoggedInProvider() throws IOException {
        assertThat(source(JAVA.resolve("ImmunizationScheduleViewModelAssembler.java")))
                .contains("user.getLoggedInProviderNo()");
        assertThat(source(PAGES.resolve("ScheduleEdit.jsp")))
                .contains("data-default-provider=\"${carlos:forHtmlAttribute(page.loggedInProviderNo())}\"");
        assertThat(source(JS))
                .contains("defaultProviderNo = root.dataset.defaultProvider || '';")
                .contains("frm.provider.value = defaultProviderNo;");
    }
}
