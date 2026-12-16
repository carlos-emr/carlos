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
package io.github.carlos_emr.carlos.clinical.summary.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.clinical.summary.*;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.DocumentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import io.github.carlos_emr.carlos.log.LogAction;
import org.mockito.MockedStatic;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AiDocumentSummaryActionUnitTest extends CarlosUnitTestBase {
    private static final String AGENT_PROPERTY = "clinical.ai_summary_generation.agent";
    private static final String PORT_PROPERTY = "clinical.ai_summary_generation.ollama.port";

    private final HttpServletRequest request = mock(HttpServletRequest.class);
    private final HttpServletResponse response = mock(HttpServletResponse.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DocumentManager documents = mock(DocumentManager.class);
    private final DocumentSummaryService summarizer = mock(DocumentSummaryService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final CarlosProperties properties = mock(CarlosProperties.class);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<CarlosProperties> settings;
    private MockedStatic<EDocUtil> visibility;
    private MockedStatic<ClinicalSummaryTextExtractor> reader;
    private AiDocumentSummary2Action action;
    private Document document;
    private CtlDocument link;

    @BeforeEach
    void setUp() throws Exception {
        registerMock(SecurityInfoManager.class, security);
        registerMock(DocumentManager.class, documents);
        registerMock(SavedDocumentSummaryService.class, saved);
        registerMock(io.github.carlos_emr.carlos.managers.DemographicManager.class,
                mock(io.github.carlos_emr.carlos.managers.DemographicManager.class));
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
        settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        visibility = mockStatic(EDocUtil.class);
        reader = mockStatic(ClinicalSummaryTextExtractor.class);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameterValues("documentId")).thenReturn(new String[]{"42"});
        when(security.hasPrivilege(user, "_edoc", "r", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_edoc", "r", 3001)).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 3001)).thenReturn(true);
        when(properties.getProperty(DocumentSummaryService.ENABLED_PROPERTY, "false")).thenReturn("true");
        when(properties.getProperty(ClinicalSummaryGenerationService.ENABLED_PROPERTY, "false")).thenReturn("true");
        link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", 3001, 42));
        when(documents.getCtlDocumentByDocumentId(user, 42)).thenReturn(link);
        EDoc visible = mock(EDoc.class);
        when(visible.getDocId()).thenReturn("42");
        visibility.when(() -> EDocUtil.listDocs(user, "demographic", "3001", "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(visible)));
        document = new Document();
        document.setDocumentNo(42);
        document.setDocdesc("Referral");
        document.setDocfilename("referral.txt");
        document.setContenttype("text/plain");
        document.setStatus('A');
        document.setUpdatedatetime(new Date(1000));
        when(documents.getDocument(user, 42)).thenReturn(document);
        reader.when(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"))
                .thenReturn(new ClinicalSummaryTextExtractor.Extract("Blood work planned.", true, "Complete text."));
        when(summarizer.summarize(anyString())).thenReturn(mock(DocumentSummary.class));
        action = new AiDocumentSummary2Action(summarizer);
    }

    @AfterEach
    void tearDown() {
        reader.close();
        visibility.close();
        settings.close();
        sessions.close();
        servlet.close();
    }

    @Test
    void shouldRenderDraft_whenDocumentStillAuthorizedAndUnchanged() throws Exception {
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
        verify(documents, times(2)).getDocument(user, 42);
        verify(request).setAttribute("documentSummaryGenerated", true);
        verify(response).setHeader("Cache-Control", "no-store");
        verify(response).setHeader("Referrer-Policy", "no-referrer");
        // The audit row names the document and its patient; the note carries no document text.
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "DocumentSummary.generate",
                AiReviewedDocumentSummary2Action.AUDIT_CONTENT, "42", 3001, "documentId=42"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString()), never());
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRenderPreview_withoutInference(String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        configureMalformedModel();
        assertThat(new AiDocumentSummary2Action().execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(properties, never()).getProperty(AGENT_PROPERTY, "ollama");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "OPTIONS"})
    void shouldRejectGeneration_withoutPost(String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        configureMalformedModel();
        assertThat(new AiDocumentSummary2Action().generate()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(405);
        verify(properties, never()).getProperty(AGENT_PROPERTY, "ollama");
        verifyNoInteractions(security, documents);
        sessions.verifyNoInteractions();
        reader.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {DocumentSummaryService.ENABLED_PROPERTY, ClinicalSummaryGenerationService.ENABLED_PROPERTY})
    void shouldHideFeature_whenEitherFlagDisabled(String flag) throws Exception {
        when(properties.getProperty(flag, "false")).thenReturn("false");
        configureMalformedModel();
        assertThat(new AiDocumentSummary2Action().generate()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(404);
        verify(properties, never()).getProperty(AGENT_PROPERTY, "ollama");
        verifyNoInteractions(security, documents);
        sessions.verifyNoInteractions();
    }

    @Test
    void shouldReportSafeRefusal_whenAuthorizedGenerationHasMalformedModelConfiguration() throws Exception {
        configureMalformedModel();
        AiDocumentSummary2Action configuredAction = new AiDocumentSummary2Action();
        verify(properties, never()).getProperty(AGENT_PROPERTY, "ollama");

        assertThat(configuredAction.generate()).isEqualTo(ActionSupport.SUCCESS);

        verify(properties).getProperty(PORT_PROPERTY, "11434");
        verify(request).setAttribute("documentSummaryError",
                "The configured document summary agent is unavailable. The original document is unchanged.");
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "DocumentSummary.generateRejected",
                AiReviewedDocumentSummary2Action.AUDIT_CONTENT, "42", 3001, "documentId=42"));
    }

    private void configureMalformedModel() {
        when(properties.getProperty(AGENT_PROPERTY, "ollama")).thenReturn("ollama");
        when(properties.getProperty(PORT_PROPERTY, "11434")).thenReturn("FAKE-invalid-model-port");
    }

    // The flag check comes first, so a switched-off feature never answers 405 or 403.
    @ParameterizedTest
    @CsvSource({"generate,GET", "generate,PUT", "preview,POST", "preview,DELETE"})
    void shouldHideFeature_forEveryMethodWhenDisabled(String operation, String method) throws Exception {
        when(request.getMethod()).thenReturn(method);
        when(properties.getProperty(DocumentSummaryService.ENABLED_PROPERTY, "false")).thenReturn("false");
        assertThat("generate".equals(operation) ? action.generate() : action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(404);
        verify(response, never()).sendError(405);
        verify(response, never()).setHeader(eq("Allow"), anyString());
        verifyNoInteractions(security, documents, summarizer);
        sessions.verifyNoInteractions();
    }

    @Test
    void shouldOfferChartUpdates_whenAllThreeFlagsOnAndTextComplete() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(properties.getProperty(anyString(), eq("false"))).thenReturn("true");
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("chartUpdatesEnabled", true);
    }

    @Test
    void shouldHideChartUpdates_whenChartUpdateFlagOff() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(properties.getProperty(anyString(), eq("false"))).thenReturn("true");
        when(properties.getProperty(ChartUpdateProposals.ENABLED, "false")).thenReturn("false");
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("chartUpdatesEnabled", false);
    }

    // The link must follow the same switch as the eChart header, layout and document report.
    @Test
    void shouldHideChartUpdates_whenSharedSwitchOff() throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(properties.getProperty(anyString(), eq("false"))).thenReturn("true");
        try (MockedStatic<ChartUpdateContext> shared = mockStatic(ChartUpdateContext.class)) {
            shared.when(ChartUpdateContext::enabled).thenReturn(false);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            shared.verify(ChartUpdateContext::enabled);
        }
        verify(request).setAttribute("chartUpdatesEnabled", false);
    }

    // Partial, blank or empty text cannot back a reviewed chart update, even with every flag on.
    @ParameterizedTest
    @CsvSource(value = {"Blood work planned.|false", "'   '|true", "''|true"}, delimiter = '|')
    void shouldHideChartUpdates_whenTextPartialOrBlank(String text, boolean complete) throws Exception {
        when(request.getMethod()).thenReturn("GET");
        when(properties.getProperty(anyString(), eq("false"))).thenReturn("true");
        reader.when(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"))
                .thenReturn(new ClinicalSummaryTextExtractor.Extract(text, complete, "Extraction note."));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("chartUpdatesEnabled", false);
    }

    @Test
    void shouldDenyAccess_withoutPrivilegeOrLogin() {
        configureMalformedModel();
        AiDocumentSummary2Action configuredAction = new AiDocumentSummary2Action();
        when(security.hasPrivilege(user, "_edoc", "r", null)).thenReturn(false);
        assertThatThrownBy(configuredAction::generate).isInstanceOf(SecurityException.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(null);
        assertThatThrownBy(configuredAction::generate).isInstanceOf(SecurityException.class);
        verify(properties, never()).getProperty(AGENT_PROPERTY, "ollama");
        verifyNoInteractions(documents);
        reader.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldDenyDocument_whenPatientDocumentAccessUnavailable(String method) {
        when(request.getMethod()).thenReturn(method);
        when(security.hasPrivilege(user, "_edoc", "r", 3001)).thenReturn(false);
        assertThatThrownBy(() -> {
            if ("POST".equals(method)) action.generate();
            else action.execute();
        }).isInstanceOf(SecurityException.class);
        visibility.verifyNoInteractions();
        reader.verifyNoInteractions();
        verifyNoInteractions(summarizer);
        verify(documents, never()).getDocument(user, 42);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    void shouldDenyDocument_whenPatientRecordAccessUnavailable(String method) {
        when(request.getMethod()).thenReturn(method);
        when(security.isAllowedAccessToPatientRecord(user, 3001)).thenReturn(false);
        assertThatThrownBy(() -> {
            if ("POST".equals(method)) action.generate();
            else action.execute();
        }).isInstanceOf(SecurityException.class);
        visibility.verifyNoInteractions();
        reader.verifyNoInteractions();
        verifyNoInteractions(summarizer);
        verify(documents, never()).getDocument(user, 42);
    }

    @Test
    void shouldDenyDraft_whenPatientDocumentAccessRevokedDuringGeneration() throws Exception {
        when(summarizer.summarize(anyString())).thenAnswer(call -> {
            when(security.hasPrivilege(user, "_edoc", "r", 3001)).thenReturn(false);
            return mock(DocumentSummary.class);
        });
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verify(documents).getDocument(user, 42);
        reader.verify(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"));
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        verify(request, never()).setAttribute(eq("documentSummaryOverview"), any());
        verify(request, never()).setAttribute(eq("documentSummaryPoints"), any());
    }

    @Test
    void shouldDenyDraft_whenPatientRecordAccessRevokedDuringGeneration() throws Exception {
        when(summarizer.summarize(anyString())).thenAnswer(call -> {
            when(security.isAllowedAccessToPatientRecord(user, 3001)).thenReturn(false);
            return mock(DocumentSummary.class);
        });
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verify(documents).getDocument(user, 42);
        reader.verify(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"));
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        verify(request, never()).setAttribute(eq("documentSummaryOverview"), any());
        verify(request, never()).setAttribute(eq("documentSummaryPoints"), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"document", "record"})
    void shouldDenyDraft_whenDocumentRelinkedToRestrictedPatient(String restriction) throws Exception {
        EDoc visible = mock(EDoc.class);
        when(visible.getDocId()).thenReturn("42");
        visibility.when(() -> EDocUtil.listDocs(user, "demographic", "3002", "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(visible)));
        when(security.hasPrivilege(user, "_edoc", "r", 3002)).thenReturn(!"document".equals(restriction));
        when(security.isAllowedAccessToPatientRecord(user, 3002)).thenReturn(!"record".equals(restriction));
        when(summarizer.summarize(anyString())).thenAnswer(call -> {
            link.getId().setModuleId(3002);
            return mock(DocumentSummary.class);
        });
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verify(documents).getDocument(user, 42);
        reader.verify(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"));
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        verify(request, never()).setAttribute(eq("documentSummaryOverview"), any());
        verify(request, never()).setAttribute(eq("documentSummaryPoints"), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "0", "-1", "1.0", " 42", "2147483648", "../42"})
    void shouldRejectId_whenMalformed(String id) throws Exception {
        when(request.getParameterValues("documentId")).thenReturn(new String[]{id});
        assertThat(action.generate()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(400);
        verifyNoInteractions(documents, summarizer);
    }

    @Test
    void shouldRejectId_whenMissingOrRepeated() throws Exception {
        when(request.getParameterValues("documentId")).thenReturn(null, new String[]{"42", "43"});
        assertThat(action.generate()).isEqualTo(ActionSupport.NONE);
        assertThat(action.generate()).isEqualTo(ActionSupport.NONE);
        verify(response, times(2)).sendError(400);
        verifyNoInteractions(documents, summarizer);
    }

    @Test
    void shouldDenyHiddenDocument_beforeReadingFile() {
        visibility.when(() -> EDocUtil.listDocs(user, "demographic", "3001", "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>());
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verifyNoInteractions(summarizer);
        reader.verifyNoInteractions();
    }

    @Test
    void shouldDenyNonPatientDocument_beforeReadingFile() {
        link.getId().setModule("provider");
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verifyNoInteractions(summarizer);
        reader.verifyNoInteractions();
    }

    @Test
    void shouldDenyDeletedDocument_beforeReadingFile() {
        document.setStatus('D');
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verifyNoInteractions(summarizer);
        reader.verifyNoInteractions();
    }

    @Test
    void shouldDisableGeneration_whenTextUnavailable() throws Exception {
        reader.when(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"))
                .thenThrow(new IOException("private filename"));
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryAllowed", false);
        verifyNoInteractions(summarizer);
    }

    @Test
    void shouldDisableGeneration_whenStoredFilenameIsRejected() throws Exception {
        reader.when(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"))
                .thenThrow(new io.github.carlos_emr.carlos.utility.FileValidationException("Invalid filename"));
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryAllowed", false);
        verifyNoInteractions(summarizer);
    }

    @Test
    void shouldDiscardDraft_whenFileTextChanges() throws Exception {
        reader.when(() -> ClinicalSummaryTextExtractor.document("referral.txt", "text/plain"))
                .thenReturn(new ClinicalSummaryTextExtractor.Extract("Blood work planned.", true, "Complete text."),
                        new ClinicalSummaryTextExtractor.Extract("Blood work cancelled.", true, "Complete text."));
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute(eq("documentSummaryError"), contains("changed during generation"));
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "DocumentSummary.generateRejected",
                AiReviewedDocumentSummary2Action.AUDIT_CONTENT, "42", 3001, "documentId=42"));
    }

    @Test
    void shouldDiscardDraft_whenMutableMetadataChanges() throws Exception {
        when(summarizer.summarize(anyString())).thenAnswer(call -> {
            document.getUpdatedatetime().setTime(2000);
            return mock(DocumentSummary.class);
        });
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute(eq("documentSummaryError"), contains("changed during generation"));
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
    }

    @Test
    void shouldDenyDraft_whenPrivilegeRevokedDuringGeneration() {
        when(security.hasPrivilege(user, "_edoc", "r", null)).thenReturn(true, false);
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
    }

    @Test
    void shouldDenyDraft_whenVisibilityRevokedDuringGeneration() {
        // Initial visibility is allowed; after inference the document disappears from the list.
        EDoc visible = mock(EDoc.class);
        when(visible.getDocId()).thenReturn("42");
        visibility.when(() -> EDocUtil.listDocs(user, "demographic", "3001", "all", EDocUtil.PRIVATE,
                EDocUtil.EDocSort.OBSERVATIONDATE, "active")).thenReturn(new ArrayList<>(List.of(visible)), new ArrayList<>());
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class);
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
    }

    private static io.github.carlos_emr.carlos.commn.model.Demographic patient(boolean fixture) {
        var demographic = mock(io.github.carlos_emr.carlos.commn.model.Demographic.class);
        when(demographic.getChartNo()).thenReturn("NHSSYN001");
        when(demographic.getAlias()).thenReturn(fixture ? "NHS synthetic 28570119-9cdc-4120-98c0-4edb76cf36a3" : "FAKE real");
        when(demographic.getDisplayName()).thenReturn("FAKE-NHS Wells, Judith Ada");
        return demographic;
    }

    /** Design v2 D1: with the clinic AI machine configured, a real patient's document never goes through the plain route. */
    @Test
    void shouldRefuseARealPatient_whenTheClinicMachineIsConfigured() throws Exception {
        var demographics = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        // Built before the outer stubbing: patient() stubs its own mock, which Mockito refuses inside an open when(...).
        var real = patient(false);
        when(demographics.getDemographic(user, Integer.valueOf(3001))).thenReturn(real);
        action = new AiDocumentSummary2Action(summarizer, demographics, () -> true);
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(summarizer);
        verify(request).setAttribute(eq("documentSummaryError"), any());
        verify(request, never()).setAttribute(eq("documentSummaryGenerated"), any());
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "DocumentSummary.generateRejected",
                AiReviewedDocumentSummary2Action.AUDIT_CONTENT, "42", 3001, "documentId=42,reason=reviewed_route_only"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(eq(user), eq("DocumentSummary.generate"), anyString(),
                anyString(), anyInt(), anyString()), never());
    }

    @Test
    void shouldRefuse_whenTheClinicMachineIsConfiguredAndThePatientCannotBeRead() throws Exception {
        var demographics = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        action = new AiDocumentSummary2Action(summarizer, demographics, () -> true);
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(summarizer);
        action = new AiDocumentSummary2Action(summarizer, null, () -> true);
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verifyNoInteractions(summarizer);
    }

    @Test
    void shouldSummariseASyntheticFixture_whenTheClinicMachineIsConfigured() throws Exception {
        var demographics = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var fixture = patient(true);
        when(demographics.getDemographic(user, Integer.valueOf(3001))).thenReturn(fixture);
        action = new AiDocumentSummary2Action(summarizer, demographics, () -> true);
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
    }

    @Test
    void shouldNotReadThePatient_whenAnotherAdapterIsConfigured() throws Exception {
        var demographics = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        action = new AiDocumentSummary2Action(summarizer, demographics, () -> false);
        assertThat(action.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
        verifyNoInteractions(demographics);
    }

    // ---- Saved summaries (S2): off by default; when on, reuse on open, save after generating, honour the opt-out.

    private static final String SHA = "a".repeat(64);
    private static final DocumentSummaryKey KEY = new DocumentSummaryKey(42, SHA, "single-document-summary/1", "b".repeat(64),
            "ollama/fake@sha256:01", "en");
    private final SavedDocumentSummaryService saved = mock(SavedDocumentSummaryService.class);

    private AiDocumentSummary2Action savedOn() throws Exception {
        when(properties.getProperty(SavedDocumentSummaryService.ENABLED_PROPERTY, "false")).thenReturn("true");
        when(saved.currentKey(eq(42), eq(3001), any())).thenReturn(java.util.Optional.of(KEY));
        when(saved.findCurrent(eq(user), eq(KEY), any())).thenReturn(java.util.Optional.empty());
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        return new AiDocumentSummary2Action(summarizer, saved);
    }

    @Test
    void shouldOnlyReadTheOptOut_whenTheFlagIsOff() throws Exception {
        var withService = new AiDocumentSummary2Action(summarizer, saved);
        assertThat(withService.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
        verify(saved).summariesRefused(3001);
        verifyNoMoreInteractions(saved);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseEverySummaryAndChartUpdates_whenThePatientOptedOutWhateverTheFlag(boolean savedOn) throws Exception {
        var withSaved = savedOn ? savedOn() : new AiDocumentSummary2Action(summarizer, saved);
        when(saved.summariesRefused(3001)).thenReturn(true);
        assertThat(withSaved.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer, never()).summarize(anyString());
        verify(request).setAttribute("documentSummaryOptedOut", true);
        verify(request).setAttribute("documentSummaryAllowed", false);
        verify(request).setAttribute("documentSummaryReviewAvailable", false);
        // Checked before the file is read: an opted-out patient's document is not even text-extracted (review b).
        reader.verifyNoInteractions();
        // The last word on chart updates is "off", whatever the three flags said earlier on the page.
        var chartUpdates = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(request, org.mockito.Mockito.atLeastOnce()).setAttribute(eq("chartUpdatesEnabled"), chartUpdates.capture());
        assertThat(chartUpdates.getAllValues().getLast()).isEqualTo(false);
        verify(saved, never()).findCurrent(any(), any(), any());
        verify(saved, never()).saveDraft(any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldAskOnlyForSummariesThisRouteMade_whenLookingForASavedOne() throws Exception {
        var withSaved = savedOn();
        when(summarizer.summarize(anyString())).thenReturn(DocumentSummaryTestFactory.of("FAKE new overview"));
        when(saved.saveDraft(any(), anyInt(), any(), any(), any(), any()))
                .thenReturn(DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED));
        withSaved.generate();
        // A SCHEDULED summary of a real patient is never shown on the plain route (review S2, D1).
        verify(saved).findCurrent(user, KEY, java.util.EnumSet.of(Origin.INTERACTIVE));
    }

    @Test
    void shouldShowTheSavedSummaryWithoutTheModel_whenOneIsCurrent() throws Exception {
        var withSaved = savedOn();
        var row = new SavedDocumentSummary("0f8fad5b-d9cb-469f-a165-70867728950e", KEY, 3001, Origin.INTERACTIVE, "999998",
                new DraftPayload("{\"overview\":\"FAKE saved overview\",\"points\":[]}"), java.util.Optional.empty(), null, null,
                TraceCounts.NONE, java.time.Instant.parse("2026-12-03T12:00:00Z"), 0);
        when(saved.findCurrent(eq(user), eq(KEY), any())).thenReturn(java.util.Optional.of(row));
        assertThat(withSaved.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer, never()).summarize(anyString());
        verify(request).setAttribute("documentSummaryOverview", "FAKE saved overview");
        verify(request).setAttribute("documentSummaryGenerated", true);
        verify(request).setAttribute(eq("documentSummarySavedAt"), anyString());
        verify(saved, never()).saveDraft(any(), anyInt(), any(), any(), any(), any());
    }

    @Test
    void shouldSaveTheNewSummaryAsInteractive_whenNoneIsCurrent() throws Exception {
        var withSaved = savedOn();
        when(summarizer.summarize(anyString())).thenReturn(DocumentSummaryTestFactory.of("FAKE new overview"));
        when(saved.saveDraft(any(), anyInt(), any(), any(), any(), any()))
                .thenReturn(DocumentSummarySaveResult.refused(DocumentSummarySaveResult.Outcome.REFUSED_DOCUMENT_CHANGED));
        assertThat(withSaved.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
        verify(saved).saveDraft(eq(KEY), eq(3001), eq(Origin.INTERACTIVE), eq("999998"), any(DraftPayload.class), eq(TraceCounts.NONE));
        verify(request).setAttribute("documentSummarySaveOutcome", "REFUSED_DOCUMENT_CHANGED");
        verify(request).setAttribute("documentSummaryGenerated", true);
    }

    @Test
    void shouldStillShowTheSummary_whenSavingFails() throws Exception {
        var withSaved = savedOn();
        when(summarizer.summarize(anyString())).thenReturn(DocumentSummaryTestFactory.of("FAKE new overview"));
        when(saved.saveDraft(any(), anyInt(), any(), any(), any(), any())).thenThrow(new IllegalStateException("no keyring"));
        assertThat(withSaved.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(request).setAttribute("documentSummaryGenerated", true);
        verify(request, never()).setAttribute(eq("documentSummarySaveOutcome"), any());
    }

    @Test
    void shouldGenerateWithoutSaving_whenNoKeyCanBeBuilt() throws Exception {
        var withSaved = savedOn();
        when(saved.currentKey(eq(42), eq(3001), any())).thenReturn(java.util.Optional.empty());
        assertThat(withSaved.generate()).isEqualTo(ActionSupport.SUCCESS);
        verify(summarizer).summarize("Blood work planned.");
        verify(saved, never()).findCurrent(any(), any(), any());
        verify(saved, never()).saveDraft(any(), anyInt(), any(), any(), any(), any());
    }
}
