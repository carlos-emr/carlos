/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.AppointmentQuickLinkService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("provider")
@DisplayName("ProviderPreferencesController")
class ProviderPreferencesControllerUnitTest extends CarlosUnitTestBase {

    private static final String ADD = "/provider/ProviderPreferenceQuickLinkAdd";
    private static final String REMOVE = "/provider/ProviderPreferenceQuickLinkRemove";
    private static final String PREFERENCES = "/carlos/provider/ViewProviderPreference";
    private static final String LONGEST_ADDRESS = "https://example.invalid/" + "a".repeat(231);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AppointmentQuickLinkService links = mock(AppointmentQuickLinkService.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, ProviderPreferencesController.class,
                () -> new ProviderPreferencesController(links));
    }

    @AfterEach
    void tearDown() throws Exception {
        pages.close();
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> form) throws Exception {
        request = pages.signedIn(method, address);
        form.forEach(request::setParameter);
        return pages.send(request);
    }

    @Test
    void shouldAddTheLinkOfTheProvider_andShowThePreferencesAgain() throws Exception {
        String name = "\uD83D\uDE00".repeat(64);

        MockHttpServletResponse response = send("POST", ADD, Map.of("name", name, "url", LONGEST_ADDRESS));

        assertThat(response.getRedirectedUrl()).isEqualTo(PREFERENCES);
        verify(links).add("999998", name, LONGEST_ADDRESS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE link", ""})
    void shouldRemoveTheLinkOfTheProvider_byItsName(String name) throws Exception {
        MockHttpServletResponse response = send("POST", REMOVE, Map.of("name", name));

        assertThat(response.getRedirectedUrl()).isEqualTo(PREFERENCES);
        verify(links).remove("999998", name);
    }

    @ParameterizedTest
    @CsvSource({"64, 256", "65, 255"})
    void shouldSayThatTheLinkIsTooLong_insteadOfStoringAPartOfIt(int nameLength, int addressLength) throws Exception {
        String address = LONGEST_ADDRESS + "a".repeat(addressLength - 255);

        MockHttpServletResponse response = send("POST", ADD, Map.of("name", "n".repeat(nameLength), "url", address));

        assertRefused(response, "provider.providerpreference.js.quickLinkTooLong");
    }

    @Test
    void shouldExplainWhyHttpsIsRequired_whenALinkSendsAHealthNumberOffSite() throws Exception {
        MockHttpServletResponse response = send("POST", ADD,
                Map.of("name", "FAKE link", "url", "http://example.invalid/?hin=${demographicHin}"));

        assertRefused(response, "provider.providerpreference.js.quickLinkHttpsRequired");
    }

    @Test
    void shouldRefuseAnAddress_thatIsNoLink() throws Exception {
        assertRefused(send("POST", ADD, Map.of("name", "FAKE link", "url", "javascript:void(0)")), null);
        assertRefused(send("POST", ADD, Map.of("name", "FAKE link", "url", "")), null);
    }

    @Test
    void shouldRefuseAForm_withoutItsFields() throws Exception {
        assertRefused(send("POST", ADD, Map.of("name", "FAKE link")), null);
        assertRefused(send("POST", ADD, Map.of("url", "/provider/new")), null);
        assertRefused(send("POST", REMOVE, Map.of()), null);
    }

    @ParameterizedTest
    @ValueSource(strings = {ADD, REMOVE})
    void shouldChangeNothing_forAGetRequestOrWithoutTheRight(String address) throws Exception {
        Map<String, String> form = Map.of("name", "FAKE link", "url", "/provider/new");
        assertThat(send("GET", address, form).getStatus()).isEqualTo(405);

        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("r"), isNull())).thenReturn(true);
        assertThat(send("POST", address, form).getStatus()).isEqualTo(403);

        verifyNoInteractions(links);
    }

    private void assertRefused(MockHttpServletResponse response, String reason) {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
        verifyNoInteractions(links);
    }
}
