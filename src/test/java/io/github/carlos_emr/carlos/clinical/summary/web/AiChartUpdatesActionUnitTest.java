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
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.clinical.summary.*;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

class AiChartUpdatesActionUnitTest extends CarlosUnitTestBase {
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ChartUpdateContext context = mock(ChartUpdateContext.class);
    private final ReviewedChartUpdateService writer = mock(ReviewedChartUpdateService.class);
    private final ChartUpdateProposals generator = mock(ChartUpdateProposals.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;
    private MockedStatic<CarlosProperties> settings;
    private CarlosProperties properties;
    private AiChartUpdates2Action action;
    private ChartUpdateContext.Snapshot snapshot;
    private ChartUpdateReview review;
    private ChartUpdateProposals.Proposal proposal;

    @BeforeEach void setUp() throws Exception {
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
        properties = mock(CarlosProperties.class);
        settings = mockStatic(CarlosProperties.class);
        settings.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty(anyString(), eq("false"))).thenReturn("true");
        when(user.getLoggedInProviderNo()).thenReturn("101");
        request.setMethod("POST");
        request.setParameter("documentId", "42");
        snapshot = new ChartUpdateContext.Snapshot(42, 3001, "Synthetic patient", "Synthetic", "2026-09-28", "Review symptoms.",
                "source", "original-bytes", "fresh", "10016", "1", List.of());
        when(context.load(user, 42, request)).thenReturn(snapshot);
        proposal = new ChartUpdateProposals.Proposal("tickler", "Review symptoms.");
        when(generator.generateReport(snapshot.source())).thenReturn(new ChartUpdateProposals.Report(List.of(proposal), null));
        review = new ChartUpdateReview("101", snapshot, List.of(proposal));
        request.getSession().setAttribute(ChartUpdateReview.SESSION_KEY, review);
        request.setParameter("reviewToken", review.getToken());
        request.setParameter("proposalKey", proposal.key());
        action = new AiChartUpdates2Action(context, writer, providers, generator);
    }
    @AfterEach void tearDown() {
        settings.close();
        sessions.close();
        servlet.close();
    }

    @Test void shouldRetainTheSignedProgramOnRedirectAfterGeneration() throws Exception {
        var chart = new MockHttpServletRequest();
        chart.setSession(request.getSession());
        chart.setParameter("demographicNo", "3001");
        ChartProgramContext.remember(chart, "10016");
        String token = ChartProgramContext.token(chart);
        request.setParameter(ChartProgramContext.PARAMETER, token);
        action.generate();
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/documentManager/AiChartUpdates?documentId=42&chartContext=" + token);
    }

    @Test void shouldWithholdPriorOutcomesAndKeepTheReviewBoundToItsProgram() throws Exception {
        review.recordSaved(proposal.key(), new ReviewedChartUpdateService.Result("tickler", 123, false));
        when(context.load(user, 42, request)).thenReturn(new ChartUpdateContext.Snapshot(42, 3001,
                snapshot.patientLabel(), snapshot.title(), snapshot.date(), snapshot.source(), snapshot.sourceHash(),
                snapshot.originalSha256(), "other-program", "10017", snapshot.role(), List.of()));
        request.setMethod("GET");
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("chartUpdateRows")).isNull();
        assertThat(request.getAttribute("chartUpdateError").toString()).contains("chart program or role changed");
        assertThat(review.getFingerprint()).isEqualTo(snapshot.fingerprint());
        verifyNoInteractions(writer);
    }

    @Test void shouldAvoidGenerationAndWrites_whenPreviewing() throws Exception {
        request.setMethod("GET");
        assertThat(action.execute()).isEqualTo("success");
        assertThat(request.getAttribute("chartUpdateSource")).isEqualTo(snapshot.source());
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyNoInteractions(generator, writer);
    }

    @Test void shouldCheckAvailability_withoutGeneratingOrChangingReviewState() throws Exception {
        request.setMethod("GET");
        request.addHeader("Accept", "application/json");
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"available\":true}");
        assertThat(request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY)).isSameAs(review);
        assertThat(request.getAttribute("chartUpdateSource")).isNull();
        verify(context, times(1)).load(user, 42, request);
        verifyNoInteractions(generator, writer);
    }

    @Test void shouldReturnUnavailableMessage_withoutRenderingAnEmptyPatientPage() throws Exception {
        request.setMethod("GET");
        request.addHeader("Accept", "application/json");
        when(context.load(user, 42, request)).thenThrow(new IllegalStateException("Document text is unavailable. Reopen the original."));
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getContentAsString()).contains("\"available\":false", "Document text is unavailable", "\"originalAvailable\":true");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        verify(context, times(1)).load(user, 42, request);
        verifyNoInteractions(generator, writer);
    }

    /** The Accept header only chooses the representation; the same authorization runs for either one. */
    @Test void shouldAnswerAsJson_whenTheAcceptHeaderListsJsonAmongOtherTypes() throws Exception {
        request.setMethod("GET");
        request.addHeader("Accept", "text/html;q=0.8, application/json;q=0.9, */*;q=0.1");
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getContentAsString()).isEqualTo("{\"available\":true}");
        verify(context, times(1)).load(user, 42, request);
    }

    @Test void shouldRenderThePage_whenTheAcceptHeaderDoesNotAskForJson() throws Exception {
        request.setMethod("GET");
        request.addHeader("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.8");
        assertThat(action.execute()).isEqualTo("success");
        assertThat(request.getAttribute("chartUpdateSource")).isEqualTo(snapshot.source());
    }

    /**
     * A container that stores sessions serializes every attribute. The review holds chart and document text, so what it writes
     * is an empty marker; read back, the marker is "no current review" and the action asks for the proposals again instead of
     * failing on a cast.
     */
    @Test void shouldWriteNoChartText_andReadARestoredSessionAsNoReview() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.io.ObjectOutputStream(bytes)) {
            out.writeObject(review);
        }
        String written = new String(bytes.toByteArray(), java.nio.charset.StandardCharsets.ISO_8859_1);
        assertThat(written).doesNotContain("Review symptoms.", "Synthetic patient", review.getToken(), "101");
        Object restored;
        try (var in = new java.io.ObjectInputStream(new java.io.ByteArrayInputStream(bytes.toByteArray()))) {
            restored = in.readObject();
        }
        assertThat(restored).isNotInstanceOf(ChartUpdateReview.class);
        assertThat(ChartUpdateReview.current(restored)).isNull();
        assertThat(ChartUpdateReview.current(null)).isNull();
        assertThat(ChartUpdateReview.current(review)).isSameAs(review);

        request.getSession().setAttribute(ChartUpdateReview.SESSION_KEY, restored);
        request.setMethod("POST");
        assertThat(action.dismiss()).isEqualTo("success");
        assertThat(request.getAttribute("chartUpdateError")).isEqualTo("Generate proposals before reviewing an update.");
        verifyNoInteractions(writer, generator);
    }

    @Test void shouldHideOriginal_whenTheSourceFileIsMissing() throws Exception {
        request.setMethod("GET");
        request.addHeader("Accept", "application/json");
        when(context.load(user, 42, request)).thenThrow(new ChartUpdateContext.OriginalDocumentMissingException());
        assertThat(action.execute()).isEqualTo("none");
        assertThat(response.getContentAsString()).contains("\"available\":false", "\"originalAvailable\":false",
                "original document file is missing");
        verifyNoInteractions(generator, writer);
    }

    @Test void shouldKeepAuthorizationEnforced_forAvailabilityRequests() {
        request.setMethod("GET");
        request.addHeader("Accept", "application/json");
        when(context.load(user, 42, request)).thenThrow(new SecurityException("Denied"));
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(generator, writer);
    }

    @Test void shouldRejectMutation_whenMethodIsGet() throws Exception {
        request.setMethod("GET");
        assertThat(action.apply()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(context, generator, writer);
    }

    // The flag check comes first, so a switched-off feature never answers 405.
    @ParameterizedTest
    @CsvSource({"view,GET", "view,POST", "generate,POST", "generate,GET", "apply,GET", "dismiss,PUT"})
    void shouldHideFeature_forEveryMethodWhenDisabled(String operation, String method) throws Exception {
        when(properties.getProperty(ChartUpdateProposals.ENABLED, "false")).thenReturn("false");
        request.setMethod(method);
        String result = switch (operation) {
            case "view" -> action.execute();
            case "generate" -> action.generate();
            case "apply" -> action.apply();
            default -> action.dismiss();
        };
        assertThat(result).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Allow")).isNull();
        verifyNoInteractions(context, generator, writer);
        sessions.verifyNoInteractions();
    }

    @Test void shouldRejectRequest_whenSessionMissingOrDocumentDuplicated() throws Exception {
        request.setParameter("documentId", "42", "43");
        assertThat(action.generate()).isEqualTo("none");
        assertThat(response.getStatus()).isEqualTo(400);
        request.setParameter("documentId", "42");
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(null);
        assertThatThrownBy(action::generate).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_edoc)");
        verifyNoInteractions(context, generator, writer);
    }

    @Test void shouldRecheckSnapshot_beforeCreatingReview() throws Exception {
        action.generate();
        assertThat(request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY)).isNotSameAs(review);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/documentManager/AiChartUpdates?documentId=42");
        // Before and after generation only: the 303 target performs its own fresh load.
        verify(context, times(2)).load(user, 42, request);
        verifyNoInteractions(writer);
        // The audit row names the document and the patient; no proposal text reaches any column.
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "ChartUpdates.generate",
                LogConst.CON_AI_CHART_UPDATE, "42", 3001, "documentId=42"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString()), never());
    }

    /** Design v2 D1: with the clinic AI machine, a real patient's document never reaches chart-update generation. */
    @Test void shouldRefuseGenerationBeforeAnyAgent_forARealPatientWithTheClinicMachine() throws Exception {
        action = new AiChartUpdates2Action(context, writer, providers, generator, (who, patientId) -> false);
        assertThat(action.generate()).isEqualTo("success");
        assertThat(request.getAttribute("chartUpdateError")).isEqualTo(AiChartUpdates2Action.FIXTURE_ONLY);
        assertThat(request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY)).isSameAs(review);
        verifyNoInteractions(generator, writer);
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "ChartUpdates.generateRejected",
                LogConst.CON_AI_CHART_UPDATE, "42", 3001, "documentId=42,reason=fixture_only"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq("ChartUpdates.generate"), anyString(), anyString(),
                anyInt(), anyString()), never());
    }

    @Test void shouldGenerate_forAFixturePatientWithTheClinicMachine() throws Exception {
        action = new AiChartUpdates2Action(context, writer, providers, generator, (who, patientId) -> patientId == 3001);
        action.generate();
        assertThat(response.getStatus()).isEqualTo(303);
        verify(generator).generateReport(snapshot.source());
    }

    @Test void shouldAllowOnlyFixturePatients_whenTheClinicAgentIsConfigured() {
        var demographics = mock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        var scope = AiChartUpdates2Action.fixtureOnlyWithClinicAgent(demographics);
        // Built before the outer stubbing: patient() stubs its own mock, which Mockito refuses inside an open when(...).
        var fixture = patient(true);
        var real = patient(false);
        when(demographics.getDemographic(user, Integer.valueOf(3001))).thenReturn(fixture);
        when(demographics.getDemographic(user, Integer.valueOf(3002))).thenReturn(real);
        // Another agent: today's behaviour, the patient is not even looked up.
        when(properties.getProperty("clinical.ai_summary_generation.agent", "ollama")).thenReturn("http");
        assertThat(scope.mayGenerate(user, 3002)).isTrue();
        verifyNoInteractions(demographics);
        when(properties.getProperty("clinical.ai_summary_generation.agent", "ollama")).thenReturn("clinic");
        assertThat(scope.mayGenerate(user, 3001)).isTrue();
        assertThat(scope.mayGenerate(user, 3002)).isFalse();
        assertThat(scope.mayGenerate(user, 3003)).isFalse();   // no readable demographic
    }

    private static io.github.carlos_emr.carlos.commn.model.Demographic patient(boolean fixture) {
        var demographic = mock(io.github.carlos_emr.carlos.commn.model.Demographic.class);
        when(demographic.getChartNo()).thenReturn("NHSSYN001");
        when(demographic.getAlias()).thenReturn(fixture ? "NHS synthetic 28570119-9cdc-4120-98c0-4edb76cf36a3" : "FAKE real");
        when(demographic.getDisplayName()).thenReturn("FAKE-NHS Wells, Judith Ada");
        return demographic;
    }

    @Test void shouldSuggestAssignee_onlyWhenClinicianIsActive() throws Exception {
        var provider = new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo("101");
        when(providers.getActiveProviders()).thenReturn(List.of(provider));
        action.generate();
        var active = (ChartUpdateReview) request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY);
        assertThat(active.draft(proposal.key()).assignee()).isEqualTo("101");
        when(providers.getActiveProviders()).thenReturn(List.of());
        action.generate();
        var inactive = (ChartUpdateReview) request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY);
        assertThat(inactive.draft(proposal.key()).assignee()).isEmpty();
        verifyNoInteractions(writer);
    }

    @Test void shouldKeepOtherDraftsWithoutApproval_whenSavingOneProposal() throws Exception {
        var other = new ChartUpdateProposals.Proposal("history", "Suspected asthma.");
        review = new ChartUpdateReview("101", snapshot, List.of(proposal, other));
        request.getSession().setAttribute(ChartUpdateReview.SESSION_KEY, review);
        request.setParameter("reviewToken", review.getToken());
        request.setParameter("entryText", "Edited reminder");
        request.setParameter("draft." + other.key() + ".entryText", "Clinician history edit");
        request.setParameter("draft." + other.key() + ".destination", "Concerns");
        request.setParameter("draft." + other.key() + ".confirmed", "true");
        action.dismiss();
        verify(context, times(1)).load(user, 42, request);
        request.setMethod("GET");
        action.execute();
        assertThat(review.draft(other.key()).text()).isEqualTo("Clinician history edit");
        assertThat(review.draft(other.key()).destination()).isEqualTo("Concerns");
        assertThat(request.getAttribute("chartUpdateRemaining")).isEqualTo(1);
        verifyNoInteractions(writer);
    }

    @Test void shouldRejectOversizedDraftBeforeWriting_whenSubmittedWithApproval() throws Exception {
        request.setParameter("entryText", "x".repeat(2001));
        action.apply();
        assertThat(request.getAttribute("chartUpdateError")).isEqualTo("Invalid review draft.");
        assertThat(request.getAttribute("chartUpdateCurrent")).isEqualTo(proposal.key());
        verifyNoInteractions(writer);
    }

    @Test void shouldRejectDraft_whenSectionIsNotAKnownCode() throws Exception {
        var other = new ChartUpdateProposals.Proposal("history", "Suspected asthma.");
        review = new ChartUpdateReview("101", snapshot, List.of(proposal, other));
        request.getSession().setAttribute(ChartUpdateReview.SESSION_KEY, review);
        request.setParameter("reviewToken", review.getToken());
        request.setParameter("entryText", "Edited reminder");
        request.setParameter("draft." + other.key() + ".entryText", "Clinician history edit");
        request.setParameter("draft." + other.key() + ".destination", "<svg onload=alert()>");
        action.dismiss();
        assertThat(request.getAttribute("chartUpdateError")).isEqualTo("Invalid review draft.");
        // Nothing from the refused form is kept, the valid fields included.
        assertThat(review.draft(other.key()).destination()).isNotEqualTo("<svg onload=alert()>");
        assertThat(review.draft(proposal.key()).text()).isNotEqualTo("Edited reminder");
        assertThat(review.hasOutcome(proposal.key())).isFalse();
        verifyNoInteractions(writer);
    }

    @Test void shouldRefuseToRenderStaleProposals_whenOnlyOriginalBytesChanged() throws Exception {
        request.setMethod("GET");
        when(context.load(user, 42, request)).thenReturn(new ChartUpdateContext.Snapshot(
                42, 3001, "Synthetic patient", "Synthetic", "2026-09-28", snapshot.source(),
                snapshot.sourceHash(), "changed-bytes", snapshot.fingerprint(), "10016", "1", List.of()));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("chartUpdateError")).isEqualTo("The source changed. Generate proposals again.");
        assertThat(request.getAttribute("chartUpdateRows")).isNull();
        verifyNoInteractions(writer);
    }

    @Test void shouldDiscardGeneration_whenSourceOrChartChanged() throws Exception {
        var changed = new ChartUpdateContext.Snapshot(42, 3001, "Synthetic patient", "Synthetic", "", snapshot.source(),
                "source", "original-bytes", "changed", "10016", "1", List.of());
        when(context.load(user, 42, request)).thenReturn(snapshot, changed);
        action.generate();
        assertThat(request.getAttribute("chartUpdateError").toString()).contains("changed during generation");
        assertThat(request.getSession().getAttribute(ChartUpdateReview.SESSION_KEY)).isSameAs(review);
        verifyNoInteractions(writer);
    }

    @Test void shouldRequireValidToken_whenDismissingWithoutWrites() throws Exception {
        request.setParameter("reviewToken", "forged");
        assertThatThrownBy(action::dismiss).isInstanceOf(SecurityException.class);
        assertThat(review.hasOutcome(proposal.key())).isFalse();
        request.setParameter("reviewToken", review.getToken());
        action.dismiss();
        assertThat(review.outcome(proposal.key(), snapshot)).contains("Nothing saved");
        // The review reopens after the suggestion just dismissed.
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location"))
                .isEqualTo("/documentManager/AiChartUpdates?documentId=42#after-" + proposal.key());
        verifyNoInteractions(writer, generator);
    }

    @Test void shouldUseSessionProposalAndFingerprint_whenApprovingOnce() throws Exception {
        request.setParameter("entryText", "Clinician edit");
        request.setParameter("dueDate", "2026-10-12");
        request.setParameter("assignee", "101");
        request.setParameter("confirmed", "true");
        request.setParameter("chartFingerprint", "fresh");
        // These are untrusted extras, not authority to choose another chart or source.
        request.setParameter("patientId", "9999");
        request.setParameter("kind", "prescription");
        when(writer.apply(eq(user), eq(review), eq(review.getToken()), eq(proposal.key()), any(), eq(request)))
                .thenReturn(new ReviewedChartUpdateService.Result("tickler", 123, false));
        action.apply();
        action.apply();
        verify(writer, times(1)).apply(eq(user), eq(review), eq(review.getToken()), eq(proposal.key()),
                argThat(approval -> approval.text().equals("Clinician edit") && approval.confirmed()
                        && approval.fingerprint().equals("fresh")), eq(request));
        assertThat(review.outcome(proposal.key(), snapshot)).isEqualTo("Saved: tickler");
        var visible = new ChartUpdateContext.Snapshot(42, 3001, snapshot.patientLabel(), snapshot.title(), snapshot.date(),
                snapshot.source(), snapshot.sourceHash(), snapshot.originalSha256(), snapshot.fingerprint(),
                snapshot.program(), snapshot.role(), List.of(new ChartUpdateContext.Entry("tickler-123", "tickler", "Synthetic")));
        assertThat(review.outcome(proposal.key(), visible)).isEqualTo("Saved: tickler #123");
        assertThat(review.outcome(proposal.key(), snapshot)).isEqualTo("Saved: tickler");
        assertThat(response.getHeader("Location"))
                .isEqualTo("/documentManager/AiChartUpdates?documentId=42#after-" + proposal.key());
        // One accept row for the one write, keyed by document and patient; the edited text stays out of it.
        logActionMock.verify(() -> LogAction.addLogSynchronous(user, "ChartUpdates.accept",
                LogConst.CON_AI_CHART_UPDATE, "42", 3001, "documentId=42,kind=tickler,targetId=123"), times(1));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), anyString(), contains("Clinician edit"),
                anyString(), nullable(Integer.class), anyString()), never());
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString(), anyString(), nullable(Integer.class),
                contains("Clinician edit")), never());
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), anyString(), anyString()), never());
    }

    @Test void shouldAvoidWrites_whenReadAccessRevoked() {
        when(context.load(user, 42, request)).thenThrow(new SecurityException());
        assertThatThrownBy(action::apply).isInstanceOf(SecurityException.class);
        verifyNoInteractions(writer, generator);
    }
}
