/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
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
import org.springframework.mock.web.MockHttpSession;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceLayoutAction} (#4349): saving and resetting a layout from the
 * page. No Spring context; the layout service is a mock.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpaceLayoutAction")
class ChartSpaceLayoutActionUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LAYOUT = "{\"version\":2,\"left\":[\"labs\"]}";

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private SecurityInfoManager securityInfoManager;
    private ChartSpaceLayoutService layoutService;
    private ChartSpaceLayoutAction action;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        session = new MockHttpSession();
        request.setSession(session);
        request.setMethod("POST");
        LoggedInInfo info = mock(LoggedInInfo.class);
        when(info.getLoggedInProviderNo()).thenReturn("999998");
        session.setAttribute(SESSION_KEY, info);
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        securityInfoManager = mock(SecurityInfoManager.class);
        layoutService = mock(ChartSpaceLayoutService.class);
        when(layoutService.resolve("999998")).thenReturn(new ChartSpaceLayoutService.Resolved(
                ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.PROVIDER, true));
        when(layoutService.versions("999998")).thenReturn(new ChartSpaceLayoutService.Versions("p-now", "c-now"));
        when(layoutService.providerVersion("999998")).thenReturn("p-now");
        when(layoutService.clinicVersion()).thenReturn("c-now");
        action = new ChartSpaceLayoutAction(securityInfoManager, layoutService);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    private void grant(String object) {
        when(securityInfoManager.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(true);
    }

    private void ask(String method, String scope) {
        request.setParameter("method", method);
        request.setParameter("scope", scope);
        request.setParameter("layout", LAYOUT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE"})
    @DisplayName("should refuse every method but POST with 405 before any other work")
    void shouldRefuseNonPost_with405(String method) throws Exception {
        request.setMethod(method);
        ask("save", "provider");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @Test
    @DisplayName("should refuse a request without a session")
    void shouldRefuse_withoutSession() {
        session.clearAttributes();
        ask("save", "provider");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(layoutService);
    }

    @ParameterizedTest
    @CsvSource(value = {"delete,provider", "save,everyone", "NULL,provider", "save,NULL", "SAVE,provider", "check,clinic", "preset,clinic"},
            nullValues = "NULL")
    @DisplayName("should answer 400 to an unknown method or scope, storing nothing")
    void shouldAnswer400_forUnknownMethodOrScope(String method, String scope) throws Exception {
        if (method != null) {
            request.setParameter("method", method);
        }
        if (scope != null) {
            request.setParameter("scope", scope);
        }

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @Test
    @DisplayName("should require _pref w to save a provider's own layout")
    void shouldRequirePrefWrite_forProviderScope() {
        ask("save", "provider");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verifyNoInteractions(layoutService);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"save", "reset"})
    @DisplayName("should require _admin w to save or reset the clinic default, even with _pref w")
    void shouldRequireAdminWrite_forClinicScope(String method) {
        grant("_pref");
        ask(method, "clinic");
        request.setParameter("layout", LAYOUT);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(layoutService);
    }

    @Test
    @DisplayName("should save the signed-in provider's layout, never one named in the request, and answer what they see")
    void shouldSaveOwnLayout_andAnswerResolvedLayout() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("providerNo", "100");
        when(layoutService.saveProviderLayout("999998", LAYOUT))
                .thenReturn(Optional.of(ChartSpacePreset.EYE_CARE.layout()));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(layoutService).saveProviderLayout("999998", LAYOUT);
        verify(layoutService, never()).saveProviderLayout(eq("100"), anyString());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("source").asText()).isEqualTo("PROVIDER");
        assertThat(body.get("customised").asBoolean()).isTrue();
        assertThat(body.get("layout").get("preset").asText()).isEqualTo("eyeCare");
    }

    @Test
    @DisplayName("should answer a save with the versions of the stored layouts, for the next save to send")
    void shouldAnswerSave_withTheStoredVersions() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("basedOn", "p-now");
        when(layoutService.saveProviderLayout("999998", LAYOUT))
                .thenReturn(Optional.of(ChartSpacePreset.EYE_CARE.layout()));

        action.execute();

        verify(layoutService).saveProviderLayout("999998", LAYOUT);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("version").asText()).isEqualTo("p-now");
        assertThat(body.get("clinicVersion").asText()).isEqualTo("c-now");
        assertThat(body.get("conflict").asBoolean()).isFalse();
    }

    @Test
    @DisplayName("should refuse a save based on a layout another window has replaced, with what is stored now")
    void shouldRefuseSave_whenAnotherWindowSavedSince() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("basedOn", "p-older");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(layoutService, never()).saveProviderLayout(anyString(), anyString());
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("conflict").asBoolean()).isTrue();
        assertThat(body.get("layout").get("preset").asText()).isEqualTo("eyeCare");
        assertThat(body.get("version").asText()).isEqualTo("p-now");
    }

    @Test
    @DisplayName("should refuse a clinic save based on a clinic layout replaced since, checking the clinic's version")
    void shouldRefuseClinicSave_whenTheClinicLayoutChangedSince() throws Exception {
        grant("_admin");
        ask("save", "clinic");
        request.setParameter("basedOn", "p-now");

        action.execute();

        assertThat(response.getStatus()).as("the provider's version is not the clinic's").isEqualTo(409);
        verify(layoutService, never()).saveClinicLayout(anyString(), anyString());
    }

    @Test
    @DisplayName("should save the clinic default as the signed-in administrator")
    void shouldSaveClinicLayout_asAdministrator() throws Exception {
        grant("_admin");
        ask("save", "clinic");
        when(layoutService.saveClinicLayout(LAYOUT, "999998")).thenReturn(Optional.of(ChartSpacePreset.EYE_CARE.layout()));

        action.execute();

        verify(layoutService).saveClinicLayout(LAYOUT, "999998");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should answer 400 without echoing the document when the layout is refused")
    void shouldAnswer400_whenLayoutRefused() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("layout", "<script>alert(1)</script>");
        when(layoutService.saveProviderLayout(eq("999998"), anyString())).thenReturn(Optional.empty());

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).doesNotContain("<script>");
        verify(layoutService, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should reset only the provider's own layout")
    void shouldResetLayout_forProviderScope() throws Exception {
        grant("_pref");
        ask("reset", "provider");

        action.execute();

        verify(layoutService).resetProviderLayout("999998");
        verify(layoutService, never()).resetClinicLayout();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should reset the clinic default")
    void shouldResetLayout_forClinicScope() throws Exception {
        grant("_admin");
        ask("reset", "clinic");

        action.execute();

        verify(layoutService).resetClinicLayout();
        verify(layoutService, never()).resetProviderLayout(anyString());
    }

    @Test
    @DisplayName("should switch the provider to a preset with _pref w")
    void shouldApplyPreset_forProviderScope() throws Exception {
        grant("_pref");
        ask("preset", "provider");
        request.setParameter("preset", "cardiology");

        action.execute();

        verify(layoutService).applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should refuse a preset without _pref w")
    void shouldRefusePreset_withoutPrefPrivilege() {
        ask("preset", "provider");
        request.setParameter("preset", "cardiology");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verify(layoutService, never()).applyProviderPreset(anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<script>", "Cardiology"})
    @DisplayName("should answer 400 to an unknown preset and store nothing")
    void shouldRefusePreset_whenUnknown(String preset) throws Exception {
        grant("_pref");
        ask("preset", "provider");
        request.setParameter("preset", preset);

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEmpty();
        verify(layoutService, never()).applyProviderPreset(anyString(), any());
    }

    @Test
    @DisplayName("should answer 400 to a preset for the clinic, which is chosen on the administration page")
    void shouldRefusePreset_forClinicScope() throws Exception {
        grant("_admin");
        ask("preset", "clinic");
        request.setParameter("preset", "cardiology");

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        verify(layoutService, never()).applyProviderPreset(anyString(), any());
    }

    @Test
    @DisplayName("should answer the checked layout of a check, storing nothing")
    void shouldAnswerCheckedLayout_withoutStoring() throws Exception {
        grant("_pref");
        ask("check", "provider");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.of(ChartSpacePreset.CARDIOLOGY.layout()));

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        JsonNode answer = JSON.readTree(response.getContentAsString());
        assertThat(answer.get("checked").asBoolean()).isTrue();
        assertThat(answer.get("layout").get("preset").asText()).isEqualTo("cardiology");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(layoutService, never()).saveProviderLayout(anyString(), anyString());
        verify(layoutService, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should give a check's widgets their keys, and issue them to the session so the chart reads them as checked")
    void shouldIssueTheCheckedWidgetsKeys_toTheSession() throws Exception {
        grant("_pref");
        ask("check", "provider");
        ChartSpaceLayout checked = ChartSpacePreset.CARDIOLOGY.layout();
        assertThat(checked.widgets()).as("the preset brings widgets of its own").isNotEmpty();
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.of(checked));

        action.execute();

        JsonNode keys = JSON.readTree(response.getContentAsString()).get("widgetKeys");
        assertThat(keys.size()).isEqualTo(checked.widgets().size());
        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(session).orElseThrow();
        checked.widgets().forEach((id, widget) -> {
            assertThat(keys.get(id).asText()).isEqualTo(ChartSpaceWidgetKey.of(widget));
            assertThat(issued.definition(keys.get(id).asText())).as(id).isPresent();
        });
    }

    @Test
    @DisplayName("should answer a preset's layout to a check of a preset, without switching to it")
    void shouldAnswerPresetLayout_withoutSwitching() throws Exception {
        grant("_pref");
        request.setParameter("method", "check");
        request.setParameter("scope", "provider");
        request.setParameter("preset", "eyeCare");
        when(layoutService.presetLayout(ChartSpacePreset.EYE_CARE)).thenReturn(ChartSpacePreset.EYE_CARE.layout());

        action.execute();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get("layout").get("preset").asText()).isEqualTo("eyeCare");
        verify(layoutService, never()).applyProviderPreset(anyString(), any());
    }

    @Test
    @DisplayName("should answer 400 to a check the server would refuse, to both a layout and a preset, and to the clinic scope")
    void shouldRefuseCheck_whenInvalid() throws Exception {
        grant("_pref");
        grant("_admin");
        ask("check", "provider");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.empty());
        action.execute();
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        request.setParameter("preset", "cardiology");
        action.execute();
        assertThat(response.getStatus()).as("a layout and a preset").isEqualTo(400);

        response = new MockHttpServletResponse();
        ActionContext.of().withServletRequest(request).withServletResponse(response).bind();
        ask("check", "clinic");
        request.removeParameter("preset");
        action.execute();
        assertThat(response.getStatus()).as("no clinic check").isEqualTo(400);
    }

    @Test
    @DisplayName("should reject a preview with neither a layout nor a preset")
    void shouldRejectPreview_withoutLayoutOrPreset() throws Exception {
        grant("_pref");
        request.setParameter("method", "check");
        request.setParameter("scope", "provider");

        action.execute();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(layoutService);
    }

    @Test
    @DisplayName("should refuse a check without _pref w")
    void shouldRefuseCheck_withoutPrefPrivilege() {
        ask("check", "provider");

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verify(layoutService, never()).checkLayout(anyString());
    }
}
