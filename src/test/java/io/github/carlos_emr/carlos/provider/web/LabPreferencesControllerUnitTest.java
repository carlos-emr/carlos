/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ProviderSiteDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ProviderSettingsPersister;
import io.github.carlos_emr.carlos.provider.service.SelectableProviderLoader;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** What a provider may store as preferences for lab results. */
@Tag("unit")
@Tag("lab")
@DisplayName("Preferences for lab results")
class LabPreferencesControllerUnitTest {
    /** The length of a list with one macro that has no name. */
    private static final int FRAME = macros("").length();

    private final StoredPreferences stored = new StoredPreferences();
    private final ProviderManager2 providerManager = mock(ProviderManager2.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private MockedStatic<LogAction> audit;
    private PageServletFixture pages;

    @BeforeEach
    void startServlet() {
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        ProviderDao providers = mock(ProviderDao.class);
        Provider colleague = new Provider();
        colleague.setProviderNo("101");
        when(providers.getActiveProviders()).thenReturn(List.of(colleague));
        audit = mockStatic(LogAction.class);
        pages = PageServletFixture.with(rights, LabPreferencesController.class, () -> new LabPreferencesController(
                stored.dao, new ProviderSettingsPersister(stored.dao), providerManager,
                new SelectableProviderLoader(providers, mock(ProviderSiteDao.class), rights),
                rights, new LabMacroPrefsViewModelAssembler(providers, stored.dao)));
    }

    @AfterEach
    void stopServlet() {
        pages.close();
        audit.close();
    }

    private static String macros(String name) {
        return "[{\"name\":\"" + name + "\",\"acknowledge\":{\"comment\":\"FAKE\"},\"closeOnSuccess\":true}]";
    }

    private MockHttpServletRequest macroForm(String macros) {
        MockHttpServletRequest request = pages.signedIn("POST", "/saveLabMacroPreferences");
        request.setParameter("labMacroJSON.value", macros);
        return request;
    }

    @ParameterizedTest
    @CsvSource({"GET, /viewLabRecallPreferences", "POST, /saveLabRecallPreferences", "POST, /deleteLabRecallPreferences",
            "GET, /viewLabMacroPreferences", "POST, /saveLabMacroPreferences", "GET, /viewHl7LabResultPreferences",
            "POST, /saveOfferFileForOthers", "POST, /saveAllowOthersFileForYou"})
    void shouldRefuse_whenTheUserHasNoRightToLabResults(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), anyString(), any())).thenReturn(false);
        stored.values.put(UserProperty.LAB_RECALL_DELEGATE, "101");
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("value", "true");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        assertThat(stored.values).isEqualTo(Map.of(UserProperty.LAB_RECALL_DELEGATE, "101"));
        verifyNoInteractions(providerManager);
    }

    /** Both switches in the window decide who may file a result. */
    @ParameterizedTest
    @CsvSource({"/viewHl7LabResultPreferences, 403", "/viewLabRecallPreferences, 200", "/viewLabMacroPreferences, 200"})
    void shouldShowTheFilingWindow_onlyToWhoMayFile(String address, int status) throws Exception {
        when(rights.hasPrivilege(any(), eq("_lab"), eq(SecurityInfoManager.WRITE), any())).thenReturn(false);

        assertThat(pages.send(pages.signedIn("GET", address)).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00e9"})
    void shouldKeepTheMacrosForThePage_whenTheyDoNotFitTheColumn(String letter) throws Exception {
        String macros = macros(letter.repeat(4001 - FRAME));
        MockHttpServletRequest request = macroForm(macros);

        pages.send(request);

        assertThat(request.getAttribute("status")).isEqualTo("tooLong");
        assertThat(request.getAttribute("submittedJSON")).isEqualTo(macros);
        assertThat(request.getAttribute("labMacroLength")).isEqualTo(4001);
        assertThat(request.getAttribute("labMacroMaxLength")).isEqualTo(4000);
        assertThat(stored.values).isEmpty();
        audit.verifyNoInteractions();
    }

    /** The column counts characters, and an emoji is one of them. */
    @ParameterizedTest
    @ValueSource(strings = {"a", "\u00e9", "\uD83E\uDE7A"})
    void shouldStoreTheMacros_whenTheyJustFitTheColumn(String letter) throws Exception {
        String macros = macros(letter.repeat(4000 - FRAME));
        MockHttpServletRequest request = macroForm(macros);

        pages.send(request);

        assertThat(request.getAttribute("status")).isEqualTo("success");
        assertThat(stored.values).isEqualTo(Map.of(UserProperty.LAB_MACRO_JSON, macros));
    }

    @Test
    void shouldReportUnreadableMacros_evenIfTheyAreTooLongAsWell() throws Exception {
        MockHttpServletRequest request = macroForm("[" + "a".repeat(5000));

        pages.send(request);

        assertThat(request.getAttribute("status")).isEqualTo("error");
        assertThat(stored.values).isEmpty();
    }

    @Test
    void shouldAnswerWithTheStoredSetting_whenAColleagueMayFile() throws Exception {
        when(providerManager.updateHl7AllowOthersFileForYou(any(), eq("999998"), eq("true"))).thenReturn(true);
        MockHttpServletRequest request = pages.signedIn("POST", "/saveAllowOthersFileForYou");
        request.setParameter("value", "true");
        request.setParameter("providerNo", "101");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getContentAsString()).isEqualTo("{\"status\":true}");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(providerManager).updateHl7AllowOthersFileForYou(any(), eq("999998"), eq("true"));
    }

    @ParameterizedTest
    @CsvSource({"/saveOfferFileForOthers, TRUE", "/saveOfferFileForOthers, yes", "/saveOfferFileForOthers, ''",
            "/saveAllowOthersFileForYou, 1", "/saveAllowOthersFileForYou, 'false,true'"})
    void shouldRefuseTheFilingPreference_whenItIsNeitherTrueNorFalse(String address, String value) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("value", value);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(providerManager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/saveOfferFileForOthers", "/saveAllowOthersFileForYou"})
    void shouldRefuseTheFilingPreference_whenItIsSentTwice(String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setParameter("value", "true", "false");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        verifyNoInteractions(providerManager);
    }
}
