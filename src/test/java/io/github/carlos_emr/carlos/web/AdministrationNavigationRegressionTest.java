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
package io.github.carlos_emr.carlos.web;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression coverage for Administration navigation entries that should not be
 * visible unless the linked action can authorize the current user.
 *
 * @since 2026-05-19
 */
@DisplayName("Administration navigation regression tests")
@Tag("unit")
@Tag("admin")
class AdministrationNavigationRegressionTest {

    private static final Path LEFT_NAV = Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf");
    private static final Path ADMIN_HOME = Path.of("src/main/webapp/WEB-INF/jsp/administration/index.jsp");

    private static final List<Path> ADMIN_NAV_FILES = List.of(
            Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf"),
            Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp"));

    private static final List<String> ADMIN_BILLING_WRITE_LINKS = List.of(
            "/billing/CA/ON/ViewBenefitScheduleUpload",
            "/billing/CA/ON/AddEditServiceCode",
            "/billing/CA/ON/ViewBillingONEditPrivateCode",
            "/admin/GstControl",
            "/admin/GstReport",
            "/billing/CA/ON/ManageBillingLocation",
            "/billing/CA/ON/BillingONUpload",
            "/billing/CA/ON/moveMOHFiles");

    @Test
    @DisplayName("Ontario billing admin links should require billing write privilege")
    void shouldRequireBillingWritePrivilege_forOntarioBillingAdminLinks() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            String jsp = Files.readString(navFile);

            for (String link : ADMIN_BILLING_WRITE_LINKS) {
                assertLinkGuardedBy(jsp, link, "_admin.billing", "w");
            }
        }
    }

    @Test
    @DisplayName("Administration navigation should not link the removed Survey Manager route")
    void shouldNotLinkSurveyManager_inAdministrationNavigation() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            assertThat(Files.readString(navFile))
                    .as("%s must not link the unmapped /SurveyManager route (issue #4563)", navFile)
                    .doesNotContain("SurveyManager");
        }
    }

    @Test
    @DisplayName("Lab forwarding link should require lab write privilege")
    void shouldRequireLabWritePrivilege_forLabForwardingLink() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            assertLinkGuardedBy(Files.readString(navFile), "/admin/labForwardingRules", "_lab", "w");
        }
    }

    @Test
    @DisplayName("Data Management guards both chart and form exports with the destination access check")
    void shouldGuardBothExportLinks_withTheCdsExportPageCheck() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            String jsp = Files.readString(navFile);
            assertThat(jsp).as(navFile.toString()).doesNotContain("/demographic/DemographicExport", "/demographic/eRourkeExport");
            int guard = jsp.indexOf("<% if (CdsExportWebService.mayOpen(");
            assertThat(guard).as("The export links require the same rights as their destinations").isNotNegative();
            int end = jsp.indexOf("<% } %>", guard);
            assertThat(end).isGreaterThan(guard);
            for (String link : List.of("/form/cdsExport", "/form/exportForms")) {
                assertThat(jsp).as(navFile.toString()).containsOnlyOnce(link);
                assertLinkGuardedBy(jsp, link, "_admin,_admin.backup", "r");
                assertThat(jsp.substring(guard, end)).contains(link);
            }
        }
    }

    @Test
    @DisplayName("Both chart toolbars open only the authorized CDS page and preselect via a fragment")
    void shouldOfferOnlyCds_forChartExports() throws IOException {
        var assembler = Path.of("src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil",
                "MasterRecordViewModelAssembler.java");
        assertThat(Files.readString(assembler))
                .containsOnlyOnce("CdsExportWebService.maySubmitFromChart(login, access, exports::submissionEnabled)");
        String link = "${pageContext.request.contextPath}/form/cdsExport#patient="
                + "${carlos:forUriComponent(requestScope.demographic.demographicNo)}";
        String button = "data-url=\"${carlos:forHtmlAttribute(cdsExportUrl)}\"";
        for (String name : List.of("edit.jsp", "edit-form-clinical.jsp")) {
            String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/demographic", name));
            assertThat(jsp).as(name).containsOnlyOnce(link).containsOnlyOnce(button)
                    .doesNotContain("/demographic/DemographicExport", "/demographic/eRourkeExport");
            int start = jsp.indexOf("<c:if test=\"${requestScope.masterRecord.cdsExportVisible}\">");
            assertThat(start).as(name).isNotNegative();
            int end = jsp.indexOf("</c:if>", start);
            assertThat(end).as(name).isGreaterThan(start);
            assertThat(jsp.substring(start, end)).as(name).containsSubsequence("var=\"cdsExportUrl\"", link, button);
        }
    }

    @Test
    @DisplayName("Group preference link should use an existing address")
    void shouldUseExistingAddress_forGroupPreferenceLink() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            String jsp = Files.readString(navFile);

            assertThat(jsp)
                    .as(navFile + " should not link to the unmapped lowercase plural route")
                    .doesNotContain("/admin/groupPreferences")
                    .contains("/admin/GroupPreference");
        }

        assertThat(PageRoutes.has("/admin/GroupPreference")).isTrue();
    }

    @Test
    @DisplayName("Group preference link should be offered only to the _admin writers its action admits")
    void shouldOfferGroupPreferenceLink_onlyToAdminWriters() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            assertLinkGuardedBy(Files.readString(navFile), "/admin/GroupPreference", "_admin", "w");
        }
        assertThat(PageRoutes.of("/admin/GroupPreference").flags()).contains("right:_admin:w");
    }

    @Test
    @DisplayName("Appointment type link should be offered only to the schedule or full admin writers its action admits")
    void shouldOfferAppointmentTypeLink_onlyToScheduleOrAdminWriters() throws IOException {
        String role = "roleName=\"${sessionScope.userrole},${sessionScope.user}\"";

        String nav = Files.readString(LEFT_NAV);
        int navLink = nav.indexOf("/appointment/appointmentTypeAction");
        int navTest = nav.lastIndexOf("<c:if test=\"${canEditAppointmentTypes}\">", navLink);
        int navReset = nav.lastIndexOf("<c:set var=\"canEditAppointmentTypes\" value=\"${false}\" />", navTest);
        assertThat(navReset).as("leftNav.jspf should reset the flag before its checks").isNotNegative();
        assertThat(navTest).as("leftNav.jspf should test the flag before the link").isGreaterThan(navReset);
        assertThat(nav.indexOf("</c:if>", navLink)).as("leftNav.jspf should close the flag test after the link")
                .isPositive();
        assertThat(nav.substring(navReset, navTest))
                .contains("<security:oscarSec " + role + " objectName=\"_admin.schedule\" rights=\"w\">"
                        + "<c:set var=\"canEditAppointmentTypes\" value=\"${true}\" />")
                .contains("<security:oscarSec " + role + " objectName=\"_admin\" rights=\"w\">"
                        + "<c:set var=\"canEditAppointmentTypes\" value=\"${true}\" />")
                .doesNotContainPattern("objectName=\"[^\"]*,");
        assertThat(nav.substring(navReset, navTest).split("<security:oscarSec", -1)).hasSize(3);

        String legacy = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp"));
        int link = legacy.indexOf("/appointment/appointmentTypeAction");
        int test = legacy.lastIndexOf("<% if (canEditAppointmentTypes) { %>", link);
        int reset = legacy.lastIndexOf("<% boolean canEditAppointmentTypes = false; %>", test);
        assertThat(reset).as("admin.jsp should reset the flag before its checks").isNotNegative();
        assertThat(test).as("admin.jsp should test the flag before the link").isGreaterThan(reset);
        assertThat(legacy.substring(reset, test))
                .contains("<security:oscarSec " + role
                        + " objectName=\"_admin.schedule\" rights=\"w\"><% canEditAppointmentTypes = true; %>")
                .contains("<security:oscarSec " + role
                        + " objectName=\"_admin\" rights=\"w\"><% canEditAppointmentTypes = true; %>")
                .doesNotContainPattern("objectName=\"[^\"]*,");
        assertThat(legacy.indexOf("<% } %>", link)).as("admin.jsp should close the flag test after the link")
                .isPositive();
        assertThat(PageRoutes.of("/appointment/appointmentTypeAction").flags()).contains("right:_admin.schedule,_admin:w");
    }

    @Test
    @DisplayName("Administration index should not render Help or About header controls")
    void shouldNotRenderHelpOrAboutControls_forAdministrationIndex() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/administration/index.jsp"));

        assertThat(jsp)
                .doesNotContain("global.help")
                .doesNotContain("global.about")
                .doesNotContain("UserPropertyDAO")
                .doesNotContain("resource_helpHtml")
                .doesNotContain("resourcebaseurl")
                .doesNotContain("/encounter/ViewAbout");
        assertThat(jsp)
                .contains("id=\"dynamic-content\"")
                .contains("admin.admin.unlockAcct");
    }

    @Test
    @DisplayName("Administration home link should preserve focused schedule navigation")
    void shouldPreserveScheduleNavigation_forAdministrationHomeLink() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf"));

        assertThat(jsp)
                .contains("href=\"${ctx}/administration${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}\"")
                .doesNotContain("href=\"${ctx}/administration?scheduleNav=1\"");
    }

    @Test
    @DisplayName("Manage eForms links should preserve focused schedule navigation")
    void shouldPreserveScheduleNavigation_forManageEFormsLinks() throws IOException {
        for (Path jspPath : List.of(
                Path.of("src/main/webapp/WEB-INF/jsp/administration/index.jsp"),
                Path.of("src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf"))) {
            String jsp = Files.readString(jspPath);

            assertThat(jsp)
                    .contains("/eform/efmformmanager${param.scheduleNav eq '1' ? '?scheduleNav=1' : ''}")
                    .doesNotContain("/eform/efmformmanager?scheduleNav=1\"");
        }
    }

    @Test
    @DisplayName("Ontario workqueue navigation should admit either consultation or eReferral readers")
    void shouldOfferOntarioWorkqueue_forEitherClinicalReadPrivilege() throws IOException {
        String nav = Files.readString(LEFT_NAV);
        String allow = "<c:set var=\"canViewEReferralWorkqueue\" value=\"${true}\" />";
        assertThat(nav).containsOnlyOnce("/ereferral/viewWorkqueue").containsSubsequence(
                "<c:set var=\"canViewEReferralWorkqueue\" value=\"${false}\" />",
                "<oscar:oscarPropertiesCheck property=\"billregion\" value=\"ON\">",
                "objectName=\"_con\" rights=\"r\">" + allow + "</security:oscarSec>",
                "objectName=\"_ereferral\" rights=\"r\">" + allow + "</security:oscarSec>",
                "</oscar:oscarPropertiesCheck>",
                "<c:if test=\"${canSeeEReferralNav or canViewEReferralWorkqueue}\">",
                "<c:if test=\"${ontarioReferralNav}\">",
                "<c:if test=\"${canViewEReferralWorkqueue}\">",
                "/ereferral/viewWorkqueue", "</c:if>");
    }

    @Test
    @DisplayName("Manage Flowsheets link should follow the action's per-object read gate")
    void shouldGuardManageFlowsheetsLink_withPerObjectReadChecks() throws IOException {
        // ManageFlowsheetsController opens the list for read on any of these (issue #4623); the page
        // itself offers enable/disable and upload only to a writer.
        assertEntryGuardedByEachObject(Files.readString(LEFT_NAV), "/admin/ManageFlowsheets",
                "canViewFlowsheets", "r", "_admin", "_admin.misc", "_admin.flowsheet");
    }

    @Test
    @DisplayName("Assign Role/Rights to Object entries should follow the action's per-object write gate")
    void shouldGuardRoleRightsEntries_withPerObjectWriteChecks() throws IOException {
        assertEntryGuardedByEachObject(Files.readString(LEFT_NAV), "/admin/ProviderPrivilege",
                "canManageRoleRights", "w", "_admin", "_admin.userAdmin");
        assertEntryGuardedByEachObject(Files.readString(ADMIN_HOME), "/admin/ProviderPrivilege",
                "canAssignRoleRights", "w", "_admin", "_admin.userAdmin");
    }

    @Test
    @DisplayName("Document Description Template link should follow the page gate's per-object read rule")
    void shouldGuardDocumentDescriptionTemplateLink_withPerObjectReadChecks() throws IOException {
        // DocumentDescriptionTemplateController opens the clinic-wide list for read on either
        // object (issue #5057); _admin.document gates nothing else, so the menu offers it alone too.
        assertEntryGuardedByEachObject(Files.readString(LEFT_NAV), "/admin/DisplayDocumentDescriptionTemplate?setDefault=true",
                "canOpenDocumentDescriptionTemplates", "r", "_admin", "_admin.document");
    }

    @Test
    @DisplayName("System Management section should open for read on any of its objects, each checked alone")
    void shouldGateSystemManagementSection_withPerObjectReadChecks() throws IOException {
        assertEntryGuardedByEachObject(Files.readString(LEFT_NAV), "admin.admin.SystemManagement",
                "canSeeSystemManagement", "r", "_admin", "_admin.measurements", "_admin.document",
                "_admin.flowsheet", "_admin.misc", "_admin.userAdmin",
                "_admin.systemMessage", "_admin.programs");
    }

    @Test
    @DisplayName("Assign Role/Rights to Object page should admit the same write grants as its action")
    void shouldAdmitRoleRightsPage_forWriteOnEitherObject() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/providerPrivilege.jsp"));
        String gate = jsp.substring(0, jsp.indexOf("if (!authed)"));

        // Deny by default; each object's write grant admits on its own, as in RoleController#showPrivileges.
        assertThat(gate)
                .contains("boolean authed = false;")
                .contains("<security:oscarSec roleName=\"<%=roleName$%>\" objectName=\"_admin\" rights=\"w\">")
                .contains("<security:oscarSec roleName=\"<%=roleName$%>\" objectName=\"_admin.userAdmin\" rights=\"w\">")
                .doesNotContain("rights=\"*\"")
                .doesNotContainPattern("objectName=\"[^\"]*,");
    }

    /**
     * The user search pages repeat their action's read check. Each once asked for the legacy
     * {@code "*"} right on {@code _admin,_admin.userAdmin}, which only full access holds, so a
     * delegated user administrator (for example {@code _admin.userAdmin} write) passed the action
     * and the Administration menu and was then sent to the security error page.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "securitysearchrecordshtm.jsp, /admin/ViewSecuritySearchRecordsHtm",
            "providersearchrecordshtm.jsp, /admin/ViewProviderSearchRecordsHtm",
            "providersearchresults.jsp, /admin/ViewProviderSearchResults"})
    @DisplayName("User search pages should admit the same read grants as their actions")
    void shouldAdmitUserSearchPage_forReadOnEitherObject(String page, String address) throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/" + page));
        int check = jsp.indexOf("if (!authed)");
        assertThat(check).as(page + " should end its page check with the authed test").isPositive();
        String gate = jsp.substring(0, check);

        // Deny by default; each object's read grant admits on its own, as in the action.
        assertThat(gate)
                .contains("boolean authed = false;")
                .contains("<security:oscarSec roleName=\"<%=roleName$%>\" objectName=\"_admin\" rights=\"r\">")
                .contains("<security:oscarSec roleName=\"<%=roleName$%>\" objectName=\"_admin.userAdmin\" rights=\"r\">")
                .doesNotContainPattern("objectName=\"[^\"]*,");
        assertThat(jsp.substring(check, jsp.indexOf("%>", check)))
                .contains("response.sendRedirect(request.getContextPath() + \"/securityError?type=_admin&type=_admin.userAdmin\");")
                .contains("return;");

        assertThat(PageRoutes.of(address).flags())
                .as(address + " should admit read on either object, the grants its page repeats")
                .contains("right:_admin,_admin.userAdmin:r");
    }

    /** A page that only draws has no check of its own, so nothing in it can be narrower than its action. */
    @ParameterizedTest(name = "{0}")
    @CsvSource("securitysearchresults.jsp, /admin/SecuritySearchResults")
    @DisplayName("User search pages that only draw should leave the check to their actions")
    void shouldLeaveTheCheckToTheAction_onAUserSearchPageThatOnlyDraws(String page, String address) throws IOException {
        assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/" + page)))
                .doesNotContain("oscarSec", "securityError", "hasPrivilege");
        assertThat(PageRoutes.of(address).flags())
                .as(address + " should admit read on either object")
                .contains("right:_admin,_admin.userAdmin:r");
    }

    @Test
    @DisplayName("No page should ask for the legacy * right, which only full access holds")
    void shouldNotAskForLegacyStarRight_onAnyPage() throws IOException {
        // OscarRoleObjectPrivilege matches "*" only for an x (full access) grant, so the spelling
        // reads as "any right" but refuses every read, update and write grant. Name the right.
        Pattern starRight = Pattern.compile("rights\\s*=\\s*[\"']\\*[\"']");
        List<String> pages;
        try (Stream<Path> files = Files.walk(Path.of("src/main/webapp"))) {
            pages = files.filter(Files::isRegularFile)
                    .filter(path -> path.toString().matches(".*\\.(?:jspf?|tagf?)$"))
                    .filter(path -> {
                        try {
                            return starRight.matcher(Files.readString(path)).find();
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .map(Path::toString)
                    .sorted()
                    .toList();
        }
        assertThat(pages).as("pages that ask for rights=\"*\"").isEmpty();
    }

    @Test
    @DisplayName("Schedule Administration link should check each admin object on its own")
    void shouldGateScheduleAdministrationLink_withPerObjectReadChecks() throws IOException {
        String gate = Files.readString(Path.of("src/main/webapp/WEB-INF/jspf/administration-menu-gate.jspf"));
        String assembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/provider/web/MainMenuViewModelAssembler.java"));
        String mainMenu = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/provider/mainMenu.jsp"));
        String mainMenuItems = Files.readString(Path.of("src/main/webapp/WEB-INF/tags/provider/mainMenuItems.tag"));
        String apptDay = Files.readString(
                Path.of("src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminday.jsp"));

        assertThat(gate).contains("<c:remove var=\"canOpenAdministration\" scope=\"page\"/>")
                .contains("<jsp:include page=\"/provider/AdministrationMenuGate\"/>");
        assertThat(mainMenu).contains("<jsp:include page=\"/provider/MainMenuFragment\"/>");
        assertThat(assembler)
                .contains("rights.hasPrivilege(user, objectName, SecurityInfoManager.READ, null)")
                .doesNotContain("objectName=\"_admin,_admin.userAdmin,_admin.schedule");

        // Everyone the Administration shell admits must be offered the link that opens it.
        String right = PageRoutes.of("/administration").flags().stream().filter(flag -> flag.startsWith("right:")).findFirst().orElseThrow();
        assertThat(right).endsWith(":r");
        List<String> admitted = List.of(right.split(":")[1].split(","));
        for (String objectName : admitted) {
            assertThat(assembler)
                    .as("MainMenuViewModelAssembler should check %s on its own", objectName)
                    .contains("\"" + objectName + "\"");
        }
        assertThat(admitted).as("objects admitted by AdministrationController").contains("_admin").hasSizeGreaterThan(1);

        int menuLink = mainMenuItems.indexOf("id=\"admin-panel\"");
        assertThat(menuLink).as("mainMenuItems.tag should offer the Administration link").isNotNegative();
        int menuTest = mainMenuItems.lastIndexOf("<c:if test=\"${menu.canOpenAdministration}\">", menuLink);
        assertThat(menuTest).isNotNegative();
        assertThat(mainMenuItems.indexOf("</c:if>", menuLink)).isPositive();

        int apptLink = apptDay.indexOf("id=\"admin-panel\"");
        assertThat(apptLink).as("appointmentprovideradminday.jsp should offer the Administration link").isNotNegative();
        int apptTest = apptDay.lastIndexOf("<c:if test=\"${page.canOpenAdministration}\">", apptLink);
        assertThat(apptTest).isNotNegative();
        assertThat(apptDay.indexOf("</c:if>", apptLink)).isPositive();
        assertThat(apptDay).doesNotContain("objectName=\"_admin,_admin.userAdmin,_admin.schedule");
        String dayAssembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/provider/web/ScheduleDayViewModelAssembler.java"));
        assertThat(dayAssembler).contains("mainMenuViewModelAssembler.assemble(request, user)");
    }

    /**
     * Asserts that {@code entry} sits inside {@code <c:if test="${flag}">} and that the flag is set only
     * by one single-object {@code oscarSec} check per object. A comma-separated objectName list keeps
     * ONE privilege per role across its objects, so one object's row could mask another's grant.
     */
    private static void assertEntryGuardedByEachObject(String jsp, String entry, String flag, String rights,
                                                       String... objectNames) {
        int entryIndex = jsp.indexOf(entry);
        assertThat(entryIndex).as(entry + " should be present").isNotNegative();
        int reset = jsp.lastIndexOf("<c:set var=\"" + flag + "\" value=\"${false}\" />", entryIndex);
        int test = jsp.lastIndexOf("<c:if test=\"${" + flag + "}\">", entryIndex);
        assertThat(reset).as(entry + " should be preceded by a reset of " + flag).isNotNegative();
        assertThat(test).as(entry + " should be inside <c:if test=\"${" + flag + "}\">").isGreaterThan(reset);
        assertThat(jsp.indexOf("</c:if>", test)).as(entry + " should be inside the " + flag + " block")
                .isGreaterThan(entryIndex);

        String gate = jsp.substring(reset, test);
        for (String objectName : objectNames) {
            assertThat(gate)
                    .as("%s gate should check %s on its own", flag, objectName)
                    .containsPattern("<security:oscarSec roleName=\"(?:<%=roleName\\$%>|\\$\\{sessionScope\\.userrole\\},\\$\\{sessionScope\\.user\\})\" objectName=\""
                            + Pattern.quote(objectName) + "\" rights=\"" + Pattern.quote(rights) + "\">");
        }
        assertThat(gate.split("<security:oscarSec", -1)).as(flag + " checks").hasSize(objectNames.length + 1);
        assertThat(gate).doesNotContainPattern("objectName=\"[^\"]*,");
    }

    @Test
    @DisplayName("the audit of eReferral and SMART applications should be offered to both administrators")
    void shouldOfferEReferralAuditLog_toThoseWhoMayReadIt() throws IOException {
        assertLinkGuardedBy(Files.readString(LEFT_NAV), "/admin/ereferral/viewAuditLog",
                "_admin.ereferral,_admin.smart", "r");

        assertThat(PageRoutes.has("/admin/ereferral/viewAuditLog")).isTrue();
    }

    private static void assertLinkGuardedBy(String jsp, String link, String objectName, String rights) {
        int linkIndex = jsp.indexOf(link);
        assertThat(linkIndex).as(link + " should be present in the Administration navigation").isNotNegative();

        int guardStart = jsp.lastIndexOf("<security:oscarSec", linkIndex);
        int guardEnd = jsp.indexOf("</security:oscarSec>", guardStart);

        assertThat(guardStart).as(link + " should have a preceding security guard").isNotNegative();
        assertThat(guardEnd).as(link + " should be inside a security guard").isGreaterThan(linkIndex);
        assertThat(jsp.substring(guardStart, linkIndex))
                .contains("objectName=\"" + objectName + "\"")
                .contains("rights=\"" + rights + "\"");
    }
}
