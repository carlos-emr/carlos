/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.Arrays;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillController;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillService;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.PrivateStatementController;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.PrivateStatementLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The BC-only routes in #5530 must never reach BC tables or views on a non-BC install. */
@Tag("unit")
@Tag("billing")
@Tag("security")
@DisplayName("BC billing deployment province guard")
class BcBillingProvinceGuardUnitTest extends CarlosUnitTestBase {

    enum Route {
        REPROCESS(AdjustBillController.class, "GET", "/billing/CA/BC/reprocessBill", "w", 200,
                "/WEB-INF/jsp/billing/CA/BC/billStatus.jsp", null),
        REPROCESS_SAVE(AdjustBillController.class, "POST", "/billing/CA/BC/reprocessBillSave", "w", 400, null, null),
        REPROCESS_RESUBMIT(AdjustBillController.class, "POST", "/billing/CA/BC/reprocessBillResubmit", "w", 400, null, null),
        REPROCESS_RESUBMIT_AND_CLOSE(AdjustBillController.class, "POST", "/billing/CA/BC/reprocessBillResubmitAndClose",
                "w", 400, null, null),
        REPROCESS_SETTLE(AdjustBillController.class, "POST", "/billing/CA/BC/reprocessBillSettle", "w", 400, null, null),
        REPROCESS_REVERT(AdjustBillController.class, "POST",
                "/billing/CA/BC/reprocessBillRevertToPaidWithExplanation", "w", 400, null, null),
        REPROCESS_RESUBMIT_SELECTED(AdjustBillController.class, "POST",
                "/billing/CA/BC/reprocessBillResubmitSelected", "w", 400, null, null),
        REPROCESS_SETTLE_SELECTED(AdjustBillController.class, "POST",
                "/billing/CA/BC/reprocessBillSettleSelected", "w", 400, null, null),
        PRIVATE_VIEW_STATEMENT(PrivateStatementController.class, "GET",
                "/billing/CA/BC/privateBilling/ViewStatement", "r", 302, null,
                "/carlos/billing/CA/BC/reprocessBill?showPRIV=show"),
        PRIVATE_STATEMENTS(PrivateStatementController.class, "GET",
                "/billing/CA/BC/privateBilling/Statements", "r", 200,
                "/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp", null),
        VIEW_WCB_FORMS(BillFormWindowController.class, "GET", "/billing/CA/BC/ViewWcbForms", "r", 200,
                "/WEB-INF/jsp/billing/CA/BC/wcbForms.jsp", null);

        final Class<?> controllerType;
        final String method;
        final String address;
        final String privilege;
        final int expectedBcStatus;
        final String expectedForward;
        final String expectedRedirect;

        Route(Class<?> controllerType, String method, String address, String privilege, int expectedBcStatus,
                String expectedForward, String expectedRedirect) {
            this.controllerType = controllerType;
            this.method = method;
            this.address = address;
            this.privilege = privilege;
            this.expectedBcStatus = expectedBcStatus;
            this.expectedForward = expectedForward;
            this.expectedRedirect = expectedRedirect;
        }
    }

    private MockedStatic<CarlosProperties> propertiesStatic;
    private CarlosProperties properties;
    private SecurityInfoManager security;
    private AdjustBillLoader adjustBillLoader;
    private AdjustBillService adjustBillService;
    private PrivateStatementLoader privateStatementLoader;
    private BillingmasterDAO billingmasterDao;

    @BeforeEach
    void setUp() {
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), anyString(), isNull())).thenReturn(true);
        adjustBillLoader = mock(AdjustBillLoader.class);
        adjustBillService = mock(AdjustBillService.class);
        privateStatementLoader = mock(PrivateStatementLoader.class);
        billingmasterDao = mock(BillingmasterDAO.class);

        properties = mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn("BC");
        when(properties.get("billregion")).thenReturn("BC");
        propertiesStatic = mockStatic(CarlosProperties.class);
        propertiesStatic.when(CarlosProperties::getInstance).thenReturn(properties);
    }

    @AfterEach
    void tearDown() {
        if (propertiesStatic != null) {
            propertiesStatic.close();
        }
    }

    private PageServletFixture fixture(Route route) {
        return switch (route.controllerType.getSimpleName()) {
            case "AdjustBillController" -> PageServletFixture.with(security, AdjustBillController.class,
                    () -> new AdjustBillController(adjustBillLoader, adjustBillService,
                            mock(BillStatusViewModelAssembler.class)));
            case "PrivateStatementController" -> PageServletFixture.with(security, PrivateStatementController.class,
                    () -> new PrivateStatementController(privateStatementLoader));
            case "BillFormWindowController" -> PageServletFixture.with(security, BillFormWindowController.class,
                    () -> new BillFormWindowController(billingmasterDao, mock(DxReferenceViewModelAssembler.class),
                            mock(WcbFormsViewModelAssembler.class), mock(SupportPickerViewModelAssembler.class)));
            default -> throw new IllegalArgumentException("Unexpected controller: " + route.controllerType);
        };
    }

    static Stream<Arguments> nonBcRoutes() {
        return Arrays.stream(Route.values()).flatMap(route ->
                Stream.of("ON", "on", "AB", "other", "", " ", "BC-invalid")
                        .flatMap(region -> Stream.of("GET", "HEAD", "POST")
                                .map(method -> Arguments.of(route, region, method))));
    }

    @ParameterizedTest(name = "{0}, billregion=[{1}], {2}")
    @MethodSource("nonBcRoutes")
    @DisplayName("should return 404 without rendering or querying BC data on a non-BC install")
    void shouldRefuseRoute_withoutBcSchema(Route route, String region, String method) throws Exception {
        when(properties.getProperty("billregion", "")).thenReturn(region);
        when(properties.get("billregion")).thenReturn(region);

        try (PageServletFixture pages = fixture(route)) {
            MockHttpServletRequest request = pages.signedIn(method, route.address);
            // Neither a crawl's demographic parameters nor a forged region may select another schema.
            request.setParameter("demographic_no", "3459");
            request.setParameter("demographicNo", "3459");
            request.setParameter("demoNo", "3459");
            request.setParameter("billRegion", "BC");
            request.setParameter("billregion", "BC");
            request.setParameter("billingmasterNo", "41");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.isCommitted()).isTrue();
            assertThat(response.getForwardedUrl()).isNull();
            verifyNoInteractions(security, adjustBillLoader, adjustBillService, privateStatementLoader,
                    billingmasterDao);
        }
    }

    static Stream<Arguments> bcRoutes() {
        return Arrays.stream(Route.values()).flatMap(route ->
                Stream.of("BC", "bc", " BC ").map(region -> Arguments.of(route, region)));
    }

    @ParameterizedTest(name = "{0}, billregion=[{1}]")
    @MethodSource("bcRoutes")
    @DisplayName("should preserve each route's view and billing privilege on a BC install")
    void shouldOpenPage_withBcSchemaAndPrivilege(Route route, String region) throws Exception {
        when(properties.getProperty("billregion", "")).thenReturn(region);
        when(properties.get("billregion")).thenReturn(region);

        try (PageServletFixture pages = fixture(route)) {
            MockHttpServletRequest request = pages.signedIn(route.method, route.address);
            if (route == Route.VIEW_WCB_FORMS) {
                request.setParameter("demographicNo", "3459");
            }
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(route.expectedBcStatus);
            assertThat(response.getForwardedUrl()).isEqualTo(route.expectedForward);
            assertThat(response.getRedirectedUrl()).isEqualTo(route.expectedRedirect);
            verify(security).hasPrivilege(user, "_billing", route.privilege, null);
            verifyNoInteractions(adjustBillLoader, adjustBillService);
            if (route == Route.PRIVATE_STATEMENTS) {
                org.assertj.core.api.Assertions.assertThat(
                        org.mockito.Mockito.mockingDetails(privateStatementLoader).getInvocations())
                        .hasSize(2)
                        .anySatisfy(inv -> {
                            assertThat(inv.getMethod().getName()).isEqualTo("practitioners");
                            assertThat(inv.getArguments()).isEmpty();
                        })
                        .anySatisfy(inv -> {
                            assertThat(inv.getMethod().getName()).isEqualTo("unpaid");
                            assertThat(inv.getArguments()).containsExactly(user, "%");
                        });
            } else {
                verifyNoInteractions(privateStatementLoader);
            }
            if (route == Route.VIEW_WCB_FORMS) {
                verify(billingmasterDao).getWCBForms(3459);
            } else {
                verifyNoInteractions(billingmasterDao);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Route.class)
    @DisplayName("should retain the billing privilege gate on a BC install")
    void shouldRejectAccess_withoutBillingPrivilege(Route route) throws Exception {
        when(security.hasPrivilege(any(), eq("_billing"), anyString(), isNull())).thenReturn(false);

        try (PageServletFixture pages = fixture(route)) {
            MockHttpServletRequest request = pages.signedIn(route.method, route.address);
            if (route == Route.VIEW_WCB_FORMS) {
                request.setParameter("demographicNo", "3459");
            }
            LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            verify(security).hasPrivilege(user, "_billing", route.privilege, null);
            verifyNoInteractions(adjustBillLoader, adjustBillService, privateStatementLoader, billingmasterDao);
        }
    }
}
