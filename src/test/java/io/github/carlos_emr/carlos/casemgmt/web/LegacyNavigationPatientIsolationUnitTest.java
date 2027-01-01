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
 * Pins the legacy case-management navigation ({@code navigation.jsp}, the left column of
 * {@code encounterLayout.jsp} and the {@code casemgmt/ViewNavigation} fragment) to the patient its
 * own request names (issue #4673).
 *
 * <p>The page used to copy the login-wide {@code EctSessionBean} into a session-wide
 * {@code casemgmt_bean} whenever {@code Index2.jsp} had flagged a new chart entry, and built
 * every link (Master, Billing, Prescriptions, Consultations, Immunizations, forms, messages,
 * ticklers, labs) from that copy, so a navigation rendered for A after B's chart was entered
 * linked to B. Its Immunizations links named no patient at all and relied on the same bean.</p>
 *
 * @since 2026-10-16
 */
@DisplayName("Legacy case-management navigation patient isolation")
@Tag("unit")
@Tag("casemgmt")
class LegacyNavigationPatientIsolationUnitTest extends CarlosUnitTestBase {

    private static final Path WEBAPP = Path.of(System.getProperty("basedir", ""))
            .toAbsolutePath().resolve("src/main/webapp/WEB-INF/jsp");
    private static final Pattern JSP_COMMENT = Pattern.compile("<%--.*?--%>", Pattern.DOTALL);
    private static final Pattern JAVA_LINE_COMMENT = Pattern.compile("(?m)^\\s*//.*$");
    private static final Pattern HTML_COMMENT = Pattern.compile("<!--.*?-->", Pattern.DOTALL);

    /** Executable source: JSP, HTML and full-line Java comments explain intent, not behaviour. */
    private static String source(String page) throws IOException {
        String jsp = Files.readString(WEBAPP.resolve(page), StandardCharsets.UTF_8);
        String withoutJsp = JAVA_LINE_COMMENT.matcher(JSP_COMMENT.matcher(jsp).replaceAll("")).replaceAll("");
        return HTML_COMMENT.matcher(withoutJsp).replaceAll("");
    }

    private static final Path JAVA_DIR = Path.of(System.getProperty("basedir", ""))
            .toAbsolutePath().resolve("src/main/java/io/github/carlos_emr/carlos/casemgmt/web");

    private static String assemblerSource() throws IOException {
        return Files.readString(JAVA_DIR.resolve("ClassicChartViewModelAssembler.java"), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("should build the navigation from the request's own patient, never a session copy of another chart")
    void shouldBuildNavigation_fromTheRequestPatient() throws IOException {
        String jsp = source("casemgmt/navigation.jsp");
        String assembler = assemblerSource();

        assertThat(jsp)
                .doesNotContain("getAttribute(\"EctSessionBean\")")
                .doesNotContain("casemgmt_bean_flag")
                .doesNotContain("\"casemgmt_bean\"");
        assertThat(assembler)
                .doesNotContain("getAttribute(\"EctSessionBean\")")
                .doesNotContain("casemgmt_bean_flag")
                .doesNotContain("\"casemgmt_bean\"")
                .contains("EctSessionBean bean = EncounterPatientContext.entryOrLoggedIn(request, user, patientNo);")
                .contains("Demographic chartPatient = demographicManager.getDemographic(user, patientNo);");
        assertThat(assembler.indexOf("demographicManager.getDemographic(user, patientNo)"))
                .isLessThan(assembler.indexOf("new ClassicChartViewModel.NavigationData("));
    }

    @Test
    @DisplayName("should open the immunization schedule of this chart's patient")
    void shouldNameThePatient_inImmunizationLinks() throws IOException {
        String assembler = assemblerSource();

        assertThat(assembler)
                .doesNotContain("/encounter/immunization/loadSchedule')")
                .contains("LocalAddress.of(\"/encounter/immunization/loadSchedule\")")
                .contains(".with(\"demographic_no\", patientNo)");
    }

    @Test
    @DisplayName("should encode the patient's, user's and measurement groups' names wherever the navigation writes them")
    void shouldEncodeFreeTextNames_inNavigation() throws IOException {
        String jsp = source("casemgmt/navigation.jsp");

        assertThat(jsp)
                .doesNotContainPattern("<%=\\s*bean\\.patient(Last|First)Name")
                .doesNotContain("userName=<%=bean.userName%>")
                .doesNotContain("<option value=\"<%=tmp%>\"><%=tmp %>")
                .contains("<option value=\"${carlos:forHtmlAttribute(group.value())}\"><carlos:encode value=\"${group.label()}\"/></option>");
    }

    @Test
    @DisplayName("should expose navigation links from the immutable ClassicChartViewModel")
    void shouldExposeRequestBean_toTheNavigationLinks() throws IOException {
        String jsp = source("casemgmt/navigation.jsp");

        assertThat(jsp)
                .contains("<c:set var=\"nav\" value=\"${page.navigation()}\"/>")
                .contains("data-patient=\"${carlos:forHtmlAttribute(nav.demographicNo())}\"");
    }

    @Test
    @DisplayName("should list only this patient's messages, encoded, and only to a user who may read messages")
    void shouldListOwnPatientsMessages_inMessengerSelect() throws IOException {
        String jsp = source("casemgmt/navigation.jsp");
        String assembler = assemblerSource();

        assertThat(jsp)
                .doesNotContain("items=\"casemgmt_msgBeans\"")
                .doesNotContain("casemgmt_msgBeans}")
                .contains("<c:forEach var=\"cmb\" items=\"${nav.messageOptions()}\">")
                .contains("<option value=\"${carlos:forHtmlAttribute(cmb.value())}\"><carlos:encode value=\"${cmb.label()}\"/></option>");
        assertThat(assembler)
                .contains("securityInfoManager.hasPrivilege(user, \"_msg\", SecurityInfoManager.READ, null)")
                .contains("caseManagementManager.getMsgBeans(Integer.valueOf(patientNo))");
    }

    @Test
    @DisplayName("should no longer flag chart entries for a session-wide navigation copy")
    void shouldNotFlagSessionNavigationCopy_whenEnteringChart() throws IOException {
        assertThat(source("encounter/Index2.jsp")).doesNotContain("casemgmt_bean_flag");
    }
}
