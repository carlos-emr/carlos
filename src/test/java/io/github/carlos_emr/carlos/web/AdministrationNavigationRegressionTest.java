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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.web.AdminMenuViewModel;
import io.github.carlos_emr.carlos.admin.web.AdminMenuViewModelAssembler;
import io.github.carlos_emr.carlos.admin.web.AdministrationIndexViewModel;
import io.github.carlos_emr.carlos.admin.web.AdministrationIndexViewModelAssembler;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Regression coverage for Administration navigation entries that should not be
 * visible unless the linked action can authorize the current user.
 *
 * @since 2026-05-19
 */
@DisplayName("Administration navigation regression tests")
@Tag("unit")
@Tag("admin")
@ResourceLock("io.github.carlos_emr.CarlosProperties")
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
            String regionGuard = navFile.equals(LEFT_NAV) ? "${page.billRegionOn}" : "${page.onBilling}";

            for (String link : ADMIN_BILLING_WRITE_LINKS) {
                assertLinkInsideCondition(jsp, link, regionGuard, "${page.canWriteAdminBilling}");
            }
        }
        assertThat(assembleLeftNav(rightsWith("_admin.billing:w")).canWriteAdminBilling()).isTrue();
        assertThat(assembleLeftNav(rightsWith("_admin.billing:r")).canWriteAdminBilling()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin:w")).canWriteAdminBilling()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin.billing:w")).canWriteAdminBilling()).isTrue();
        assertThat(assembleAdminMenu(rightsWith("_admin.billing:r")).canWriteAdminBilling()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin:w")).canWriteAdminBilling()).isFalse();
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
    @DisplayName("Administration navigation should link only to the MCEDT Mailbox route")
    void shouldLinkOnlyMcedtMailbox_inAdministrationNavigation() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            assertThat(Files.readString(navFile))
                    .as("%s must link to /mcedt/kaimcedt without the retired /mcedt/mcedt toggle", navFile)
                    .contains("/mcedt/kaimcedt")
                    .doesNotContain("/mcedt/mcedt")
                    .doesNotContain("mcedtMailboxEnabled");
        }
    }

    @Test
    @DisplayName("Lab forwarding link should require lab write privilege")
    void shouldRequireLabWritePrivilege_forLabForwardingLink() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            assertLinkInsideCondition(Files.readString(navFile), "/admin/labForwardingRules", "${page.canWriteLab}");
        }
        assertThat(assembleLeftNav(rightsWith("_lab:w")).canWriteLab()).isTrue();
        assertThat(assembleLeftNav(rightsWith("_lab:r")).canWriteLab()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin:w")).canWriteLab()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_lab:w")).canWriteLab()).isTrue();
        assertThat(assembleAdminMenu(rightsWith("_lab:r")).canWriteLab()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin:w")).canWriteLab()).isFalse();
    }

    @Test
    @DisplayName("Data Management guards both chart and form exports with the destination access check")
    void shouldGuardBothExportLinks_withTheCdsExportPageCheck() throws IOException {
        for (Path navFile : ADMIN_NAV_FILES) {
            String jsp = Files.readString(navFile);
            String sectionGuard = navFile.equals(LEFT_NAV)
                    ? "${page.canSeeDataManagement}"
                    : "${page.showDataManagement}";
            assertThat(jsp).as(navFile.toString()).doesNotContain("/demographic/DemographicExport", "/demographic/eRourkeExport");
            String openTag = "<c:if test=\"${page.canOpenCdsExport}\">";
            int guard = jsp.indexOf(openTag);
            assertThat(guard).as("The export links require the same rights as their destinations").isNotNegative();
            int end = findMatchingCIfClose(jsp, guard + openTag.length());
            assertThat(end).isGreaterThan(guard);
            for (String link : List.of("/form/cdsExport", "/form/exportForms")) {
                assertThat(jsp).as(navFile.toString()).containsOnlyOnce(link);
                assertLinkInsideCondition(jsp, link, sectionGuard, "${page.canOpenCdsExport}");
                assertThat(jsp.substring(guard, end)).contains(link);
            }
        }
        assertThat(assembleLeftNav(rightsWith("_admin:r")).canSeeDataManagement()).isTrue();
        assertThat(assembleLeftNav(rightsWith("_admin.backup:r")).canSeeDataManagement()).isTrue();
        assertThat(assembleLeftNav(rightsWith()).canSeeDataManagement()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin:r")).canOpenCdsExport()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_demographic:r", "_admin:r")).canOpenCdsExport()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin:w")).canOpenCdsExport()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_demographic:r", "_admin:w")).canOpenCdsExport()).isTrue();
        assertThat(assembleLeftNav(rightsWith("_demographic:r", "_cds_export:w")).canOpenCdsExport()).isTrue();

        assertThat(assembleAdminMenu(rightsWith("_admin:r")).showDataManagement()).isTrue();
        assertThat(assembleAdminMenu(rightsWith("_admin.backup:r")).showDataManagement()).isTrue();
        assertThat(assembleAdminMenu(rightsWith()).showDataManagement()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin:r")).canOpenCdsExport()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_demographic:r", "_admin:r")).canOpenCdsExport()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin:w")).canOpenCdsExport()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_demographic:r", "_admin:w")).canOpenCdsExport()).isTrue();
        assertThat(assembleAdminMenu(rightsWith("_demographic:r", "_cds_export:w")).canOpenCdsExport()).isTrue();
    }

    @Test
    @DisplayName("Both chart toolbars open only the authorized CDS page and preselect via a fragment")
    void shouldOfferOnlyCds_forChartExports() throws IOException {
        var assembler = Path.of("src/main/java/io/github/carlos_emr/carlos/demographic/pageUtil",
                "MasterRecordViewModelAssembler.java");
        assertThat(Files.readString(assembler))
                .containsOnlyOnce("CdsExportWebService.maySubmitFromChart(login, access, exports::submissionEnabled)");
        String link = "${pageContext.request.contextPath}/form/cdsExport#patient="
                + "${carlos:forUriComponent(editPage.demographicNo)}";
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
        assertLinkInsideCondition(Files.readString(LEFT_NAV), "/admin/GroupPreference",
                "${page.billRegionOn and page.canWriteAdmin}");
        assertLinkInsideCondition(Files.readString(ADMIN_NAV_FILES.get(1)), "/admin/GroupPreference",
                "${page.canWriteAdmin}");
        assertThat(assembleLeftNav(rightsWith("_admin:w")).canWriteAdmin()).isTrue();
        assertThat(assembleLeftNav(rightsWith("_admin:r")).canWriteAdmin()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin.schedule:w")).canWriteAdmin()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin:w")).canWriteAdmin()).isTrue();
        assertThat(assembleAdminMenu(rightsWith("_admin:r")).canWriteAdmin()).isFalse();
        assertThat(assembleAdminMenu(rightsWith("_admin.schedule:w")).canWriteAdmin()).isFalse();
        withBillRegion("ON", () -> assertThat(assembleLeftNav(rightsWith("_admin:w")).billRegionOn()).isTrue());
        withBillRegion("BC", () -> assertThat(assembleLeftNav(rightsWith("_admin:w")).billRegionOn()).isFalse());
        assertThat(PageRoutes.of("/admin/GroupPreference").flags()).contains("right:_admin:w");
    }

    @Test
    @DisplayName("Appointment type link should be offered only to the schedule or full admin writers its action admits")
    void shouldOfferAppointmentTypeLink_onlyToScheduleOrAdminWriters() throws IOException {
        String role = "roleName=\"${sessionScope.userrole},${sessionScope.user}\"";

        String nav = Files.readString(LEFT_NAV);
        String navAssembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/admin/web/AdministrationIndexViewModelAssembler.java"));
        int navLink = nav.indexOf("/appointment/appointmentTypeAction");
        int navTest = nav.lastIndexOf("<c:if test=\"${page.canEditAppointmentTypes}\">", navLink);
        assertThat(navTest).as("leftNav.jspf should guard appointmentTypeAction with page.canEditAppointmentTypes").isNotNegative();
        assertThat(nav.indexOf("</c:if>", navLink)).as("leftNav.jspf should close the flag test after the link")
                .isPositive();
        assertThat(navAssembler)
                .contains("boolean canEditAppointmentTypes = hasAny(user, SecurityInfoManager.WRITE, \"_admin.schedule\", \"_admin\");");

        String legacy = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/admin.jsp"));
        String legacyAssembler = Files.readString(
                Path.of("src/main/java/io/github/carlos_emr/carlos/admin/web/AdminMenuViewModelAssembler.java"));
        int link = legacy.indexOf("/appointment/appointmentTypeAction");
        int test = legacy.lastIndexOf("<c:if test=\"${page.canEditAppointmentTypes}\">", link);
        assertThat(test).as("admin.jsp should guard appointmentTypeAction with page.canEditAppointmentTypes").isNotNegative();
        assertThat(legacy.indexOf("</c:if>", link)).as("admin.jsp should close the flag test after the link")
                .isPositive();
        assertThat(legacyAssembler)
                .contains("hasAny(rights, user, SecurityInfoManager.WRITE, \"_admin.schedule\", \"_admin\")");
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
        assertThat(nav).containsOnlyOnce("/ereferral/viewWorkqueue");
        assertLinkInsideCondition(nav, "/ereferral/viewWorkqueue",
                "${page.canSeeEReferralSection}",
                "${page.ontarioReferralNav}",
                "${page.canViewEReferralWorkqueue}");
        withBillRegion("ON", () -> {
            AdministrationIndexViewModel con = assembleLeftNav(rightsWith("_con:r"));
            assertThat(con.ontarioReferralNav()).isTrue();
            assertThat(con.canViewEReferralWorkqueue()).isTrue();
            assertThat(con.canSeeEReferralSection()).isTrue();

            AdministrationIndexViewModel eref = assembleLeftNav(rightsWith("_ereferral:r"));
            assertThat(eref.ontarioReferralNav()).isTrue();
            assertThat(eref.canViewEReferralWorkqueue()).isTrue();
            assertThat(eref.canSeeEReferralSection()).isTrue();

            AdministrationIndexViewModel none = assembleLeftNav(rightsWith());
            assertThat(none.canViewEReferralWorkqueue()).isFalse();
            assertThat(none.canSeeEReferralSection()).isFalse();
        });
        withBillRegion("BC", () -> {
            AdministrationIndexViewModel bc = assembleLeftNav(rightsWith("_con:r", "_ereferral:r"));
            assertThat(bc.ontarioReferralNav()).isFalse();
            assertThat(bc.canViewEReferralWorkqueue()).isFalse();
            assertThat(bc.canSeeEReferralSection()).isFalse();
        });
    }

    @Test
    @DisplayName("Manage Flowsheets link should follow the action's per-object read gate")
    void shouldGuardManageFlowsheetsLink_withPerObjectReadChecks() throws IOException {
        // ManageFlowsheetsController opens the list for read on any of these (issue #4623); the page
        // itself offers enable/disable and upload only to a writer.
        assertLinkInsideCondition(Files.readString(LEFT_NAV), "/admin/ManageFlowsheets", "${page.canViewFlowsheets}");
        for (String objectName : List.of("_admin", "_admin.misc", "_admin.flowsheet")) {
            assertThat(assembleLeftNav(rightsWith(objectName + ":r")).canViewFlowsheets())
                    .as("canViewFlowsheets for %s read", objectName)
                    .isTrue();
        }
        assertThat(assembleLeftNav(rightsWith()).canViewFlowsheets()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin.document:r")).canViewFlowsheets()).isFalse();
    }

    @Test
    @DisplayName("Assign Role/Rights to Object entries should follow the action's per-object write gate")
    void shouldGuardRoleRightsEntries_withPerObjectWriteChecks() throws IOException {
        assertLinkInsideCondition(Files.readString(LEFT_NAV), "/admin/ProviderPrivilege",
                "${page.canAssignRoleRights}");
        assertLinkInsideCondition(Files.readString(ADMIN_HOME), "/admin/ProviderPrivilege",
                "${page.canAssignRoleRights}");
        for (String objectName : List.of("_admin", "_admin.userAdmin")) {
            assertThat(assembleLeftNav(rightsWith(objectName + ":w")).canAssignRoleRights())
                    .as("canAssignRoleRights for %s write", objectName)
                    .isTrue();
        }
        assertThat(assembleLeftNav(rightsWith("_admin:r", "_admin.userAdmin:r")).canAssignRoleRights()).isFalse();
        assertThat(assembleLeftNav(rightsWith()).canAssignRoleRights()).isFalse();
    }

    @Test
    @DisplayName("Document Description Template link should follow the page gate's per-object read rule")
    void shouldGuardDocumentDescriptionTemplateLink_withPerObjectReadChecks() throws IOException {
        // DocumentDescriptionTemplateController opens the clinic-wide list for read on either
        // object (issue #5057); _admin.document gates nothing else, so the menu offers it alone too.
        assertLinkInsideCondition(Files.readString(LEFT_NAV),
                "/admin/DisplayDocumentDescriptionTemplate?setDefault=true",
                "${page.canOpenDocumentDescriptionTemplates}");
        for (String objectName : List.of("_admin", "_admin.document")) {
            assertThat(assembleLeftNav(rightsWith(objectName + ":r")).canOpenDocumentDescriptionTemplates())
                    .as("canOpenDocumentDescriptionTemplates for %s read", objectName)
                    .isTrue();
        }
        assertThat(assembleLeftNav(rightsWith()).canOpenDocumentDescriptionTemplates()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin.misc:r")).canOpenDocumentDescriptionTemplates()).isFalse();
    }

    @Test
    @DisplayName("System Management section should open for read on any of its objects, each checked alone")
    void shouldGateSystemManagementSection_withPerObjectReadChecks() throws IOException {
        assertLinkInsideCondition(Files.readString(LEFT_NAV), "admin.admin.SystemManagement",
                "${page.canSeeSystemManagement}");
        for (String objectName : List.of("_admin", "_admin.measurements", "_admin.document",
                "_admin.flowsheet", "_admin.misc", "_admin.userAdmin",
                "_admin.systemMessage", "_admin.programs")) {
            assertThat(assembleLeftNav(rightsWith(objectName + ":r")).canSeeSystemManagement())
                    .as("canSeeSystemManagement for %s read", objectName)
                    .isTrue();
        }
        for (String objectName : List.of("_admin", "_admin.flowsheet")) {
            AdministrationIndexViewModel model = assembleLeftNav(rightsWith(objectName + ":w"));
            assertThat(model.canCreateFlowsheet()).as("canCreateFlowsheet for %s write", objectName).isTrue();
            assertThat(model.canSeeSystemManagement()).as("canSeeSystemManagement for %s write", objectName).isTrue();
        }
        assertThat(assembleLeftNav(rightsWith()).canSeeSystemManagement()).isFalse();
        assertThat(assembleLeftNav(rightsWith("_admin.reporting:r")).canSeeSystemManagement()).isFalse();
    }

    @Test
    @DisplayName("Assign Role/Rights to Object page should leave access checks to its action")
    void shouldAdmitRoleRightsPage_forWriteOnEitherObject() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/providerPrivilege.jsp"));

        assertThat(stripJspCommentsAndDirectives(jsp)).doesNotContain("<%");
        assertThat(jsp).doesNotContain("oscarSec", "securityError", "hasPrivilege");
        assertThat(PageRoutes.of("/admin/ProviderPrivilege").flags())
                .as("/admin/ProviderPrivilege should admit write on either object")
                .contains("right:_admin,_admin.userAdmin:w");
    }

    /**
     * The user search pages leave access enforcement to their controllers so nothing in the view
     * can repeat a narrower legacy {@code "*"} grant than the action accepts.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "securitysearchrecordshtm.jsp, /admin/ViewSecuritySearchRecordsHtm",
            "providersearchrecordshtm.jsp, /admin/ViewProviderSearchRecordsHtm",
            "providersearchresults.jsp, /admin/ViewProviderSearchResults"})
    @DisplayName("User search pages should leave read checks to their actions")
    void shouldAdmitUserSearchPage_forReadOnEitherObject(String page, String address) throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/" + page));

        assertThat(stripJspCommentsAndDirectives(jsp)).doesNotContain("<%");
        assertThat(jsp).doesNotContain("oscarSec", "securityError", "hasPrivilege");
        assertThat(PageRoutes.of(address).flags())
                .as(address + " should admit read on either object")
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

    @Test
    @DisplayName("the audit of eReferral and SMART applications should be offered to both administrators")
    void shouldOfferEReferralAuditLog_toThoseWhoMayReadIt() throws IOException {
        assertLinkInsideCondition(Files.readString(LEFT_NAV), "/admin/ereferral/viewAuditLog",
                "${page.canSeeEReferralSection}",
                "${page.ontarioReferralNav}",
                "${page.canSeeEReferralAuditLog}");

        withBillRegion("ON", () -> {
            AdministrationIndexViewModel eref = assembleLeftNav(rightsWith("_admin.ereferral:r"));
            assertThat(eref.canSeeEReferralAuditLog()).isTrue();
            assertThat(eref.ontarioReferralNav()).isTrue();
            assertThat(eref.canSeeEReferralSection()).isTrue();

            AdministrationIndexViewModel smart = assembleLeftNav(rightsWith("_admin.smart:r"));
            assertThat(smart.canSeeEReferralAuditLog()).isTrue();
            assertThat(smart.ontarioReferralNav()).isTrue();
            assertThat(smart.canSeeEReferralSection()).isTrue();

            assertThat(assembleLeftNav(rightsWith()).canSeeEReferralAuditLog()).isFalse();
        });
        withBillRegion("BC", () -> {
            AdministrationIndexViewModel bc = assembleLeftNav(rightsWith("_admin.ereferral:r", "_admin.smart:r"));
            assertThat(bc.canSeeEReferralAuditLog()).isFalse();
            assertThat(bc.ontarioReferralNav()).isFalse();
        });

        assertThat(PageRoutes.has("/admin/ereferral/viewAuditLog")).isTrue();
        assertThat(PageRoutes.of("/admin/ereferral/viewAuditLog").flags())
                .contains("right:_admin.ereferral,_admin.smart:r");
    }

    private static SecurityInfoManager rightsWith(String... grants) {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        Set<String> allowed = Set.of(grants);
        when(rights.hasPrivilege(any(LoggedInInfo.class), any(String.class), any(String.class), isNull(String.class)))
                .thenAnswer(invocation -> {
                    String objectName = invocation.getArgument(1);
                    String level = invocation.getArgument(2);
                    assertThat(objectName)
                            .as("navigation assemblers must check each security object on its own")
                            .doesNotContain(",");
                    return allowed.contains(objectName + ":" + level);
                });
        return rights;
    }

    private static AdministrationIndexViewModel assembleLeftNav(SecurityInfoManager rights) {
        return new AdministrationIndexViewModelAssembler(rights)
                .assemble(new MockHttpServletRequest(), new LoggedInInfo());
    }

    private static AdminMenuViewModel assembleAdminMenu(SecurityInfoManager rights) {
        return AdminMenuViewModelAssembler.assemble(rights, new LoggedInInfo(), null, null);
    }

    private static void withBillRegion(String region, Runnable assertion) {
        CarlosProperties props = CarlosProperties.getInstance();
        String previous = props.getProperty("billregion");
        props.setProperty("billregion", region);
        try {
            assertion.run();
        } finally {
            if (previous == null) {
                props.remove("billregion");
            } else {
                props.setProperty("billregion", previous);
            }
        }
    }

    private static String stripJspCommentsAndDirectives(String jsp) {
        return jsp.replaceAll("(?s)<%--.*?--%>", "")
                .replaceAll("(?s)<%@\\s*(?:page|taglib|include)\\b[^%]*%>", "");
    }

    private static void assertLinkInsideCondition(String jsp, String link, String... requiredConditions) {
        int linkIndex = jsp.indexOf(link);
        assertThat(linkIndex).as(link + " should be present in the Administration navigation").isNotNegative();
        for (String condition : requiredConditions) {
            String openTag = "<c:if test=\"" + condition + "\">";
            int found = -1;
            int searchFrom = 0;
            while (true) {
                int candidate = jsp.indexOf(openTag, searchFrom);
                if (candidate < 0 || candidate > linkIndex) {
                    break;
                }
                int close = findMatchingCIfClose(jsp, candidate + openTag.length());
                assertThat(close).as("unclosed %s in navigation JSP", openTag).isNotNegative();
                if (linkIndex < close) {
                    found = candidate;
                    break;
                }
                searchFrom = candidate + openTag.length();
            }
            assertThat(found)
                    .as("%s should be inside %s", link, openTag)
                    .isNotNegative();
        }
    }

    private static int findMatchingCIfClose(String jsp, int bodyStart) {
        int depth = 1;
        int pos = bodyStart;
        while (pos < jsp.length()) {
            int nextOpen = jsp.indexOf("<c:if", pos);
            int nextClose = jsp.indexOf("</c:if>", pos);
            if (nextClose < 0) {
                return -1;
            }
            if (nextOpen >= 0 && nextOpen < nextClose) {
                char after = nextOpen + 5 < jsp.length() ? jsp.charAt(nextOpen + 5) : ' ';
                if (Character.isWhitespace(after) || after == '>') {
                    depth++;
                }
                pos = nextOpen + 5;
            } else {
                depth--;
                if (depth == 0) {
                    return nextClose;
                }
                pos = nextClose + "</c:if>".length();
            }
        }
        return -1;
    }
}
