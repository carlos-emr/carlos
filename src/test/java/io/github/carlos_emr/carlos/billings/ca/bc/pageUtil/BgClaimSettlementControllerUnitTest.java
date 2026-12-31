/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BgClaimSettlementService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

@DisplayName("BgClaimSettlementController")
@Tag("unit")
@Tag("billing")
class BgClaimSettlementControllerUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/settleBG.jsp";

    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BgClaimSettlementService settlement = mock(BgClaimSettlementService.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, BgClaimSettlementController.class,
            () -> new BgClaimSettlementController(settlement));

    @BeforeEach
    void mayWriteBills() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        pages.close();
        settings.close();
    }

    @Test
    void shouldAskFirst_andSettleNothing() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/billing/CA/BC/ViewSettleBG");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("skippedClaims")).isNull();
        verifyNoInteractions(settlement);
    }

    @Test
    void shouldSettleAndNameTheSkippedClaims_whenConfirmed() throws Exception {
        when(settlement.settleAll()).thenReturn(List.of(53, 55));
        MockHttpServletRequest request = pages.signedIn("POST", "/billing/CA/BC/SettleBG");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        verify(settlement).settleAll();
        assertThat(request.getAttribute("skippedClaims")).isEqualTo(List.of(53, 55));
    }

    /** The parameter that chose the settlement is refused where the form is shown. */
    @ParameterizedTest
    @CsvSource({"GET, SettleBG, , 405", "HEAD, SettleBG, , 405", "POST, ViewSettleBG, false, 405",
        "GET, ViewSettleBG, false, 400", "GET, ViewSettleBG, true, 400"})
    void shouldSettleNothing_forAnyOtherRequest(String method, String address, String settled, int status) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, "/billing/CA/BC/" + address);
        if (settled != null) {
            request.addParameter("settled", settled);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(status);
        verifyNoInteractions(settlement);
    }

    @ParameterizedTest
    @CsvSource({"GET, ViewSettleBG", "POST, SettleBG"})
    void shouldRefuse_withoutTheRightToWriteBills(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        MockHttpServletResponse response = pages.send(pages.signedIn(method, "/billing/CA/BC/" + address));

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(settlement);
    }
}
