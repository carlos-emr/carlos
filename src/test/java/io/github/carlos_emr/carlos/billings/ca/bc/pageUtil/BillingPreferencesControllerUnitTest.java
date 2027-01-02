/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingPreferencesService;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BillingPreferencesService.Preferences;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;

/** What the page of the billing preferences sends, and what it is given. */
@DisplayName("BC Billing Preferences")
@Tag("unit")
@Tag("billing")
class BillingPreferencesControllerUnitTest {

    private static final String SHOW = "/billing/CA/BC/viewBillingPreferencesAction";
    private static final String SAVE = "/billing/CA/BC/saveBillingPreferencesAction";
    private static final Preferences STORED =
            new Preferences("clinicdefault", 3, false, "GP", "A", "NONE", "FAKE Provider", false);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BillingPreferencesService preferences = mock(BillingPreferencesService.class);
    private final BillingPreferencesViewModelAssembler preferencesViewModel =
            mock(BillingPreferencesViewModelAssembler.class);
    private final BillingPreferencesViewModel pageModel = new BillingPreferencesViewModel(
            false, false, false, "", false, "", "", "", "", "", "clinicdefault");
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, BillingPreferencesController.class,
            () -> new BillingPreferencesController(preferences, preferencesViewModel));
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(preferences.of(any())).thenReturn(STORED);
        when(preferences.billingProviders(any())).thenReturn(List.of());
        when(preferencesViewModel.assemble(any())).thenReturn(pageModel);
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(method, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private void assertShown(MockHttpServletResponse answer) {
        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp");
        Map.of("defaultBillingProvider", "clinicdefault", "referral", "3", "defaultBillingForm", "GP",
                "defaultServiceLocation", "A", "payeeProviderNo", "NONE", "invoicePayeeInfo", "FAKE Provider")
                .forEach((name, value) -> assertThat(request.getAttribute(name)).as(name).isEqualTo(value));
        for (String list : List.of("billingProviderList", "billingFormList", "serviceLocationList", "providerList")) {
            assertThat(request.getAttribute(list)).as(list).isInstanceOf(List.class);
        }
        assertThat(request.getAttribute("preferencesPage")).isSameAs(pageModel);
    }

    /** The number of a provider was once taken from the request (issue #4936). */
    @Test
    void shouldShowThePreferencesOfTheUser_whateverProviderTheRequestNames() throws Exception {
        assertShown(send("GET", SHOW, Map.of("providerNo", "222222")));

        verify(preferences).of(argThat(user -> "999998".equals(user.getLoggedInProviderNo())));
        verify(preferences, never()).save(any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "222222"})
    void shouldSaveForTheUser_whateverProviderTheFormNames(String provider) throws Exception {
        assertShown(send("POST", SAVE, Map.of("providerNo", provider, "defaultBillingProvider", "clinicdefault",
                "referral", "2", "autoPopulateRefer", "true", "defaultBillingForm", "ER", "defaultServiceLocation", "A",
                "payeeProviderNo", "CUSTOM", "invoicePayeeInfo", "FAKE payee", "invoicePayeeDisplayClinicInfo", "true")));

        verify(preferences).save(argThat(user -> "999998".equals(user.getLoggedInProviderNo())),
                eq(new Preferences("clinicdefault", 2, true, "ER", "A", "CUSTOM", "FAKE payee", true)));
    }

    @Test
    void shouldSaveThemAsOff_whenTheBoxesAreNotTicked() throws Exception {
        assertShown(send("POST", SAVE, Map.of("referral", "1", "payeeProviderNo", "NONE")));

        verify(preferences).save(any(), eq(new Preferences(null, 1, false, null, null, "NONE", null, false)));
    }

    @ParameterizedTest
    @CsvSource({"'', NONE", "FAKE, NONE", ", NONE", "1,"})
    void shouldSaveNothing_withoutAReferralTypeOrAPayee(String referral, String payee) throws Exception {
        request = pages.signedIn("POST", SAVE);
        if (referral != null) request.setParameter("referral", referral);
        if (payee != null) request.setParameter("payeeProviderNo", payee);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(preferences);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + SHOW, "POST, " + SAVE})
    void shouldShowAndSaveNothing_withoutTheRightToWrite(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);

        assertThat(send(method, address, Map.of("referral", "1", "payeeProviderNo", "NONE")).getStatus()).isEqualTo(403);

        verifyNoInteractions(preferences);
    }

    @ParameterizedTest
    @CsvSource({"GET, " + SAVE, "HEAD, " + SAVE, "POST, " + SHOW})
    void shouldAnswerOnlyTheMethod_thatThePageUses(String method, String address) throws Exception {
        assertThat(send(method, address, Map.of("referral", "1", "payeeProviderNo", "NONE")).getStatus()).isEqualTo(405);

        verifyNoInteractions(preferences);
    }
}
