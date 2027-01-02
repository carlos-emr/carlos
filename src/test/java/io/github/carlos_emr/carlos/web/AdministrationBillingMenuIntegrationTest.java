/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.web.AdminMenuViewModelAssembler;
import io.github.carlos_emr.carlos.admin.web.AdministrationIndexViewModelAssembler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspAccountRights;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the billing entries of the Administration menu, and of the menu at the older address admin/admin, for
 * administrators with and without the billing right ({@code _billing}). Several billing pages require that right
 * beside the administration right, so the menus offer them only to an account that holds it.
 */
@DisplayName("Billing entries of the administration menus")
@Tag("integration")
@Tag("admin")
@Tag("billing")
class AdministrationBillingMenuIntegrationTest {

    /** The menu fragment, with the variables its page declares for it. */
    private static final String MENU = "/WEB-INF/jsp/administration/menuFixture.jsp";
    private static final String OLDER_MENU = "/WEB-INF/jsp/admin/admin.jsp";
    private static final Pattern ROUTE = Pattern.compile("/carlos/([\\w/]+)");

    private static final Set<String> BC_BILLING_READ = Set.of("billing/CA/BC/ViewBillingPrivateCodeAdjust",
            "billing/CA/BC/privateBilling/Statements",
            "billing/CA/BC/showServiceCodeAssocs", "billing/CA/BC/ViewBillingManageReferralDoc",
            "billing/CA/BC/SimulateTeleplanFile", "billing/CA/BC/ViewBillingCodeAdjust");
    private static final Set<String> BC_BILLING_WRITE = Set.of("billing/CA/BC/supServiceCodeAssocAction",
            "quickBillingBC", "billing/CA/BC/reprocessBill", "billing/CA/BC/ViewSettleBG");
    private static final Set<String> BC_ADMINISTRATION = Set.of("billing/CA/ON/ManageBillingform",
            "billing/CA/BC/GenerateTeleplanFile", "billing/CA/BC/ManageTeleplan", "billing/CA/BC/ViewBillingTA",
            "billing/CA/BC/ViewReconcileReports", "billing/CA/BC/ViewBillingAccountReports");
    private static final Set<String> ON_BILLING_READ = Set.of("billing/CA/ON/ViewBillingOHIPsimulation",
            "billing/CA/ON/ViewBillingONMRI", "billing/CA/ON/ViewInrReportINR", "billing/CA/ON/ViewGenRA",
            "billing/CA/ON/ViewBillingONStatus", "billing/CA/ON/endYearStatement");
    private static final Set<String> ON_BILLING_WRITE = Set.of("billing/CA/ON/BillingONCorrection",
            "billing/CA/ON/BatchBill", "billing/CA/ON/managePaymentType");

    private static final JspAccountRights ACCOUNT = new JspAccountRights();
    private static final CarlosProperties PROPERTIES = CarlosProperties.getInstance();

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static String previousRegion;
    private static String previousCodeManagement;

    @BeforeAll
    static void startServer() throws Exception {
        previousRegion = PROPERTIES.getProperty("billregion");
        previousCodeManagement = PROPERTIES.getProperty("BC_BILLING_CODE_MANAGEMENT");
        PROPERTIES.setProperty("BC_BILLING_CODE_MANAGEMENT", "yes");
        server = ACCOUNT.register(JspRenderServer.builder(directory)).jsp(OLDER_MENU)
                .file(MENU, """
                        <%@ page contentType="text/html;charset=UTF-8" %>
                        <%@ include file="leftNav.jspf" %>
                        """)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        restore("billregion", previousRegion);
        restore("BC_BILLING_CODE_MANAGEMENT", previousCodeManagement);
    }

    @ParameterizedTest
    @ValueSource(strings = {MENU, OLDER_MENU})
    @DisplayName("should not offer a page an administrator without the billing right cannot open")
    void shouldOnlyOfferPagesThatOpen_forAnAdministratorWithoutTheBillingRight(String menu) throws Exception {
        UnaryOperator<String> administrator = object -> "_billing".equals(object) ? null : "x";

        assertThat(routes(menu, "BC", administrator)).containsAll(BC_ADMINISTRATION)
                .doesNotContainAnyElementsOf(BC_BILLING_READ).doesNotContainAnyElementsOf(BC_BILLING_WRITE);
        assertThat(routes(menu, "ON", administrator)).contains("billing/CA/ON/AddEditServiceCode")
                .doesNotContainAnyElementsOf(ON_BILLING_READ).doesNotContainAnyElementsOf(ON_BILLING_WRITE);
    }

    @ParameterizedTest
    @ValueSource(strings = {MENU, OLDER_MENU})
    @DisplayName("should keep the entries that change bills from an administrator who may only read billing")
    void shouldOfferTheReadPages_forAnAdministratorWhoMayOnlyReadBilling(String menu) throws Exception {
        UnaryOperator<String> reader = object -> "_billing".equals(object) ? "r" : "x";

        assertThat(routes(menu, "BC", reader)).containsAll(BC_ADMINISTRATION).containsAll(BC_BILLING_READ)
                .doesNotContainAnyElementsOf(BC_BILLING_WRITE);
        assertThat(routes(menu, "ON", reader)).containsAll(ON_BILLING_READ)
                .doesNotContainAnyElementsOf(ON_BILLING_WRITE);
    }

    @ParameterizedTest
    @ValueSource(strings = {MENU, OLDER_MENU})
    @DisplayName("should offer every billing page to an administrator with the billing right")
    void shouldOfferEveryBillingPage_forAnAdministratorWithTheBillingRight(String menu) throws Exception {
        assertThat(routes(menu, "BC", object -> "x")).containsAll(BC_ADMINISTRATION).containsAll(BC_BILLING_READ)
                .containsAll(BC_BILLING_WRITE).doesNotContainAnyElementsOf(ON_BILLING_READ);
        assertThat(routes(menu, "ON", object -> "x")).containsAll(ON_BILLING_READ).containsAll(ON_BILLING_WRITE)
                .doesNotContainAnyElementsOf(BC_BILLING_READ);
    }

    /** The application routes the menu's links open: the address is in rel, href, data-url or the popup call of onclick. */
    private static Set<String> routes(String menu, String region, UnaryOperator<String> rights) throws Exception {
        PROPERTIES.setProperty("billregion", region);
        ACCOUNT.hold(rights);
        SecurityInfoManager security = privilegeManager(rights);
        return server.render(menu, request -> {
            ACCOUNT.signIn(request);
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
            if (MENU.equals(menu)) {
                request.setAttribute("page", new AdministrationIndexViewModelAssembler(security).assemble(request, user));
            } else {
                request.setAttribute("page", AdminMenuViewModelAssembler.assemble(
                        security, user, request.getSession(false), request.getServletContext()));
            }
        }).assertOk().document().select("li a").stream()
                .map(AdministrationBillingMenuIntegrationTest::address)
                .map(ROUTE::matcher).filter(Matcher::find).map(found -> found.group(1)).collect(Collectors.toSet());
    }

    private static SecurityInfoManager privilegeManager(UnaryOperator<String> rights) {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), nullable(String.class))).thenAnswer(call -> {
            String held = rights.apply(call.getArgument(1));
            String needed = call.getArgument(2);
            return held != null && ("x".equals(held) || held.equals(needed));
        });
        return security;
    }

    private static String address(Element link) {
        return link.attr("rel") + " " + link.attr("href") + " " + link.attr("onclick") + " " + link.attr("data-url");
    }

    private static void restore(String name, String value) {
        if (value == null) {
            PROPERTIES.remove(name);
        } else {
            PROPERTIES.setProperty(name, value);
        }
    }
}
