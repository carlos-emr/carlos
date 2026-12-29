/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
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
 * Unit tests for {@link ChartSpaceLayoutController} (#4349): saving and resetting a layout from the
 * page. No Spring context; the layout service is a mock.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpaceLayoutController")
class ChartSpaceLayoutControllerUnitTest {

    private static final String SESSION_KEY = LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LAYOUT = "{\"version\":2,\"left\":[\"labs\"]}";
    /** What the provider sees, read with its versions in one snapshot. */
    private static final ChartSpaceLayoutService.Resolved NOW = new ChartSpaceLayoutService.Resolved(
            ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.PROVIDER, true, false,
            new ChartSpaceLayoutService.Versions("p-now", "c-now"));

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockHttpSession session;
    private SecurityInfoManager securityInfoManager;
    private ChartSpaceLayoutService layoutService;
    private ChartSpaceLayoutController action;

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
        securityInfoManager = mock(SecurityInfoManager.class);
        layoutService = mock(ChartSpaceLayoutService.class);
        when(layoutService.resolve("999998")).thenReturn(NOW);
        action = new ChartSpaceLayoutController(securityInfoManager, layoutService);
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

        DeclaredMethods.refuse(action, "execute", request, response);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @Test
    @DisplayName("should refuse a request without a session")
    void shouldRefuse_withoutSession() {
        session.clearAttributes();
        ask("save", "provider");

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class);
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

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(securityInfoManager, layoutService);
    }

    @Test
    @DisplayName("should require _pref w to save a provider's own layout")
    void shouldRequirePrefWrite_forProviderScope() {
        ask("save", "provider");

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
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

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_admin)");
        verifyNoInteractions(layoutService);
    }

    private static ChartSpaceLayoutService.Written written(ChartSpaceLayoutService.WriteStatus status) {
        return new ChartSpaceLayoutService.Written(status, NOW);
    }

    @Test
    @DisplayName("should save the signed-in provider's layout, never one named in the request, and answer what they see")
    void shouldSaveOwnLayout_andAnswerResolvedLayout() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("providerNo", "100");
        request.setParameter("basedOn", "p-now");
        request.setParameter("clinicBasedOn", "c-now");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-now", "c-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        verify(layoutService).saveProviderLayout("999998", LAYOUT, "p-now", "c-now");
        verify(layoutService, never()).saveProviderLayout(eq("100"), anyString(), any(), any());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("source").asText()).isEqualTo("PROVIDER");
        assertThat(body.get("customised").asBoolean()).isTrue();
        assertThat(body.get("layout").get("preset").asText()).isEqualTo("eyeCare");
    }

    @Test
    @DisplayName("should answer a save with the versions read with the stored layout, never looked up apart")
    void shouldAnswerSave_withTheVersionsOfItsSnapshot() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("basedOn", "p-now");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-now", null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        action.execute(request, response);

        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("version").asText()).isEqualTo("p-now");
        assertThat(body.get("clinicVersion").asText()).isEqualTo("c-now");
        assertThat(body.get("conflict").asBoolean()).isFalse();
        verify(layoutService, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should answer 409 with what is stored now when the service finds the save stale")
    void shouldRefuseSave_whenAnotherWindowSavedSince() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("basedOn", "p-older");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-older", null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("conflict").asBoolean()).isTrue();
        assertThat(body.get("layout").get("preset").asText()).isEqualTo("eyeCare");
        assertThat(body.get("version").asText()).isEqualTo("p-now");
    }

    @Test
    @DisplayName("should pass a save without basedOn to the guard as a null version, which it refuses")
    void shouldPassVersionlessSave_toTheGuard() throws Exception {
        grant("_pref");
        ask("save", "provider");
        when(layoutService.saveProviderLayout("999998", LAYOUT, null, null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(layoutService).saveProviderLayout("999998", LAYOUT, null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider", "clinic"})
    @DisplayName("should answer 409 when the second of two concurrent first saves loses on the unique owner key")
    void shouldAnswer409_whenAConcurrentFirstSaveWon(String scope) throws Exception {
        grant("_pref");
        grant("_admin");
        ask("save", scope);
        request.setParameter("basedOn", "");
        var duplicate = new org.springframework.dao.DuplicateKeyException("uq_chartspace_layout_owner");
        when(layoutService.saveProviderLayout(anyString(), anyString(), any(), any())).thenThrow(duplicate);
        // As Hibernate reports MariaDB's refusal untranslated: ER_DUP_ENTRY under a persistence exception.
        when(layoutService.saveClinicLayout(anyString(), anyString(), any())).thenThrow(
                new jakarta.persistence.PersistenceException("could not execute statement",
                        new java.sql.SQLIntegrityConstraintViolationException("Duplicate entry", "23000", 1062)));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("conflict").asBoolean()).isTrue();
        assertThat(body.get("version").asText()).as("what is stored now, read in one snapshot").isEqualTo("p-now");
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider", "clinic"})
    @DisplayName("should answer a plain error, not 409, when a guarded write fails in storage for any reason but a duplicate key")
    void shouldAnswer500_whenStorageFailsWithoutDuplicateKey(String scope) throws Exception {
        grant("_pref");
        grant("_admin");
        ask("save", scope);
        request.setParameter("basedOn", "");
        // A check constraint shares MariaDB's integrity state but is no race; a lock timeout is a
        // persistence failure with no outcome known. Neither shows that another window wrote.
        when(layoutService.saveProviderLayout(anyString(), anyString(), any(), any())).thenThrow(
                new org.springframework.dao.DataIntegrityViolationException("FAKE layout check",
                        new java.sql.SQLIntegrityConstraintViolationException("CONSTRAINT failed", "23000", 4025)));
        when(layoutService.saveClinicLayout(anyString(), anyString(), any())).thenThrow(
                new jakarta.persistence.PersistenceException("FAKE lock wait timeout"));

        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(ChartSpaceLayoutController.class)) {
            assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentType()).as("no layout answer for the page to adopt").isNull();
            verify(layoutService, never()).resolve(anyString());
            assertThat(log.messages()).singleElement().asString().doesNotContain("FAKE");
        }
    }

    @Test
    @DisplayName("should take only a duplicate key, anywhere in the causes, as a lost first-save race")
    void shouldRecogniseDuplicateKey_onlyFromUniqueViolations() {
        assertThat(ChartSpaceLayoutController.isDuplicateKey(
                new org.springframework.dao.DuplicateKeyException("dup"))).isTrue();
        assertThat(ChartSpaceLayoutController.isDuplicateKey(new jakarta.persistence.PersistenceException("x",
                new RuntimeException(new java.sql.SQLException("h2 unique", "23505"))))).isTrue();
        assertThat(ChartSpaceLayoutController.isDuplicateKey(new jakarta.persistence.PersistenceException("x",
                new java.sql.SQLException("dup", "23000", 1062)))).isTrue();
        assertThat(ChartSpaceLayoutController.isDuplicateKey(new jakarta.persistence.PersistenceException("x",
                new java.sql.SQLException("fk", "23000", 1452)))).isFalse();
        assertThat(ChartSpaceLayoutController.isDuplicateKey(
                new org.springframework.dao.DataIntegrityViolationException("x"))).isFalse();
        assertThat(ChartSpaceLayoutController.isDuplicateKey(new jakarta.persistence.PersistenceException("x"))).isFalse();
    }

    @Test
    @DisplayName("should stop reading causes after a bounded depth, so a looping or very deep chain cannot hang the request")
    void shouldStopAtBoundedDepth_whenCauseChainIsVeryDeep() {
        Throwable chain = new org.springframework.dao.DuplicateKeyException("dup, too deep to be read");
        for (int i = 0; i < 40; i++) {
            chain = new RuntimeException(chain);
        }
        assertThat(ChartSpaceLayoutController.isDuplicateKey(chain)).isFalse();

        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second", first);
        first.initCause(second); // a loop: first -> second -> first
        assertThat(ChartSpaceLayoutController.isDuplicateKey(first)).isFalse();
    }

    @Test
    @DisplayName("should check a clinic save against the clinic's version, as the administrator")
    void shouldGuardClinicSave_withTheClinicVersion() throws Exception {
        grant("_admin");
        ask("save", "clinic");
        request.setParameter("basedOn", "c-old");
        when(layoutService.saveClinicLayout(LAYOUT, "999998", "c-old"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        verify(layoutService).saveClinicLayout(LAYOUT, "999998", "c-old");
    }

    @Test
    @DisplayName("should save the clinic default as the signed-in administrator")
    void shouldSaveClinicLayout_asAdministrator() throws Exception {
        grant("_admin");
        ask("save", "clinic");
        request.setParameter("basedOn", "c-now");
        when(layoutService.saveClinicLayout(LAYOUT, "999998", "c-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        action.execute(request, response);

        verify(layoutService).saveClinicLayout(LAYOUT, "999998", "c-now");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should answer 400 without echoing the document when the layout is refused")
    void shouldAnswer400_whenLayoutRefused() throws Exception {
        grant("_pref");
        ask("save", "provider");
        request.setParameter("layout", "<script>alert(1)</script>");
        request.setParameter("basedOn", "p-now");
        when(layoutService.saveProviderLayout(eq("999998"), anyString(), any(), any()))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.REFUSED));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).doesNotContain("<script>");
    }

    @Test
    @DisplayName("should reset only the provider's own layout, through the version guard")
    void shouldResetLayout_forProviderScope() throws Exception {
        grant("_pref");
        ask("reset", "provider");
        request.setParameter("basedOn", "p-now");
        when(layoutService.resetProviderLayout("999998", "p-now")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        action.execute(request, response);

        verify(layoutService).resetProviderLayout("999998", "p-now");
        verify(layoutService, never()).resetClinicLayout(anyString(), any());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should reset the clinic default through the clinic's version guard")
    void shouldResetLayout_forClinicScope() throws Exception {
        grant("_admin");
        ask("reset", "clinic");
        request.setParameter("basedOn", "c-now");
        when(layoutService.resetClinicLayout("999998", "c-now")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        action.execute(request, response);

        verify(layoutService).resetClinicLayout("999998", "c-now");
        verify(layoutService, never()).resetProviderLayout(anyString(), any());
    }

    @ParameterizedTest
    @CsvSource({"reset,provider", "reset,clinic", "preset,provider"})
    @DisplayName("should answer 409 to a stale reset or preset, as to a stale save")
    void shouldRefuseStaleResetOrPreset_with409(String method, String scope) throws Exception {
        grant("_pref");
        grant("_admin");
        ask(method, scope);
        request.setParameter("preset", "cardiology");
        request.setParameter("basedOn", "old");
        when(layoutService.resetProviderLayout("999998", "old")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));
        when(layoutService.resetClinicLayout("999998", "old")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));
        when(layoutService.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "old"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(JSON.readTree(response.getContentAsString()).get("conflict").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("should switch the provider to a preset with _pref w")
    void shouldApplyPreset_forProviderScope() throws Exception {
        grant("_pref");
        ask("preset", "provider");
        request.setParameter("preset", "cardiology");
        request.setParameter("basedOn", "p-now");
        when(layoutService.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "p-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        action.execute(request, response);

        verify(layoutService).applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "p-now");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should refuse a preset without _pref w")
    void shouldRefusePreset_withoutPrefPrivilege() {
        ask("preset", "provider");
        request.setParameter("preset", "cardiology");

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<script>", "Cardiology"})
    @DisplayName("should answer 400 to an unknown preset and store nothing")
    void shouldRefusePreset_whenUnknown(String preset) throws Exception {
        grant("_pref");
        ask("preset", "provider");
        request.setParameter("preset", preset);

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEmpty();
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @Test
    @DisplayName("should answer 400 to a preset for the clinic, which is chosen on the administration page")
    void shouldRefusePreset_forClinicScope() throws Exception {
        grant("_admin");
        ask("preset", "clinic");
        request.setParameter("preset", "cardiology");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @Test
    @DisplayName("should answer the checked layout of a check, storing nothing")
    void shouldAnswerCheckedLayout_withoutStoring() throws Exception {
        grant("_pref");
        ask("check", "provider");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.of(ChartSpacePreset.CARDIOLOGY.layout()));

        assertThat(action.execute(request, response)).isEqualTo(PageSupport.NONE);

        JsonNode answer = JSON.readTree(response.getContentAsString());
        assertThat(answer.get("checked").asBoolean()).isTrue();
        assertThat(answer.get("layout").get("preset").asText()).isEqualTo("cardiology");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verify(layoutService, never()).saveProviderLayout(anyString(), anyString(), any(), any());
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

        action.execute(request, response);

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

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get("layout").get("preset").asText()).isEqualTo("eyeCare");
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @Test
    @DisplayName("should answer 400 to a check the server would refuse, to both a layout and a preset, and to the clinic scope")
    void shouldRefuseCheck_whenInvalid() throws Exception {
        grant("_pref");
        grant("_admin");
        ask("check", "provider");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.empty());
        action.execute(request, response);
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        request.setParameter("preset", "cardiology");
        action.execute(request, response);
        assertThat(response.getStatus()).as("a layout and a preset").isEqualTo(400);

        response = new MockHttpServletResponse();
        ask("check", "clinic");
        request.removeParameter("preset");
        action.execute(request, response);
        assertThat(response.getStatus()).as("no clinic check").isEqualTo(400);
    }

    @Test
    @DisplayName("should reject a preview with neither a layout nor a preset")
    void shouldRejectPreview_withoutLayoutOrPreset() throws Exception {
        grant("_pref");
        request.setParameter("method", "check");
        request.setParameter("scope", "provider");

        action.execute(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(layoutService);
    }

    @Test
    @DisplayName("should refuse a check without _pref w")
    void shouldRefuseCheck_withoutPrefPrivilege() {
        ask("check", "provider");

        assertThatThrownBy(() -> action.execute(request, response)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_pref)");
        verify(layoutService, never()).checkLayout(anyString());
    }
}
