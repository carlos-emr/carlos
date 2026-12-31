/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService.FollowUp;
import io.github.carlos_emr.carlos.eform.service.EFormFollowUpTicklerService.Outcome;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.email.core.EmailAttachmentSettings;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * A form built in the visual editor with "Include Set Tickler" tells the clinician that a tickler
 * will be set for the patient's main provider. The save must keep that promise, or say so.
 */
@DisplayName("AddEFormController follow-up tickler")
@Tag("unit")
@Tag("eform")
@Tag("tickler")
class AddEFormControllerFollowUpTicklerUnitTest extends CarlosUnitTestBase {
    private static final String NO_PROVIDER = "no active most responsible provider";
    private static final String FAILED = "could not be created";
    /** What the visual editor stores for "Include Set Tickler"; the weeks box once had no name. */
    private static final String VISUAL_FORM = """
            <html><body><form id="inputForm"><div id="tickle_dialog">This form will set a tickler for the MRP in
            <input type='number' id='tickler_weeks' %s size='3' required='required' value='5' /> weeks </div>
            <input type="hidden" id="tickler_send_to" name="tickler_send_to" value="">
            <input type="hidden" id="tickler_patient_id" name="tickler_patient_id" value=""></form></body></html>
            """;

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/eform/addEForm");
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final EFormFollowUpTicklerService ticklers = mock(EFormFollowUpTicklerService.class);
    private final DocumentAttachmentManager documents = mock(DocumentAttachmentManager.class);
    private final EformDataManager forms = mock(EformDataManager.class);
    private final HashMap<String, Object> template = new HashMap<>();
    private MockedStatic<LoggedInInfo> login;
    private MockedStatic<EFormUtil> eFormUtil;
    private MockedStatic<EFormLoader> eFormLoader;
    private MockedStatic<WebApplicationContextUtils> webContext;

    @BeforeEach
    void setUpSubmission() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("123"))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(123))).thenReturn(true);
        Demographic patient = new Demographic();
        patient.setDemographicNo(123);
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(LoggedInInfo.class), anyString())).thenReturn(patient);
        when(forms.saveEformData(any(LoggedInInfo.class), any())).thenReturn(42);
        when(ticklers.ensureTickler(any(), any())).thenReturn(Outcome.CREATED);
        registerMock(SecurityInfoManager.class, security);
        registerMock(EformDataManager.class, forms);
        registerMock(PlatformTransactionManager.class, spy(new RecordingTransactionManager()));
        registerMock(DocumentAttachmentManager.class, documents);
        registerMock(EmailManager.class, mock(EmailManager.class));
        registerMock(DemographicManager.class, patients);
        registerMock(EFormRenderApprovalService.class, mock(EFormRenderApprovalService.class));
        registerMock(EFormFollowUpTicklerService.class, ticklers);

        LoggedInInfo signedIn = mock(LoggedInInfo.class);
        when(signedIn.getLoggedInProviderNo()).thenReturn("doc1");
        login = mockStatic(LoggedInInfo.class);
        login.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(signedIn);

        template.put("formName", "FAKE referral");
        template.put("formHtml", "<html><body></body></html>");
        template.put("formSubject", "");
        template.put("formDate", "");
        template.put("formFileName", "test.html");
        template.put("formCreator", "doc1");
        eFormUtil = mockStatic(EFormUtil.class);
        eFormUtil.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);
        eFormUtil.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt())).then(call -> null);
        eFormLoader = mockStatic(EFormLoader.class);
        eFormLoader.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
        eFormLoader.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");
        EctProgramManager programs = mock(EctProgramManager.class);
        when(programs.getProgramBeans(anyString(), isNull())).thenReturn(List.of());
        WebApplicationContext context = mock(WebApplicationContext.class);
        when(context.getBean("ectProgramManager")).thenReturn(programs);
        webContext = mockStatic(WebApplicationContextUtils.class);
        webContext.when(() -> WebApplicationContextUtils.getWebApplicationContext(any())).thenReturn(context);

        request.setContextPath("/carlos");
        request.setParameter("efmfid", "1");
        request.setParameter("efmdemographic_no", "123");
        request.setParameter("tickler_send_to", "900001");
        request.setParameter("tickler_patient_id", "123");
        request.setParameter("tickler_weeks", "3");
        openForm(null);
    }

    @AfterEach
    void closeStaticMocks() {
        for (MockedStatic<?> mocked : new MockedStatic<?>[] {webContext, eFormLoader, eFormUtil, login}) {
            if (mocked != null) mocked.close();
        }
    }

    /** Renders the form page: a saved form names the row it was opened from. */
    private void openForm(Integer savedForm) {
        request.setParameter(EFormSubmissionGuard.PARAMETER, EFormSubmissionGuard.issue(request.getSession(), "1", "123",
                savedForm == null ? null : new EFormSubmissionGuard.CopySource(savedForm, Set.of())));
    }

    private AddEFormController action() {
        AddEFormController action = newController(AddEFormController.class);
        return action;
    }

    private FollowUp requestedTickler() {
        ArgumentCaptor<FollowUp> followUp = ArgumentCaptor.forClass(FollowUp.class);
        verify(ticklers, times(1)).ensureTickler(any(LoggedInInfo.class), followUp.capture());
        return followUp.getValue();
    }

    /** The form as the save stored it, which is what the next page and the PDF are drawn from. */
    private Element storedWeeksBox() {
        ArgumentCaptor<EForm> stored = ArgumentCaptor.forClass(EForm.class);
        verify(forms).saveEformData(any(LoggedInInfo.class), stored.capture());
        return Jsoup.parse(stored.getValue().getFormHtml()).getElementById("tickler_weeks");
    }

    private String warning() {
        return (String) request.getAttribute("warningMessage");
    }

    @ParameterizedTest
    @DisplayName("should set the tickler once for every way of sending the form")
    @CsvSource({"none,none", "faxEForm,true", "saveAndDownloadEForm,true", "print,true", "saveAsEdoc,true", "emailEForm,true"})
    void shouldRequestTheTickler_forEveryCompletedSubmission(String flag, String value) {
        request.setParameter(flag, value);
        request.setParameter("subject", "FAKE cardiology");

        action().execute(request, response, PageRequests.messages());

        FollowUp followUp = requestedTickler();
        assertThat(followUp.demographicNo()).isEqualTo(123);
        assertThat(followUp.fdid()).isEqualTo(42);
        assertThat(followUp.sourceFdid()).isNull();
        assertThat(followUp.weeks()).isEqualTo(3);
        assertThat(followUp.message()).contains("FAKE cardiology", LocalDate.now().toString());
        assertThat(String.valueOf(warning())).doesNotContain(FAILED);
    }

    @Test
    @DisplayName("should set no tickler for the PDF preview")
    void shouldNotRequestTheTickler_forThePdfPreview() {
        request.setParameter("print", "true");
        request.setParameter("skipSave", "true");

        action().execute(request, response, PageRequests.messages());

        verifyNoInteractions(ticklers);
    }

    @Test
    @DisplayName("should keep the waiting tickler with the form when a saved form is previewed as a PDF")
    void shouldKeepTheWaitingTickler_whenASavedFormIsPreviewed() {
        openForm(41);
        request.setParameter("print", "true");
        request.setParameter("skipSave", "true");
        doThrow(new IllegalStateException("FAKE failure")).when(ticklers).keepPendingTickler(any(), any());

        action().execute(request, response, PageRequests.messages());

        ArgumentCaptor<FollowUp> preview = ArgumentCaptor.forClass(FollowUp.class);
        verify(ticklers).keepPendingTickler(any(LoggedInInfo.class), preview.capture());
        assertThat(preview.getValue().fdid()).isEqualTo(42);
        assertThat(preview.getValue().sourceFdid()).isEqualTo(41);
        assertThat(preview.getValue().weeks()).isEqualTo(3);
        verify(ticklers, never()).ensureTickler(any(), any());
        assertThat(String.valueOf(warning())).doesNotContain(FAILED);
    }

    @Test
    @DisplayName("should use the editor's five weeks for a form whose box was never sent")
    void shouldUseFiveWeeks_whenTheFormSendsNoWeeks() {
        request.removeParameter("tickler_weeks");

        action().execute(request, response, PageRequests.messages());

        assertThat(requestedTickler().weeks()).isEqualTo(5);
        assertThat(requestedTickler().message()).contains("FAKE referral");
    }

    @Test
    @DisplayName("should name the saved form a submission was opened from")
    void shouldPassTheSourceForm_whenASavedFormIsSubmittedAgain() {
        openForm(41);

        action().execute(request, response, PageRequests.messages());

        assertThat(requestedTickler().sourceFdid()).isEqualTo(41);
    }

    @ParameterizedTest
    @DisplayName("should ask for the same tickler when the saved form is sent again with the weeks it shows")
    @ValueSource(strings = {"name='tickler_weeks'", ""})
    void shouldAskForTheSameTickler_whenTheSavedFormIsSentWithTheWeeksItShows(String nameOfTheBox) {
        template.put("formHtml", VISUAL_FORM.formatted(nameOfTheBox));
        action().execute(request, response, PageRequests.messages());

        request.setParameter("tickler_weeks", storedWeeksBox().attr("value"));
        openForm(42);
        action().execute(request, response, PageRequests.messages());

        ArgumentCaptor<FollowUp> followUps = ArgumentCaptor.forClass(FollowUp.class);
        verify(ticklers, times(2)).ensureTickler(any(LoggedInInfo.class), followUps.capture());
        assertThat(followUps.getAllValues()).extracting(FollowUp::sourceFdid, FollowUp::weeks)
                .containsExactly(tuple(null, 3), tuple(42, 3));
    }

    @ParameterizedTest
    @DisplayName("should state the weeks that were sent in the stored form, and five for an empty box")
    @CsvSource({"3,3", "' 7 ',7", "'',5", "521,521"})
    void shouldStoreTheWeeksOfTheTickler_forEveryNumberSent(String sent, String shown) {
        template.put("formHtml", VISUAL_FORM.formatted("name='tickler_weeks'"));
        request.setParameter("tickler_weeks", sent);

        action().execute(request, response, PageRequests.messages());

        assertThat(storedWeeksBox().attr("value")).isEqualTo(shown);
    }

    @Test
    @DisplayName("should state the chosen weeks in the PDF preview too")
    void shouldStoreTheChosenWeeks_forThePdfPreview() {
        template.put("formHtml", VISUAL_FORM.formatted("name='tickler_weeks'"));
        request.setParameter("print", "true");
        request.setParameter("skipSave", "true");

        action().execute(request, response, PageRequests.messages());

        assertThat(storedWeeksBox().attr("value")).isEqualTo("3");
    }

    @Test
    @DisplayName("should leave a weeks field of another kind to the ordinary save")
    void shouldNotTouchAnotherWeeksField_whenItIsNoNumberBox() {
        template.put("formHtml", "<html><body><form><input type=\"radio\" id=\"tickler_weeks\" name=\"tickler_weeks\""
                + " value=\"6\"><input type=\"radio\" name=\"tickler_weeks\" value=\"3\"></form></body></html>");

        action().execute(request, response, PageRequests.messages());

        assertThat(storedWeeksBox().attr("value")).isEqualTo("6");
    }

    @Test
    @DisplayName("should not set a second tickler when the same submission arrives twice")
    void shouldRequestTheTicklerOnce_whenTheSubmissionIsReplayed() {
        AddEFormController action = action();

        action.execute(request, response, PageRequests.messages());
        assertThat(action.execute(request, response, PageRequests.messages())).isEqualTo("none");

        requestedTickler();
    }

    @Test
    @DisplayName("should leave forms alone that promise no tickler")
    void shouldNotRequestTheTickler_whenTheFormHasNoTicklerFields() {
        request.removeParameter("tickler_patient_id");

        action().execute(request, response, PageRequests.messages());

        verifyNoInteractions(ticklers);
    }

    @Test
    @DisplayName("should leave forms alone that create their tickler themselves")
    void shouldNotRequestTheTickler_whenTheFormSendsItsOwnRequest() {
        template.put("formHtml", "<html><script>$.ajax({url: '../ws/rs/tickler/add'})</script><body></body></html>");

        action().execute(request, response, PageRequests.messages());

        verifyNoInteractions(ticklers);
    }

    @Test
    @DisplayName("should warn on the form page and keep the PDF warning when nobody can be reminded")
    void shouldWarnOnTheFormPage_whenThePatientHasNoMainProvider() {
        when(ticklers.ensureTickler(any(), any())).thenReturn(Outcome.NO_PROVIDER);

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("close");

        assertThat(warning()).contains(NO_PROVIDER, "PDF preview could not be generated");
    }

    @Test
    @DisplayName("should hold the fax step so that the warning can be read")
    void shouldHoldTheFax_whenThereIsAWarning() {
        when(ticklers.ensureTickler(any(), any())).thenReturn(Outcome.NO_PROVIDER);
        request.setParameter("faxEForm", "true");

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("followUpNotice");

        assertThat(warning()).contains(NO_PROVIDER);
        assertThat((String) request.getAttribute("preparedFaxTarget")).contains("method=prepareFax", "transactionId=42");
    }

    @Test
    @DisplayName("should open the email window with the draft of the saved form")
    void shouldOpenTheEmailWindow_withTheDraftOfTheSavedForm() {
        request.setParameter("emailEForm", "true");

        action().execute(request, response, PageRequests.messages());

        String window = "/carlos/email/emailComposeAction?draft=";
        assertThat(response.getRedirectedUrl()).startsWith(window);
        EmailAttachmentSettings draft =
                EmailComposeStaging.take(request.getSession(), response.getRedirectedUrl().substring(window.length()));
        assertThat(draft.fdid()).isEqualTo("42");
        assertThat(draft.demographicNo()).isEqualTo("123");
    }

    @Test
    @DisplayName("should hold the email step so that the warning can be read")
    void shouldHoldTheEmail_whenThereIsAWarning() {
        when(ticklers.ensureTickler(any(), any())).thenReturn(Outcome.NO_PROVIDER);
        request.setParameter("emailEForm", "true");

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("followUpNotice");

        assertThat(warning()).contains(NO_PROVIDER);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat((String) request.getAttribute("preparedEmailTarget"))
                .startsWith("/carlos/email/emailComposeAction?draft=");
    }

    @Test
    @DisplayName("should go on with the fax and warn when the tickler cannot be created")
    void shouldWarnAndGoOn_whenTheTicklerFails() {
        when(ticklers.ensureTickler(any(), any())).thenThrow(new SecurityException("missing required sec object (_tickler)"));
        request.setParameter("faxEForm", "true");

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("followUpNotice");

        assertThat(warning()).contains(FAILED).doesNotContain("_tickler");
        verify(forms, times(1)).saveEformData(any(), any());
    }

    @ParameterizedTest
    @DisplayName("should warn instead of guessing when the weeks are not a usable number")
    @ValueSource(strings = {"abc", "-1", "1.5", "521", "99999999999"})
    void shouldWarn_whenTheWeeksAreUnusable(String weeks) {
        request.setParameter("tickler_weeks", weeks);

        action().execute(request, response, PageRequests.messages());

        assertThat(warning()).contains(FAILED);
        verify(ticklers, never()).ensureTickler(any(), any());
    }

    @Test
    @DisplayName("should still set the tickler and pass on its warning when a later step fails")
    void shouldKeepTheWarning_whenALaterStepFails() throws Exception {
        when(ticklers.ensureTickler(any(), any())).thenReturn(Outcome.NO_PROVIDER);
        eFormUtil.when(() -> EFormUtil.writeEformTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .thenThrow(new IllegalStateException("FAKE chart failure"));

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("none");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("did not complete", NO_PROVIDER);
    }

    @Test
    @DisplayName("should set the tickler before the PDF is offered for approval")
    void shouldRequestTheTickler_whenThePdfNeedsApproval() throws Exception {
        request.setParameter("saveAndDownloadEForm", "true");
        when(documents.renderEFormPacketWithCompleteness(any(), any(), isNull())).thenThrow(
                new EformContentUnavailableException("incomplete", 42,
                        new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false)));

        assertThat(action().execute(request, response, PageRequests.messages())).isEqualTo("missingContent");

        requestedTickler();
    }
}
