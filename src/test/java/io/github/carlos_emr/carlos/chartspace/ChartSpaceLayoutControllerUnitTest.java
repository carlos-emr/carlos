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
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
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

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ChartSpaceLayoutController} (#4349): saving and resetting a layout from the
 * page. The page servlet asks for the rights; the layout service is a mock.
 *
 * @since 2026-12-03
 */
@Tag("unit")
@DisplayName("ChartSpaceLayoutController")
class ChartSpaceLayoutControllerUnitTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LAYOUT = "{\"version\":2,\"left\":[\"labs\"]}";
    /** What the provider sees, read with its versions in one snapshot. */
    private static final ChartSpaceLayoutService.Resolved NOW = new ChartSpaceLayoutService.Resolved(
            ChartSpacePreset.EYE_CARE.layout(), ChartSpaceLayoutService.Source.PROVIDER, true, false,
            new ChartSpaceLayoutService.Versions("p-now", "c-now"));

    /** Each operation with the right that it needs. */
    private static final String OPERATIONS = """
            layoutSave,        _pref
            layoutPreset,      _pref
            layoutReset,       _pref
            layoutCheck,       _pref
            layoutClinicSave,  _admin
            layoutClinicReset, _admin
            """;

    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private final ChartSpaceLayoutService layoutService = mock(ChartSpaceLayoutService.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        when(layoutService.resolve("999998")).thenReturn(NOW);
        pages = PageServletFixture.with(securityInfoManager, ChartSpaceLayoutController.class,
                () -> new ChartSpaceLayoutController(layoutService));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void grant(String object) {
        when(securityInfoManager.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(true);
    }

    /** A request from provider 999998 that sends a layout. */
    private void ask(String operation) {
        askWithoutLayout(operation);
        request.setParameter("layout", LAYOUT);
    }

    private void askWithoutLayout(String operation) {
        request = pages.signedIn("POST", "/encounter/chartspace/" + operation);
    }

    private void send() throws Exception {
        response = pages.send(request);
    }

    @ParameterizedTest
    @CsvSource(textBlock = OPERATIONS)
    @DisplayName("should answer POST only")
    void shouldRefuseNonPost_with405(String operation) throws Exception {
        grant("_pref");
        grant("_admin");
        for (String method : List.of("GET", "HEAD", "PUT", "DELETE")) {
            ask(operation);
            request.setMethod(method);

            send();

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(layoutService);
    }

    @ParameterizedTest
    @CsvSource(textBlock = OPERATIONS)
    @DisplayName("should refuse somebody who is not signed in")
    void shouldRefuse_withoutSession(String operation) throws Exception {
        grant("_pref");
        grant("_admin");
        request = pages.request("POST", "/encounter/chartspace/" + operation);
        request.setParameter("layout", LAYOUT);

        send();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(layoutService);
    }

    @ParameterizedTest
    @CsvSource(textBlock = OPERATIONS)
    @DisplayName("should require _pref w for a provider's own layout and _admin w for the clinic's, never the other one")
    void shouldRequireTheRight_ofTheLayout(String operation, String right) throws Exception {
        grant("_pref".equals(right) ? "_admin" : "_pref");
        ask(operation);
        request.setParameter("preset", "cardiology");

        send();

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(layoutService);
        verify(securityInfoManager).hasPrivilege(any(), eq(right), eq("w"), isNull());
    }

    private static ChartSpaceLayoutService.Written written(ChartSpaceLayoutService.WriteStatus status) {
        return new ChartSpaceLayoutService.Written(status, NOW);
    }

    @Test
    @DisplayName("should save the signed-in provider's layout, never one named in the request, and answer what they see")
    void shouldSaveOwnLayout_andAnswerResolvedLayout() throws Exception {
        grant("_pref");
        ask("layoutSave");
        request.setParameter("providerNo", "100");
        request.setParameter("basedOn", "p-now");
        request.setParameter("clinicBasedOn", "c-now");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-now", "c-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

        verify(layoutService).saveProviderLayout("999998", LAYOUT, "p-now", "c-now");
        verify(layoutService, never()).saveProviderLayout(eq("100"), anyString(), any(), any());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("source").asText()).isEqualTo("PROVIDER");
        assertThat(body.get("customised").asBoolean()).isTrue();
        assertThat(body.get("layout").get("preset").asText()).isEqualTo("eyeCare");
    }

    @Test
    @DisplayName("should answer a save with the versions read with the stored layout, never looked up apart")
    void shouldAnswerSave_withTheVersionsOfItsSnapshot() throws Exception {
        grant("_pref");
        ask("layoutSave");
        request.setParameter("basedOn", "p-now");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-now", null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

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
        ask("layoutSave");
        request.setParameter("basedOn", "p-older");
        when(layoutService.saveProviderLayout("999998", LAYOUT, "p-older", null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        send();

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
        ask("layoutSave");
        when(layoutService.saveProviderLayout("999998", LAYOUT, null, null))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        verify(layoutService).saveProviderLayout("999998", LAYOUT, null, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"layoutSave", "layoutClinicSave"})
    @DisplayName("should answer 409 when the second of two concurrent first saves loses on the unique owner key")
    void shouldAnswer409_whenAConcurrentFirstSaveWon(String operation) throws Exception {
        grant("_pref");
        grant("_admin");
        ask(operation);
        request.setParameter("basedOn", "");
        var duplicate = new org.springframework.dao.DuplicateKeyException("uq_chartspace_layout_owner");
        when(layoutService.saveProviderLayout(anyString(), anyString(), any(), any())).thenThrow(duplicate);
        // As Hibernate reports MariaDB's refusal untranslated: ER_DUP_ENTRY under a persistence exception.
        when(layoutService.saveClinicLayout(anyString(), anyString(), any())).thenThrow(
                new jakarta.persistence.PersistenceException("could not execute statement",
                        new java.sql.SQLIntegrityConstraintViolationException("Duplicate entry", "23000", 1062)));

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        JsonNode body = JSON.readTree(response.getContentAsString());
        assertThat(body.get("conflict").asBoolean()).isTrue();
        assertThat(body.get("version").asText()).as("what is stored now, read in one snapshot").isEqualTo("p-now");
    }

    @ParameterizedTest
    @ValueSource(strings = {"layoutSave", "layoutClinicSave"})
    @DisplayName("should answer a plain error, not 409, when a guarded write fails in storage for any reason but a duplicate key")
    void shouldAnswer500_whenStorageFailsWithoutDuplicateKey(String operation) throws Exception {
        grant("_pref");
        grant("_admin");
        ask(operation);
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
            send();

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
        ask("layoutClinicSave");
        request.setParameter("basedOn", "c-old");
        when(layoutService.saveClinicLayout(LAYOUT, "999998", "c-old"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        verify(layoutService).saveClinicLayout(LAYOUT, "999998", "c-old");
    }

    @Test
    @DisplayName("should save the clinic default as the signed-in administrator")
    void shouldSaveClinicLayout_asAdministrator() throws Exception {
        grant("_admin");
        ask("layoutClinicSave");
        request.setParameter("basedOn", "c-now");
        when(layoutService.saveClinicLayout(LAYOUT, "999998", "c-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

        verify(layoutService).saveClinicLayout(LAYOUT, "999998", "c-now");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should answer 400 without echoing the document when the layout is refused")
    void shouldAnswer400_whenLayoutRefused() throws Exception {
        grant("_pref");
        ask("layoutSave");
        request.setParameter("layout", "<script>alert(1)</script>");
        request.setParameter("basedOn", "p-now");
        when(layoutService.saveProviderLayout(eq("999998"), anyString(), any(), any()))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.REFUSED));

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).doesNotContain("<script>");
    }

    @Test
    @DisplayName("should reset only the provider's own layout, through the version guard")
    void shouldResetLayout_forProviderScope() throws Exception {
        grant("_pref");
        ask("layoutReset");
        request.setParameter("basedOn", "p-now");
        when(layoutService.resetProviderLayout("999998", "p-now")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

        verify(layoutService).resetProviderLayout("999998", "p-now");
        verify(layoutService, never()).resetClinicLayout(anyString(), any());
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should reset the clinic default through the clinic's version guard")
    void shouldResetLayout_forClinicScope() throws Exception {
        grant("_admin");
        ask("layoutClinicReset");
        request.setParameter("basedOn", "c-now");
        when(layoutService.resetClinicLayout("999998", "c-now")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

        verify(layoutService).resetClinicLayout("999998", "c-now");
        verify(layoutService, never()).resetProviderLayout(anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"layoutReset", "layoutClinicReset", "layoutPreset"})
    @DisplayName("should answer 409 to a stale reset or preset, as to a stale save")
    void shouldRefuseStaleResetOrPreset_with409(String operation) throws Exception {
        grant("_pref");
        grant("_admin");
        ask(operation);
        request.setParameter("preset", "cardiology");
        request.setParameter("basedOn", "old");
        when(layoutService.resetProviderLayout("999998", "old")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));
        when(layoutService.resetClinicLayout("999998", "old")).thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));
        when(layoutService.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "old"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.CONFLICT));

        send();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(JSON.readTree(response.getContentAsString()).get("conflict").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("should switch the provider to a preset with _pref w")
    void shouldApplyPreset_forProviderScope() throws Exception {
        grant("_pref");
        ask("layoutPreset");
        request.setParameter("preset", "cardiology");
        request.setParameter("basedOn", "p-now");
        when(layoutService.applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "p-now"))
                .thenReturn(written(ChartSpaceLayoutService.WriteStatus.STORED));

        send();

        verify(layoutService).applyProviderPreset("999998", ChartSpacePreset.CARDIOLOGY, "p-now");
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<script>", "Cardiology"})
    @DisplayName("should answer 400 to an unknown preset and store nothing")
    void shouldRefusePreset_whenUnknown(String preset) throws Exception {
        grant("_pref");
        ask("layoutPreset");
        request.setParameter("preset", preset);

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).isEmpty();
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @Test
    @DisplayName("should answer the checked layout of a check, storing nothing")
    void shouldAnswerCheckedLayout_withoutStoring() throws Exception {
        grant("_pref");
        ask("layoutCheck");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.of(ChartSpacePreset.CARDIOLOGY.layout()));

        send();

        JsonNode answer = JSON.readTree(response.getContentAsString());
        assertThat(answer.get("checked").asBoolean()).isTrue();
        assertThat(answer.get("layout").get("preset").asText()).isEqualTo("cardiology");
        verify(layoutService, never()).saveProviderLayout(anyString(), anyString(), any(), any());
        verify(layoutService, never()).resolve(anyString());
    }

    @Test
    @DisplayName("should give a check's widgets their keys, and issue them to the session so the chart reads them as checked")
    void shouldIssueTheCheckedWidgetsKeys_toTheSession() throws Exception {
        grant("_pref");
        ask("layoutCheck");
        ChartSpaceLayout checked = ChartSpacePreset.CARDIOLOGY.layout();
        assertThat(checked.widgets()).as("the preset brings widgets of its own").isNotEmpty();
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.of(checked));

        send();

        JsonNode keys = JSON.readTree(response.getContentAsString()).get("widgetKeys");
        assertThat(keys.size()).isEqualTo(checked.widgets().size());
        ChartSpaceIssuedWidgets issued = ChartSpaceIssuedWidgets.of(request.getSession()).orElseThrow();
        checked.widgets().forEach((id, widget) -> {
            assertThat(keys.get(id).asText()).isEqualTo(ChartSpaceWidgetKey.of(widget));
            assertThat(issued.definition(keys.get(id).asText())).as(id).isPresent();
        });
    }

    @Test
    @DisplayName("should answer a preset's layout to a check of a preset, without switching to it")
    void shouldAnswerPresetLayout_withoutSwitching() throws Exception {
        grant("_pref");
        askWithoutLayout("layoutCheck");
        request.setParameter("preset", "eyeCare");
        when(layoutService.presetLayout(ChartSpacePreset.EYE_CARE)).thenReturn(ChartSpacePreset.EYE_CARE.layout());

        send();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(JSON.readTree(response.getContentAsString()).get("layout").get("preset").asText()).isEqualTo("eyeCare");
        verify(layoutService, never()).applyProviderPreset(anyString(), any(), any());
    }

    @Test
    @DisplayName("should answer 400 to a check the server would refuse, and to both a layout and a preset")
    void shouldRefuseCheck_whenInvalid() throws Exception {
        grant("_pref");
        when(layoutService.checkLayout(LAYOUT)).thenReturn(Optional.empty());
        ask("layoutCheck");
        send();
        assertThat(response.getStatus()).isEqualTo(400);

        ask("layoutCheck");
        request.setParameter("preset", "cardiology");
        send();
        assertThat(response.getStatus()).as("a layout and a preset").isEqualTo(400);
        verify(layoutService, times(1)).checkLayout(anyString());
    }

    @Test
    @DisplayName("should reject a preview with neither a layout nor a preset")
    void shouldRejectPreview_withoutLayoutOrPreset() throws Exception {
        grant("_pref");
        askWithoutLayout("layoutCheck");

        send();

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(layoutService);
    }
}
