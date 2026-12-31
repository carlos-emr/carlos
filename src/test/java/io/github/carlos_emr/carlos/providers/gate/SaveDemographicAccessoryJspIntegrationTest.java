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
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleWorkspacePreferenceResolver;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpSession;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.owasp.encoder.Encode;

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
@DisplayName("Encounter accessories submitted directly or through provider control")
class SaveDemographicAccessoryJspIntegrationTest {
    private static final String SAVE = "/provider/SaveDemographicAccessory";
    private static final String CONTROL = "/provider/providercontrol";
    private static final DemographicAccessoryDao accessories = mock(DemographicAccessoryDao.class);
    private static JspRenderServer server;

    @BeforeAll
    static void start(@TempDir Path directory) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .controller(ViewProviderControlController.class,
                        () -> new ViewProviderControlController(security, mock(ScheduleWorkspacePreferenceResolver.class)))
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

    private static JspRenderServer.Request post(String address, String patient) {
        var page = server.open(address).post().parameter("demographic_no", patient);
        if (CONTROL.equals(address)) page.parameter("displaymode", "savedemographicaccessory");
        return page;
    }

    private static JspRenderServer.Request complete(String address, String patient) {
        return post(address, patient)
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
        DemographicAccessory record = new DemographicAccessory();
        record.setDemographicNo(42);
        record.setContent("<xml_Alert>FAKEoriginal</xml_Alert>");
        when(accessories.findCount(42)).thenReturn(1L);
        when(accessories.find(42)).thenReturn(record);
        return record;
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldKeepExistingRecord_whenOnlyPatientNumberArrives(String address) throws Exception {
        var record = existing();
        var result = send(post(address, "42"));
        assertAll(
                () -> assertThat(result.status()).isEqualTo(400),
                () -> assertThat(record.getContent()).isEqualTo("<xml_Alert>FAKEoriginal</xml_Alert>"),
                () -> verifyNoInteractions(accessories));
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldNotCreatePartialRecord_whenOnlyLastFieldIsMissing(String address) throws Exception {
        var result = send(post(address, "42")
                .parameter("xml_Problem_List", "FAKE")
                .parameter("xml_Medication", "")
                .parameter("xml_Alert", ""));
        assertAll(
                () -> assertThat(result.status()).isEqualTo(400),
                () -> verifyNoInteractions(accessories));
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldRejectMalformedPatient_beforeLookingUpRecord(String address) throws Exception {
        assertThat(send(complete(address, "invalid")).status()).isEqualTo(400);
        verifyNoInteractions(accessories);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldKeepPatientCheck_whenTheWholeFormArrives(String address) throws Exception {
        assertThat(send(complete(address, "43")).status()).isEqualTo(403);
        verifyNoInteractions(accessories);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldKeepPatientCheck_beforeTellingThatTheFormIsIncomplete(String address) throws Exception {
        assertThat(send(post(address, "43")).status()).isEqualTo(403);
        verifyNoInteractions(accessories);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldCreateOnceAndReturnFields_whenAnAlertIsIntentionallyEmpty(String address) throws Exception {
        var result = send(complete(address, "42"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body()).contains(
                assignment("xml_Problem_List", "FAKElist"),
                assignment("xml_Medication", "FAKEmedication"),
                assignment("xml_Alert", ""),
                assignment("xml_Family_Social_History", "FAKEhistory"),
                "self.close()");
        ArgumentCaptor<DemographicAccessory> created = ArgumentCaptor.forClass(DemographicAccessory.class);
        verify(accessories).persist(created.capture());
        verify(accessories, never()).merge(any());
        assertContent(created.getValue());
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldUpdateExistingRecord_whenAllFieldsArePresent(String address) throws Exception {
        var record = existing();
        var result = send(complete(address, "42"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body()).contains("self.close()");
        verify(accessories, never()).persist(any());
        assertContent(record);
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldPreserveLeadingSpacesAndAccents_whenReturningTheAlertToTheChart(String address) throws Exception {
        var record = existing();
        String alert = "  FAKE café + thé & lait";
        var result = send(post(address, "42")
                .parameter("xml_Problem_List", "")
                .parameter("xml_Medication", "")
                .parameter("xml_Alert", alert)
                .parameter("xml_Family_Social_History", ""));

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body()).contains(assignment("xml_Alert", alert));
        assertThat(record.getContent()).isEqualTo("<xml_Alert>  FAKE café + thé &amp; lait</xml_Alert>");
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldReturnTheStoredText_whenTheSameFieldIsSentTwice(String address) throws Exception {
        var record = existing();
        var result = send(complete(address, "42").parameter("xml_Medication", "FAKEsecond"));
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.body()).contains("FAKEmedication").doesNotContain("FAKEsecond");
        assertContent(record);
        assertThat(record.getContent()).doesNotContain("FAKEsecond");
    }

    @ParameterizedTest
    @ValueSource(strings = {SAVE, CONTROL})
    void shouldUseTheSamePatientForTheCheckAndWrite_whenTheNumberIsRepeated(String address) throws Exception {
        var record = existing();
        var result = send(complete(address, "42").parameter("demographic_no", "43"));
        assertThat(result.status()).isEqualTo(200);
        assertContent(record);
        verify(accessories, never()).find(43);
    }

    private static String assignment(String field, String value) {
        return "encounter." + field + ".value = \"" + Encode.forJavaScriptBlock(value) + "\";";
    }

    private static void assertContent(DemographicAccessory record) {
        assertThat(record.getDemographicNo()).isEqualTo(42);
        assertThat(record.getContent()).contains("<xml_Problem_List>FAKElist</xml_Problem_List>",
                "<xml_Medication>FAKEmedication</xml_Medication>",
                "<xml_Family_Social_History>FAKEhistory</xml_Family_Social_History>",
                "<xml_Extra>FAKEextra</xml_Extra>").doesNotContain("FAKEoriginal");
    }
}
