/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.admin.web.AdministrationIndexViewModelAssembler;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService.UnsentNotice;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService.WaitingLink;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the two pages of a supervised ONE ID link show: the clinician's confirmation page while
 * another person's confirmation is missing and after it came, and the recovery page where that
 * person gives it. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@DisplayName("ONE ID link pages with another person's confirmation")
class OneIdSupervisedLinkJspIntegrationTest {

    private static final String CONFIRM_PAGE = "/WEB-INF/jsp/provider/oneIdLinkConfirm.jsp";
    private static final String ACCOUNT_PAGE = "/WEB-INF/jsp/provider/oneIdAccount.jsp";
    private static final String RECOVERY_PAGE = "/WEB-INF/jsp/admin/oneid/recovery.jsp";
    private static final String ADMINISTRATION_PAGE = "/WEB-INF/jsp/administration/index.jsp";
    /** The schedule's menu decides with this fragment whether it offers Administration. */
    private static final String MENU_GATE_PAGE = "/WEB-INF/jsp/fakeMenu.jsp";
    private static final Date ENDS_AT = Date.from(Instant.parse("2026-12-05T15:05:00Z"));

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static AdministrationIndexViewModelAssembler adminIndexViews;

    @BeforeAll
    static void start() throws Exception {
        SecObjPrivilegeDao privileges = onlyOneIdRecovery("receptionist");
        SecurityInfoManager rights = liveRoles(privileges);
        adminIndexViews = new AdministrationIndexViewModelAssembler(rights);
        var mainMenuAssembler = new io.github.carlos_emr.carlos.provider.web.MainMenuViewModelAssembler(
                rights,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.web.TabAlertsRefreshViewModelAssembler.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.programs.service.ProgramReferralManager.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.DashboardManager.class));
        server = JspRenderServer.builder(directory)
                .controller(io.github.carlos_emr.carlos.provider.web.SchedulePagesController.class)
                .jsp(CONFIRM_PAGE, ACCOUNT_PAGE, RECOVERY_PAGE, ADMINISTRATION_PAGE,
                        "/WEB-INF/jsp/provider/administrationMenuGate.jsp")
                .file(MENU_GATE_PAGE, """
                        <%@ page contentType="text/html; charset=UTF-8" %>
                        <% String roleName$ = session.getAttribute("userrole") + "," + session.getAttribute("user"); %>
                        <%@ include file="/WEB-INF/jspf/administration-menu-gate.jspf" %>
                        <c:if test="${canOpenAdministration}"><a id="admin-panel">Administration</a></c:if>
                        """)
                .bean(SecObjPrivilegeDao.class, privileges)
                .bean(SecurityInfoManager.class, rights)
                .bean(io.github.carlos_emr.carlos.provider.web.TabAlertsRefreshViewModelAssembler.class,
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.web.TabAlertsRefreshViewModelAssembler.class))
                .bean(io.github.carlos_emr.carlos.provider.web.MainMenuViewModelAssembler.class, mainMenuAssembler)
                .bean(io.github.carlos_emr.carlos.provider.web.ReceptionistFindProviderViewModelAssembler.class,
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.web.ReceptionistFindProviderViewModelAssembler.class))
                .bean(io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService.class,
                        org.mockito.Mockito.mock(io.github.carlos_emr.carlos.provider.service.SchedulePageScriptService.class))
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    @DisplayName("should show the check code and no Confirm button while another person has to confirm")
    void shouldAskForAnotherPerson_whileTheLinkNeedsOne() throws Exception {
        Document html = server.render(CONFIRM_PAGE, request -> stagedLink(request, true)).assertOk().document();

        assertThat(html.selectFirst(".alert-info").text())
                .contains("Another person must confirm this link first")
                .contains("A1B2-C3D4");
        assertThat(buttons(html)).containsExactly("/carlos/oneId/linkCancel");
        assertThat(html.select("a.btn").eachAttr("href"))
                .singleElement().asString().endsWith("/oneId/linkConfirm");
    }

    @Test
    @DisplayName("should offer Confirm and leave the instructions out when nothing is missing")
    void shouldOfferConfirm_whenTheLinkNeedsNobodyElse() throws Exception {
        Document html = server.render(CONFIRM_PAGE, request -> stagedLink(request, false)).assertOk().document();

        assertThat(html.select(".alert-info")).isEmpty();
        assertThat(buttons(html)).containsExactly("/carlos/oneId/linkConfirm", "/carlos/oneId/linkCancel");
    }

    /** Where each button of the page sends its form. */
    private static List<String> buttons(Document html) {
        return html.select("form[method=post] button[type=submit]").stream()
                .map(button -> button.hasAttr("formaction")
                        ? button.attr("formaction") : button.closest("form").attr("action")).toList();
    }

    @Test
    @DisplayName("should offer the connection, the organisations and unlinking for a linked account")
    void shouldOfferTheConnection_forALinkedAccount() throws Exception {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setFlowMode("STEP_UP");
        grant.setSelectedUaoUpi("2.16.840.1.113883.3.239.9:100000000001");
        grant.setSelectedUaoName("FAKE <b>Clinic</b>");

        Document connected = server.render(ACCOUNT_PAGE, request -> request.setAttribute("oneIdAccount",
                new OneIdAccountViewModel(true, true, grant, false, false, true, false, false))).assertOk().document();
        Document waiting = server.render(ACCOUNT_PAGE, request -> request.setAttribute("oneIdAccount",
                new OneIdAccountViewModel(true, true, null, true, true, false, false, false))).assertOk().document();

        assertThat(connected.text()).contains("FAKE <b>Clinic</b>");
        assertThat(connected.select("a[href=/carlos/oneId/uaoSelect]")).hasSize(1);
        assertThat(buttons(connected)).containsExactly("/carlos/oneId/disconnect", "/carlos/oneId/unlink");
        assertThat(waiting.select("a.alert-link").eachAttr("href")).containsExactly("/carlos/oneId/uaoSelect");
        assertThat(buttons(waiting)).containsExactly(
                "/carlos/oneId/connect", "/carlos/oneId/disconnect", "/carlos/oneId/unlink");
    }

    @Test
    @DisplayName("should ask for the proofs the account needs before it is linked")
    void shouldAskForTheProofs_forAnAccountWithoutLink() throws Exception {
        Document both = server.render(ACCOUNT_PAGE, request -> request.setAttribute("oneIdAccount",
                new OneIdAccountViewModel(true, false, null, false, false, false, true, true))).assertOk().document();
        Document password = server.render(ACCOUNT_PAGE, request -> request.setAttribute("oneIdAccount",
                new OneIdAccountViewModel(true, false, null, false, false, false, false, false))).assertOk().document();
        Document notInUse = server.render(ACCOUNT_PAGE, request -> request.setAttribute("oneIdAccount",
                new OneIdAccountViewModel(false, false, null, false, false, false, false, false))).assertOk().document();

        assertThat(buttons(both)).containsExactly("/carlos/oneId/linkStart");
        assertThat(both.select("form input[required]").eachAttr("name")).containsExactly("localPassword", "pin", "mfaCode");
        assertThat(password.select("form input[required]").eachAttr("name")).containsExactly("localPassword");
        assertThat(buttons(notInUse)).isEmpty();
    }

    @Test
    @DisplayName("should offer one form for each waiting person and none for a person already confirmed")
    void shouldOfferAForm_forEachWaitingPerson() throws Exception {
        Document html = server.render(RECOVERY_PAGE, request -> request.setAttribute("oneIdWaitingLinks", List.of(
                new WaitingLink(7L, "fakeclinician", "FAKE-<b>Clinician</b>, FAKE", "ONEID", ENDS_AT, null, false),
                new WaitingLink(8L, "fakenurse", "FAKE-Nurse, FAKE", null, ENDS_AT,
                        "fake.nurse@example.invalid", false),
                new WaitingLink(9L, "fakedone", "FAKE-Done, FAKE", null, ENDS_AT, null, true))))
                .assertOk().document();

        List<Element> forms = html.select("form[action=/carlos/admin/oneId/recoveryConfirmLink]");
        assertThat(forms).extracting(form -> form.selectFirst("input[name=attemptId]").val())
                .containsExactly("7", "8");
        assertThat(forms).allSatisfy(form -> {
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.select("input[required]").eachAttr("name"))
                    .containsExactly("checkCode", "notificationEmail", "ownOneIdSeen");
            assertThat(form.selectFirst("input[name=checkCode]").val()).isEmpty();
            assertThat(form.select("label[for]")).allSatisfy(
                    label -> assertThat(form.getElementById(label.attr("for"))).isNotNull());
        });
        assertThat(forms).extracting(form -> form.selectFirst("input[name=notificationEmail]").val())
                .containsExactly("", "fake.nurse@example.invalid");
        assertThat(html.text()).contains("FAKE-<b>Clinician</b>, FAKE (fakeclinician)")
                .contains("FAKE-Done, FAKE (fakedone)")
                .contains("Confirmed. This person can now finish the link.");
    }

    @Test
    @DisplayName("should say that nobody waits, and why a confirmation was refused, in the user's language")
    void shouldSayWhyAndThatNobodyWaits_forEachLanguage() throws Exception {
        for (String language : List.of("en", "fr", "es", "pl", "pt-BR")) {
            Document html = server.request(RECOVERY_PAGE).header("Accept-Language", language)
                    .render(request -> request.setAttribute(
                            "oneIdRecoveryErrorKey", "oneid.admin.recovery.linkRequest.wrongCode"))
                    .assertOk().document();

            assertThat(html.select("form[action=/carlos/admin/oneId/recoveryConfirmLink]")).as(language).isEmpty();
            assertThat(html.selectFirst(".alert-danger").text()).as(language).isNotBlank().doesNotContain("???");
            assertThat(html.text()).as(language).doesNotContain("???");
        }
    }

    @Test
    @DisplayName("should not claim that nobody waits when the requests cannot be read")
    void shouldSayThatTheRequestsCannotBeRead_whenTheyCannot() throws Exception {
        Document html = server.render(RECOVERY_PAGE,
                request -> request.setAttribute("oneIdWaitingLinksUnreadable", true)).assertOk().document();

        assertThat(html.text()).contains("The requests cannot be read at the moment.")
                .doesNotContain("Nobody is waiting for a confirmation.");
    }

    @Test
    @DisplayName("should list the notices that were not sent, each with a button that sends it again")
    void shouldOfferToSendAgain_forEachUnsentNotice() throws Exception {
        Document html = server.render(RECOVERY_PAGE, request -> request.setAttribute("oneIdUnsentNotices", List.of(
                new UnsentNotice(71L, 4201, "ACCOUNT_LINKED", ENDS_AT, ENDS_AT, true),
                new UnsentNotice(72L, 4202, "SELF_UNLINKED", ENDS_AT, ENDS_AT, false))))
                .assertOk().document();

        List<Element> forms = html.select("form[action=/carlos/admin/oneId/recoveryRetryNotification]");
        assertThat(forms).extracting(form -> form.selectFirst("input[name=outboxId]").val()).containsExactly("71", "72");
        assertThat(forms).allSatisfy(form -> {
            assertThat(form.attr("method")).isEqualTo("post");
            assertThat(form.select("button[type=submit]")).hasSize(1);
        });
        assertThat(forms.get(0).parent().text()).contains("Delivery unconfirmed", "before resending");
        assertThat(forms.get(1).parent().text()).doesNotContain("Delivery unconfirmed");
        assertThat(html.text()).contains("4201").contains("4202");
    }

    @Test
    @DisplayName("should lead from the schedule menu to the recovery page with the recovery right alone")
    void shouldLeadToTheRecoveryPage_forARoleWithOnlyTheRecoveryRight() throws Exception {
        assertThat(server.render(MENU_GATE_PAGE, request -> signedInAs(request, "receptionist"))
                .assertOk().document().select("#admin-panel")).hasSize(1);
        assertThat(server.render(MENU_GATE_PAGE, request -> signedInAs(request, "nurse"))
                .assertOk().document().select("#admin-panel")).isEmpty();

        Document administration = server.render(ADMINISTRATION_PAGE, request -> {
            signedInAs(request, "receptionist");
            request.setAttribute("page", adminIndexViews.assemble(request,
                    LoggedInInfo.getLoggedInInfoFromSession(request)));
        }).assertOk().document();
        assertThat(administration.select("a.xlink").eachAttr("rel")).containsExactly("/carlos/admin/oneId/recovery");
    }

    /** Signs a user in whose provider number names the role, so that {@link #liveRoles} can tell it. */
    private static void signedInAs(HttpServletRequest request, String role) {
        Provider provider = new Provider();
        provider.setProviderNo("fake-" + role);
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        request.getSession().setAttribute("userrole", role);
        request.getSession().setAttribute("user", provider.getProviderNo());
    }

    private static SecurityInfoManager liveRoles(SecObjPrivilegeDao privileges) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.getRoles(any())).thenAnswer(call -> {
            Secuserrole role = new Secuserrole();
            role.setRoleName(call.<LoggedInInfo>getArgument(0).getLoggedInProviderNo().substring("fake-".length()));
            return List.of(role);
        });
        when(security.hasPrivilege(any(), any(), any(), any())).thenAnswer(call -> {
            String roleName = call.<LoggedInInfo>getArgument(0).getLoggedInProviderNo().substring("fake-".length());
            String objectName = call.getArgument(1);
            return privileges.findByObjectNames(List.of(objectName)).stream()
                    .anyMatch(grant -> roleName.equals(grant.getId().getRoleUserGroup()));
        });
        return security;
    }

    private static SecObjPrivilegeDao onlyOneIdRecovery(String role) {
        SecObjPrivilege grant = new SecObjPrivilege();
        grant.setId(new SecObjPrivilegePrimaryKey(role, "_admin.oneid.recovery"));
        grant.setPrivilege("w");
        grant.setPriority(0);
        SecObjPrivilegeDao privileges = mock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(any())).thenAnswer(call -> {
            Collection<String> objectNames = call.getArgument(0);
            return objectNames.contains("_admin.oneid.recovery") ? List.of(grant) : List.of();
        });
        return privileges;
    }

    private static void stagedLink(HttpServletRequest request, boolean needsOperator) {
        request.setAttribute("oneIdLocalUserName", "fakeclinician");
        request.setAttribute("oneIdLocalProviderName", "FAKE-Clinician, FAKE");
        request.setAttribute("oneIdSubjectFingerprint", "a1b2c3d4" + "0".repeat(56));
        request.setAttribute("oneIdFormSubmissionToken", "token");
        request.setAttribute("oneIdLinkNeedsOperator", needsOperator);
        request.setAttribute("oneIdLinkCheckCode", "A1B2-C3D4");
        request.setAttribute("oneIdLinkEndsAt", ENDS_AT);
    }
}
