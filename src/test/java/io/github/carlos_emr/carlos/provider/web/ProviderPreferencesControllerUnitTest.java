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
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.AppointmentQuickLinkService;
import io.github.carlos_emr.carlos.provider.service.ProviderPreferenceService;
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
    private static final String SHOW = "/provider/ViewProviderPreference";
    private static final String SAVE = "/provider/ViewProviderUpdatePreference";
    private static final String DX_CODE = "/provider/ViewPreferenceAction";
    private static final String DX_CODE_WINDOW = "/provider/ViewProviderDefaultDxCode";
    private static final String WARNING_LEVEL = "/provider/rxInteractionWarningLevel";
    private static final String DX_CODE_TOO_LONG = "provider.providerupdatepreference.error.dxCodeTooLong";
    private static final String PREFERENCES = "/carlos/provider/ViewProviderPreference";
    private static final String LONGEST_ADDRESS = "https://example.invalid/" + "a".repeat(231);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AppointmentQuickLinkService links = mock(AppointmentQuickLinkService.class);
    private final ProviderPreferenceService preferences = mock(ProviderPreferenceService.class);
    private final ProviderPreferenceViewModelAssembler assembler = mock(ProviderPreferenceViewModelAssembler.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, ProviderPreferencesController.class,
                () -> new ProviderPreferencesController(links, preferences, assembler, mock(SiteDao.class), rights));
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

    @Test
    void shouldStoreTheLevelOfInteractionWarnings_ofTheUserAlone() throws Exception {
        MockHttpServletResponse response = send("POST", WARNING_LEVEL, Map.of("value", "4", "provider_no", "111"));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString().trim()).isEqualTo("ok");
        verify(preferences).saveInteractionWarningLevel("999998", "4");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "5", "-1", "04", "none"})
    void shouldStoreNoLevel_thatDoesNotExist(String level) throws Exception {
        assertThat(send("POST", WARNING_LEVEL, Map.of("value", level)).getStatus()).isEqualTo(400);
        assertThat(send("POST", WARNING_LEVEL, Map.of()).getStatus()).isEqualTo(400);

        verifyNoInteractions(preferences);
    }

    @Test
    void shouldStoreNoLevel_forAGetRequestOrWithoutTheRight() throws Exception {
        Map<String, String> form = Map.of("value", "4");
        assertThat(send("GET", WARNING_LEVEL, form).getStatus()).isEqualTo(405);
        assertThat(send("HEAD", WARNING_LEVEL, form).getStatus()).isEqualTo(405);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        assertThat(send("POST", WARNING_LEVEL, form).getStatus()).isEqualTo(403);
        assertThat(pages.send(pages.request("POST", WARNING_LEVEL)).getStatus()).isEqualTo(403);

        verifyNoInteractions(preferences);
    }

    @Test
    void shouldOpenTheWindowOfTheDxCode_withTheRightToTheSchedule() throws Exception {
        assertThat(send("GET", DX_CODE_WINDOW, Map.of()).getStatus()).isEqualTo(403);

        when(rights.hasPrivilege(any(), eq("_appointment"), eq("r"), isNull())).thenReturn(true);
        assertThat(send("GET", DX_CODE_WINDOW, Map.of()).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/provider/providerDefaultDxCode.jsp");
    }

    private void assertRefused(MockHttpServletResponse response, String reason) {
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowThePreferences_toAUserWhoMayOnlyRead(String method) throws Exception {
        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("r"), isNull())).thenReturn(true);
        Map<String, String> shown = Map.of("start_hour", "9", "end_hour", "24", "every_min", "20", "mygroup_no", "x7");

        assertThat(send(method, SHOW, shown).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/provider/providerpreference.jsp");

        verify(assembler).assemble(
                org.mockito.ArgumentMatchers.argThat(u -> u != null && "999998".equals(u.getLoggedInProviderNo())),
                eq(new ScheduleShownForm("9", "24", "20", "x7")));
        verifyNoInteractions(preferences);
    }

    @Test
    void shouldOfferWhatTheScheduleShows_onlyForAUsableValue() {
        ScheduleShownForm shown = new ScheduleShownForm("9", "24", "20", "x7");
        assertThat(shown.startHourOr(8)).isEqualTo("9");
        assertThat(shown.endHourOr(18)).isEqualTo("18");
        assertThat(shown.everyMinOr(15)).isEqualTo("20");
        assertThat(shown.groupNoOr("Group A")).isEqualTo("Group A");
        assertThat(new ScheduleShownForm(null, null, null, null).startHourOr(8)).isEqualTo("8");
    }

    @Test
    void shouldSaveTheDefaultDxCode_ofTheProviderWhoIsSignedIn() throws Exception {
        MockHttpServletResponse response = send("POST", DX_CODE,
                Map.of("provider_no", "10 1", "dxCode", "250", "new_tickler_warning_window", "enabled"));

        verify(preferences).saveDefaultDxCode("999998", "250", "enabled");
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/provider/ViewProviderDefaultDxCode?provider_no=10+1");
    }

    @ParameterizedTest
    @CsvSource(value = {"'', 250, null", "null, 250, null", "999998, 05320, " + DX_CODE_TOO_LONG}, nullValues = "null")
    void shouldRefuseTheDefaultDxCode_withoutAProviderOrWhenItIsTooLong(String provider, String code, String reason)
            throws Exception {
        MockHttpServletResponse response = send("POST", DX_CODE,
                provider == null ? Map.of("dxCode", code) : Map.of("provider_no", provider, "dxCode", code));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo(reason);
        verifyNoInteractions(preferences);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, DX_CODE})
    void shouldSaveNothing_forAGetRequestOrWithoutTheRight(String address) throws Exception {
        Map<String, String> form = Map.of("provider_no", "999998", "dxCode", "250");
        assertThat(send("GET", address, form).getStatus()).isEqualTo(405);

        when(rights.hasPrivilege(any(), eq("_pref"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_pref"), eq("r"), isNull())).thenReturn(true);
        assertThat(send("POST", address, form).getStatus()).isEqualTo(403);

        verifyNoInteractions(preferences);
    }
}
