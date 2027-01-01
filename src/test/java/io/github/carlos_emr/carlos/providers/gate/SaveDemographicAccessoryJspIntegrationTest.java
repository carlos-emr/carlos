/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.commn.dao.DemographicAccessoryDao;
import io.github.carlos_emr.carlos.commn.model.DemographicAccessory;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.providers.service.DemographicAccessoryService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("integration")
@DisplayName("Encounter accessories")
class SaveDemographicAccessoryJspIntegrationTest {
    private static final String SAVE = "/provider/SaveDemographicAccessory";
    private static final DemographicAccessoryDao accessories = mock(DemographicAccessoryDao.class);
    private static JspRenderServer server;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(SaveDemographicAccessoryController.class,
                        () -> new SaveDemographicAccessoryController(security, new DemographicAccessoryService(accessories)))
                .bean(DemographicAccessoryDao.class, accessories)
                .grantRole("doctor", "x", security).mapErrorPage().start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    @BeforeEach
    void clearStorage() {
        reset(accessories);
    }

    private static JspRenderServer.Request post(String patient) {
        return server.open(SAVE).post().parameter("demographic_no", patient);
    }

    private static JspRenderServer.Request complete(String patient) {
        return post(patient)
                .parameter("xml_Problem_List", "FAKElist")
                .parameter("xml_Medication", "FAKEmedication")
                .parameter("xml_Alert", "")
                .parameter("xml_Family_Social_History", "FAKEhistory")
                .parameter("xml_Extra", "FAKEextra");
    }

    private static JspRenderServer.RenderedPage send(JspRenderServer.Request page) throws Exception {
        return page.render(request -> {
            Provider provider = new Provider();
            provider.setProviderNo("999998");
            LoggedInInfo user = new LoggedInInfo();
            user.setLoggedInProvider(provider);
            HttpSession session = request.getSession();
            session.setAttribute("userrole", "doctor");
            session.setAttribute("user", "999998");
            LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        });
    }

    private static DemographicAccessory existing() {
        DemographicAccessory stored = new DemographicAccessory();
        stored.setDemographicNo(42);
        stored.setContent("<xml_Alert>FAKEoriginal</xml_Alert>");
        when(accessories.findCount(42)).thenReturn(1L);
        when(accessories.find(42)).thenReturn(stored);
        return stored;
    }

    @Test
    void shouldKeepExistingRecord_whenOnlyPatientNumberArrives() throws Exception {
        DemographicAccessory stored = existing();
        var result = send(post("42"));
        assertAll(
                () -> assertThat(result.status()).isEqualTo(400),
                () -> assertThat(stored.getContent()).isEqualTo("<xml_Alert>FAKEoriginal</xml_Alert>"),
                () -> verifyNoInteractions(accessories));
    }

    @Test
    void shouldNotCreatePartialRecord_whenOnlyLastFieldIsMissing() throws Exception {
        var result = send(post("42")
                .parameter("xml_Problem_List", "FAKE")
                .parameter("xml_Medication", "")
                .parameter("xml_Alert", ""));
        assertAll(
                () -> assertThat(result.status()).isEqualTo(400),
                () -> verifyNoInteractions(accessories));
    }

    @Test
    void shouldRejectMalformedPatient_beforeLookingUpRecord() throws Exception {
        assertThat(send(complete("invalid")).status()).isEqualTo(400);
        verifyNoInteractions(accessories);
    }

    @Test
    void shouldKeepPatientCheck_whenTheWholeFormArrives() throws Exception {
        assertThat(send(complete("43")).status()).isEqualTo(403);
        verifyNoInteractions(accessories);
    }

    @Test
    void shouldKeepPatientCheck_beforeTellingThatTheFormIsIncomplete() throws Exception {
        assertThat(send(post("43")).status()).isEqualTo(403);
        verifyNoInteractions(accessories);
    }

    @Test
    void shouldCreateOnceAndReturnFields_whenAnAlertIsIntentionallyEmpty() throws Exception {
        var result = send(complete("42"));
        assertThat(result.status()).isEqualTo(200);
        Document page = result.document();
        Element payload = page.expectFirst("[data-start=provider.saveDemographicAccessory]");
        assertThat(payload.attr("data-problem-list")).isEqualTo("FAKElist");
        assertThat(payload.attr("data-medication")).isEqualTo("FAKEmedication");
        assertThat(payload.attr("data-alert")).isEmpty();
        assertThat(payload.attr("data-family-social-history")).isEqualTo("FAKEhistory");
        assertThat(page.select("button[data-on-click=close-window]")).hasSize(1);
        assertThat(page.select("script:not([src])")).isEmpty();
        ArgumentCaptor<DemographicAccessory> created = ArgumentCaptor.forClass(DemographicAccessory.class);
        verify(accessories).persist(created.capture());
        verify(accessories, never()).merge(any());
        assertContent(created.getValue());
    }

    @Test
    void shouldUpdateExistingRecord_whenAllFieldsArePresent() throws Exception {
        DemographicAccessory stored = existing();
        var result = send(complete("42"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.document().select("[data-start=provider.saveDemographicAccessory]")).hasSize(1);
        verify(accessories, never()).persist(any());
        assertContent(stored);
    }

    @Test
    void shouldPreserveLeadingSpacesAndAccents_whenReturningTheAlertToTheChart() throws Exception {
        DemographicAccessory stored = existing();
        String alert = "  FAKE café + thé & lait";
        var result = send(post("42")
                .parameter("xml_Problem_List", "")
                .parameter("xml_Medication", "")
                .parameter("xml_Alert", alert)
                .parameter("xml_Family_Social_History", ""));

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.document().expectFirst("[data-start=provider.saveDemographicAccessory]").attr("data-alert"))
                .isEqualTo(alert);
        assertThat(stored.getContent()).isEqualTo("<xml_Alert>  FAKE café + thé &amp; lait</xml_Alert>");
    }

    @Test
    void shouldReturnTheStoredText_whenTheSameFieldIsSentTwice() throws Exception {
        DemographicAccessory stored = existing();
        var result = send(complete("42").parameter("xml_Medication", "FAKEsecond"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body()).contains("FAKEmedication").doesNotContain("FAKEsecond");
        assertContent(stored);
        assertThat(stored.getContent()).doesNotContain("FAKEsecond");
    }

    @Test
    void shouldUseTheSamePatientForTheCheckAndWrite_whenTheNumberIsRepeated() throws Exception {
        DemographicAccessory stored = existing();
        var result = send(complete("42").parameter("demographic_no", "43"));
        assertThat(result.status()).isEqualTo(200);
        assertContent(stored);
        verify(accessories, never()).find(43);
    }

    private static void assertContent(DemographicAccessory stored) {
        assertThat(stored.getDemographicNo()).isEqualTo(42);
        assertThat(stored.getContent()).contains("<xml_Problem_List>FAKElist</xml_Problem_List>",
                "<xml_Medication>FAKEmedication</xml_Medication>",
                "<xml_Family_Social_History>FAKEhistory</xml_Family_Social_History>",
                "<xml_Extra>FAKEextra</xml_Extra>").doesNotContain("FAKEoriginal");
    }
}
