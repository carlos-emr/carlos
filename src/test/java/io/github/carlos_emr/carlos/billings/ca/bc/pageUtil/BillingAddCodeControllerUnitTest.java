/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Adding a BC service code: a price that is not an amount would make every bill with that code fail. */
@DisplayName("BC billing code add checks the price")
@Tag("unit")
@Tag("billing")
class BillingAddCodeControllerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/BC/billingAddCode");
    private final BillingServiceDao services = mock(BillingServiceDao.class);
    private MockedStatic<CurrentRequest> servlet;
    private MockedStatic<LoggedInInfo> loggedIn;

    @BeforeEach
    void setUp() {
        SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        registerMock(BillingServiceDao.class, services);
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
        loggedIn = mockStatic(LoggedInInfo.class);
        LoggedInInfo user = mock(LoggedInInfo.class);
        loggedIn.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
        request.getSession().setAttribute("user", "999998");
    }

    @AfterEach
    void tearDown() {
        loggedIn.close();
        servlet.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "12,50", "12.5.0", "-1", "12.345", "123456.78"})
    void shouldAddNothingAndSayWhy_whenThePriceIsNotAnAmount(String price) {
        assertThat(add(null, price)).isEqualTo("normalCodeError");
        assertThat(request.getAttribute("returnMessage")).isEqualTo("FAKE price message");
        assertThat(add("private", price)).isEqualTo("privateCodeError");
        assertThat(request.getAttribute("returnMessage")).isEqualTo("FAKE price message");

        verify(services, never()).persist(any());
    }

    @ParameterizedTest
    @CsvSource({"12.34,12.34", "' 40 ',40", "0,0", ".5,.5", "99999.99,99999.99"})
    void shouldAddTheCode_withAnAmountAsItsPrice(String price, String stored) {
        assertThat(add("private", price)).isEqualTo("private");

        ArgumentCaptor<BillingService> added = ArgumentCaptor.forClass(BillingService.class);
        verify(services).persist(added.capture());
        assertThat(added.getValue().getServiceCode()).isEqualTo("AFAKE1");
        assertThat(added.getValue().getValue()).isEqualTo(stored);
    }

    private String add(String whereTo, String price) {
        BillingAddCodeController action = spy(newController(BillingAddCodeController.class));
        doReturn("FAKE price message").when(action).getText("billing.bc.fee.invalidPrice");
        action.setWhereTo(whereTo);
        action.setCode("FAKE1");
        action.setDesc("FAKE service");
        action.setValue(price);
        return action.execute();
    }
}
