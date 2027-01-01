/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.eform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.model.ConsultResponseDoc;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.ConsultationServices;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException.Reason;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.EFormInstanceException;
import io.github.carlos_emr.carlos.eform.EFormInstanceService.InstanceAccessDeniedException;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MessengerSystemMessage;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link EFormInstanceService}: template filling, the new-revision-and-retire edit
 * model, the soft delete, and the global, patient-scoped and role-type privilege checks. The
 * template is filled by the real {@link io.github.carlos_emr.carlos.eform.data.EForm}; persistence
 * and security are mocked.
 *
 * @since 2026-11-17
 */
@Tag("unit")
@Tag("fast")
@Tag("eform")
@DisplayName("EFormInstanceService")
class EFormInstanceServiceUnitTest extends CarlosUnitTestBase {

    private static final int FID = 3;
    private static final int DEMOGRAPHIC_NO = 42;
    private static final int SAVED_FDID = 77;
    /** The context path the REST layer passes, for the links chart writes put in notes. */
    private static final String CONTEXT = "/carlos";
    private static final Map<String, String> NO_VALUES = Map.of();
    private static final String TEMPLATE_HTML = "<html><body><form>"
            + "<input type=\"text\" name=\"bp\" value=\"\">"
            + "<textarea name=\"note\">template default</textarea>"
            + "<input type=\"text\" name=\"untouched\" value=\"kept\">"
            + "<input type=\"checkbox\" name=\"smoker\" value=\"yes\" checked>"
            + "<input type=\"checkbox\" name=\"flag\">"
            + "<input type=\"checkbox\" name=\"pair\" value=\"a\"><input type=\"checkbox\" name=\"pair\" value=\"b\">"
            + "<input type=\"radio\" name=\"side\" value=\"L\"><input type=\"radio\" name=\"side\" value=\"R\">"
            + "<select name=\"route\"><option value=\"po\">PO</option><option value=\"iv\">IV</option></select>"
            + "<input type=\"number\" name=\"count\" value=\"\">"
            + "<input type=\"onclick\" name=\"script\">"
            + "</form></body></html>";

    private SecurityInfoManager securityInfoManager;
    private EformDataManager eformDataManager;
    private EFormDao eFormDao;
    private EFormDataDao eFormDataDao;
    private EFormValueDao eFormValueDao;
    private DemographicDao demographicDao;
    private EFormDocsDao eFormDocsDao;
    private ConsultDocsDao consultDocsDao;
    private ConsultResponseDocDao consultResponseDocDao;
    private EctProgramManager ectProgramManager;
    private LoggedInInfo loggedInInfo;
    private EFormInstanceService service;

    @Test
    void shouldRequirePatientScopedLookups_whenAttachmentDaosAreExtended() {
        var requests = mock(ConsultDocsDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        var responses = mock(ConsultResponseDocDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        var forms = mock(EFormDocsDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        assertThatThrownBy(() -> requests.findActiveEFormLinksForUpdate(5, 42))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> responses.findActiveEFormLinksForUpdate(5, 42))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> forms.findActiveEFormLinksForUpdate(5, 42))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void shouldUseSuccessfulControls_whenFilingChartEntries() {
        EForm template = template(true, null);
        template.setFormHtml("<form><fieldset disabled><legend><input name='legend' value='shown'></legend>"
                + "<input name='disabled'><input name='text' value='stale'></fieldset><select size=4 name='unselected'><option>X</option></select>"
                + "<select name='dropdown'><option>A</option></select><input type=' TEXT ' name='text'>"
                + "<input type='' name='emptyType'><input type='Checkbox' name='flag'><input type='radio' name='choice' checked></form>");
        when(eFormDao.findById(FID)).thenReturn(template);
        try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                    Map.of("text", "filled", "emptyType", "blank type", "flag", "on"), CONTEXT);
            ArgumentCaptor<List<String>> names = ArgumentCaptor.captor();
            ArgumentCaptor<List<String>> values = ArgumentCaptor.captor();
            writer.verify(() -> EFormUtil.writeInstanceTemplate(eq(loggedInInfo), names.capture(), values.capture(),
                    any(), anyString(), nullable(String.class), eq(CONTEXT)));
            assertThat(names.getValue()).containsExactly("legend", "dropdown", "text", "emptyType", "flag", "choice");
            assertThat(values.getValue()).containsExactly("shown", "A", "filled", "blank type", "on", "on");
        }
    }

    @Test
    void shouldKeepSignedInstanceCurrent_whenItsSignatureIsOmitted() {
        EFormData signed = instance(5, true);
        when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(signed);
        EFormValue signature = new EFormValue();
        signature.setVarName("attestation");
        signature.setVarValue("data:image/jsignature;base30,123");
        when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(signature));
        assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT))
                .isInstanceOf(EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.CHART_REVISION_REQUIRED);
        assertThat(signed.isCurrent()).isTrue();
        verifyNoInteractions(eformDataManager);
    }

    @Test
    void shouldPropagateFailure_whenTheReadAuditCannotCommit() {
        when(eFormDataDao.find(5)).thenReturn(instance(5, true));
        logActionMock.when(() -> LogAction.addLogStrict(loggedInInfo, LogConst.READ,
                EFormInstanceService.AUDIT_CONTENT, "5", String.valueOf(DEMOGRAPHIC_NO), null))
                .thenThrow(new IllegalStateException("audit unavailable"));
        assertThatThrownBy(() -> service.get(loggedInInfo, 5)).hasMessage("audit unavailable");
    }

    @Test
    void shouldOmitUnwritableClear_whenFieldNameExceedsTheStorageLimit() {
        String longName = "f".repeat(EFormInstanceService.FIELD_NAME_MAX_LENGTH + 1);
        EForm template = template(true, null);
        template.setFormHtml("<input name='" + longName + "' value='default'>");
        when(eFormDao.findById(FID)).thenReturn(template);
        EFormData data = instance(5, true);
        data.setFormData("<input name='" + longName + "' value=''>");
        when(eFormDataDao.find(5)).thenReturn(data);
        assertThat(service.get(loggedInInfo, 5).values()).isEmpty();
    }

    /** Rows "persisted" by the mocked manager, readable back through the mocked DAO. */
    private final Map<Integer, EFormData> savedRows = new HashMap<>();
    private final List<io.github.carlos_emr.carlos.eform.data.EForm> savedForms = new ArrayList<>();

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        eformDataManager = mock(EformDataManager.class);
        eFormDao = mock(EFormDao.class);
        eFormDataDao = mock(EFormDataDao.class);
        eFormValueDao = mock(EFormValueDao.class);
        demographicDao = mock(DemographicDao.class);
        eFormDocsDao = mock(EFormDocsDao.class);
        consultDocsDao = mock(ConsultDocsDao.class);
        consultResponseDocDao = mock(ConsultResponseDocDao.class);
        when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID)).thenReturn(5);
        ectProgramManager = mock(EctProgramManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");

        when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class)))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(eFormDao.findById(FID)).thenReturn(template(true, null));
        when(demographicDao.getDemographicById(DEMOGRAPHIC_NO)).thenReturn(new Demographic());

        when(eformDataManager.saveEformData(eq(loggedInInfo), any())).thenAnswer(invocation -> {
            io.github.carlos_emr.carlos.eform.data.EForm form = invocation.getArgument(1);
            savedForms.add(form);
            EFormData row = EFormUtil.toEFormData(form);
            row.setId(SAVED_FDID);
            savedRows.put(SAVED_FDID, row);
            return SAVED_FDID;
        });
        when(eFormDataDao.find(SAVED_FDID)).thenAnswer(invocation -> savedRows.get(SAVED_FDID));

        service = new EFormInstanceService(securityInfoManager, eformDataManager, eFormDao, eFormDataDao,
                eFormValueDao, demographicDao, eFormDocsDao, consultDocsDao, consultResponseDocDao, ectProgramManager);
    }

    @ParameterizedTest
    @CsvSource({
            "document,_edoc,", "document,_edoc,42",
            "consultRequest,_con,42", "tickler,_tickler,", "tickler,_tickler,42",
            "prevention,_prevention,", "prevention,_prevention,42", "message,_msg,", "EncounterNote,_eChart,42",
            "EncounterNote,_casemgmt.notes,42", "SocialHistory,_casemgmt.issues,42"
    })
    void shouldRejectCreateAndRevision_beforeFilingAnUnauthorizedChartAction(String tag, String object, String scope) {
        EForm form = template(true, null);
        form.setFormHtml("<input name=bp><!-- <template><" + tag + ">chart entry</" + tag + "></template> -->");
        when(eFormDao.findById(FID)).thenReturn(form);
        EFormData source = instance(5, true);
        when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(source);
        when(securityInfoManager.hasPrivilege(loggedInInfo, object, SecurityInfoManager.WRITE, scope)).thenReturn(false);
        Map<String, String> values = Map.of("bp", "123/80");

        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                .isInstanceOf(SecurityException.class).hasMessage("Chart write access denied");
        assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                .isInstanceOf(SecurityException.class).hasMessage("Chart write access denied");
        verify(securityInfoManager, org.mockito.Mockito.times(2)).hasPrivilege(
                loggedInInfo, object, SecurityInfoManager.WRITE, scope);
        verifyNoInteractions(eformDataManager);
        assertThat(source.isCurrent()).isTrue();
        assertThat(persistedValues()).isEmpty();
    }

    @Test
    void shouldRefuseReferralDirectives_whenTheClientOnlyHasEformWrite() {
        useChartTemplate("<consultRequest><reason>$t{answer}</reason></consultRequest>");
        EFormData source = instance(5, true);
        when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(source);
        Map<String, String> values = Map.of("answer", "FAKE referral");
        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT, false))
                .isInstanceOf(EFormInstanceService.ConsultationScopeRequiredException.class);
        assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT, false))
                .isInstanceOf(EFormInstanceService.ConsultationScopeRequiredException.class);
        verifyNoInteractions(eformDataManager);
        assertThat(source.isCurrent()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "document,document.write",
            "consultRequest,consultation.write",
            "tickler,tickler.write",
            "prevention,prevention.write",
            "message,messaging.write",
            "EncounterNote,note.write",
            "SocialHistory,note.write"
    })
    void shouldRefuseChartWriteDirectives_whenRequiredOAuthScopeMissing(String tag, String requiredScope) {
        useChartTemplate("<" + tag + ">chart entry</" + tag + ">");
        EFormData source = instance(5, true);
        when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(source);
        Set<String> allOtherScopes = new java.util.HashSet<>(
                io.github.carlos_emr.carlos.webserv.oauth.OAuthScopes.EFORM_CHART_WRITE_SCOPES);
        allOtherScopes.remove(requiredScope);
        Map<String, String> values = Map.of("answer", "FAKE value");

        Class<? extends Throwable> expectedType = "consultation.write".equals(requiredScope)
                ? EFormInstanceService.ConsultationScopeRequiredException.class
                : EFormInstanceService.ChartWriteScopeRequiredException.class;

        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT, allOtherScopes))
                .isInstanceOf(expectedType);
        assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT, allOtherScopes))
                .isInstanceOf(expectedType);
        verifyNoInteractions(eformDataManager);
        assertThat(source.isCurrent()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "document,document.write",
            "consultRequest,consultation.write",
            "tickler,tickler.write",
            "prevention,prevention.write",
            "message,messaging.write",
            "EncounterNote,note.write",
            "SocialHistory,note.write"
    })
    void shouldAllowChartWriteDirectives_whenMatchingOAuthScopeGranted(String tag, String requiredScope) {
        useChartTemplate("<" + tag + ">chart entry</" + tag + ">");
        try (var writer = mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            writer.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(), any(), any()))
                    .thenAnswer(invocation -> null);

            EFormData created = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                    Map.of("answer", "FAKE value"), CONTEXT, Set.of(requiredScope));

            assertThat(created.getId()).isEqualTo(SAVED_FDID);
        }
    }

    private void useChartTemplate(String actions) {
        EForm form = template(true, null);
        form.setFormHtml("<form action='/original'><input name=answer></form><!-- <template>"
                + actions + "</template> -->");
        when(eFormDao.findById(FID)).thenReturn(form);
    }

    @Test
    void shouldFileTheReferralForTheNewInstance_whenTheConsultationIsAuthorized() {
        var requests = createAndRegisterMock(ConsultationRequestDao.class);
        var services = createAndRegisterMock(ConsultationServiceDao.class);
        var active = new ConsultationServices();
        active.setActive("1");
        when(services.find(12)).thenReturn(active);
        var specialist = new ProfessionalSpecialist();
        when(createAndRegisterMock(ProfessionalSpecialistDao.class).find(7)).thenReturn(specialist);
        createAndRegisterMock(ClinicDAO.class);
        useChartTemplate("<consultRequest><referredToService>12</referredToService>"
                + "<referredToSpecialist>7</referredToSpecialist><referredBy>$te{eform.provider}</referredBy>"
                + "<referralDate>2026-08-04</referralDate><reason>$t{answer}</reason></consultRequest>");

        EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                Map.of("answer", "Follow up"), CONTEXT);

        ArgumentCaptor<ConsultationRequest> request = ArgumentCaptor.captor();
        verify(requests).persist(request.capture());
        ConsultationRequest referral = request.getValue();
        verify(requests).merge(referral);
        assertThat(referral.getFdid()).isEqualTo(saved.getId());
        assertThat(referral.getServiceId()).isEqualTo(12);
        assertThat(referral.getProfessionalSpecialist()).isSameAs(specialist);
        assertThat(referral.getProviderNo()).isEqualTo("999998");
        assertThat(referral.getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(referral.getReasonForReferral()).isEqualTo("Follow up");
        assertThat(referral.getReferralDate()).isEqualTo("2026-08-04");
    }

    @Test
    void shouldKeepThePatientAndAssignee_whenTheTicklerIsAuthorized() {
        var ticklers = createAndRegisterMock(TicklerDao.class);
        createAndRegisterMock(ProgramManager2.class);
        when(createAndRegisterMock(ProviderDao.class).getProvider("222")).thenReturn(new Provider());
        useChartTemplate("<tickler><taskAssignedTo> 222 </taskAssignedTo><tickMsg>$t{answer}</tickMsg></tickler>");

        service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("answer", "Review results"), CONTEXT);

        ArgumentCaptor<Tickler> tickler = ArgumentCaptor.captor();
        verify(ticklers).persist(tickler.capture());
        assertThat(tickler.getValue().getDemographicNo()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(tickler.getValue().getTaskAssignedTo()).isEqualTo("222");
        assertThat(tickler.getValue().getCreator()).isEqualTo("999998");
        assertThat(tickler.getValue().getMessage()).isEqualTo("Review results");
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider", "providers"})
    void shouldRefuseCreditingAnotherProvider_whenSubmittedThroughAFormField(String tag) {
        var manager = createAndRegisterMock(PreventionManager.class);
        when(manager.getPreventionTypeList()).thenReturn(new ArrayList<>(List.of("MMR")));
        when(createAndRegisterMock(ProviderDao.class).getProvider("222")).thenReturn(new Provider());
        useChartTemplate("<prevention><type>MMR</type><" + tag + ">$t{answer}</" + tag
                + "><date>2026-08-04</date></prevention>");

        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                Map.of("answer", "222"), CONTEXT)).isInstanceOf(EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.CHART_WRITE_FAILED);
        verify(manager, never()).addPreventionWithExts(any(), any());
    }

    @Test
    void shouldFileTheCompletePrevention_whenTheNamedProviderIsAvailable() {
        var manager = createAndRegisterMock(PreventionManager.class);
        when(manager.getPreventionTypeList()).thenReturn(new ArrayList<>(List.of("MMR")));
        when(createAndRegisterMock(ProviderDao.class).getProvider("222")).thenReturn(new Provider());
        useChartTemplate("<prevention><type>MMR</type><provider>222</provider><date>2026-08-04</date>"
                + "<name>MMR</name><dose>1</dose><manufacture>Example</manufacture><route>SC</route>"
                + "<lot>$t{answer}</lot><location>Arm</location><reason>Routine</reason><result>NORMAL</result>"
                + "</prevention>");

        service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("answer", "LOT-5"), CONTEXT);

        ArgumentCaptor<Prevention> shot = ArgumentCaptor.captor();
        ArgumentCaptor<HashMap<String, String>> details = ArgumentCaptor.captor();
        verify(manager).addPreventionWithExts(shot.capture(), details.capture());
        assertThat(shot.getValue().getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
        assertThat(shot.getValue().getProviderNo()).isEqualTo("222");
        assertThat(shot.getValue().getCreatorProviderNo()).isEqualTo("999998");
        assertThat(details.getValue()).containsExactlyInAnyOrderEntriesOf(Map.of(
                "name", "MMR", "dose", "1", "manufacture", "Example", "route", "SC",
                "lot", "LOT-5", "location", "Arm", "reason", "Routine", "result", "normal"));
    }

    @Test
    void shouldSendAnEncodedAnswerWithTheSavedLink_whenTheMessageIsAuthorized() {
        var messages = createAndRegisterMock(MessagingManager.class);
        var contacts = createAndRegisterMock(MessengerGroupManager.class);
        when(contacts.getMemberData(eq(loggedInInfo), any(ContactIdentifier.class))).thenReturn(new MsgProviderData());
        when(messages.sendSystemMessageToEveryRecipient(eq(loggedInInfo), any(MessengerSystemMessage.class))).thenReturn(7);
        createAndRegisterMock(ProviderDao.class);
        useChartTemplate("<message><sendto>222, 333</sendto><subject>$te{eform.name} $te{eform.patient}</subject>"
                + "<content>$te{eform.subject} $t{answer} $te{eform.link}</content></message>");

        service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, "Review <today>", Map.of("answer", "<b>result</b>"), CONTEXT);

        // A form filed through this service needs every recipient: the send that may leave one out is never used.
        ArgumentCaptor<MessengerSystemMessage> message = ArgumentCaptor.captor();
        verify(messages).sendSystemMessageToEveryRecipient(eq(loggedInInfo), message.capture());
        verify(messages, never()).sendSystemMessage(any(), any());
        assertThat(message.getValue().getRecipients()).containsExactly("222", "333");
        assertThat(message.getValue().getSubject()).isEqualTo("Vitals 42");
        assertThat(message.getValue().getSentByNo()).isEqualTo("999998");
        String body = message.getValue().getMessage();
        assertThat(Jsoup.parse(body).select("b")).isEmpty();
        assertThat(Jsoup.parse(body).text()).contains("Review <today> <b>result</b>");
        assertThat(Jsoup.parse(body).select("a").attr("href"))
                .isEqualTo(CONTEXT + "/eform/efmshowform_data?fdid=" + SAVED_FDID);
    }

    /**
     * The recipient check and the send read the providers separately, and a revision reads committed
     * rows: a provider deactivated between them made the send leave that provider out while the form
     * was filed. The send now writes nothing then, and the form is refused as the check refuses it.
     */
    @Test
    void shouldRefuseTheForm_whenAMessageRecipientIsDeactivatedBeforeTheSend() {
        var messages = createAndRegisterMock(MessagingManager.class);
        var contacts = createAndRegisterMock(MessengerGroupManager.class);
        when(contacts.getMemberData(eq(loggedInInfo), any(ContactIdentifier.class))).thenReturn(new MsgProviderData());
        when(messages.sendSystemMessageToEveryRecipient(eq(loggedInInfo), any(MessengerSystemMessage.class)))
                .thenReturn(null);
        createAndRegisterMock(ProviderDao.class);
        useChartTemplate("<message><sendto>222, 333</sendto><subject>Results</subject>"
                + "<content>$t{answer}</content></message>");

        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                Map.of("answer", "Review"), CONTEXT)).isInstanceOf(EFormInstanceException.class)
                .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.CHART_WRITE_FAILED);
        verify(messages).sendSystemMessageToEveryRecipient(eq(loggedInInfo), any(MessengerSystemMessage.class));
        verify(messages, never()).sendSystemMessage(any(), any());
    }

    private void useDocumentTemplate() {
        EForm form = template(true, null);
        form.setFormHtml("<form></form><!-- <template><document belong='patient'>"
                + "<content>Summary</content></document></template> -->");
        when(eFormDao.findById(FID)).thenReturn(form);
    }

    @Test
    void shouldFileOneDocument_whenTheInstanceWriterHasDocumentAccess() {
        useDocumentTemplate();
        try (var documents = org.mockito.Mockito.mockStatic(EDocUtil.class)) {
            documents.when(() -> EDocUtil.addDocumentSQL(any(EDoc.class))).thenReturn("42");
            EFormData created = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, null, CONTEXT);
            assertThat(created.getId()).isEqualTo(SAVED_FDID);
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null);
            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE,
                    String.valueOf(DEMOGRAPHIC_NO));
            documents.verify(() -> EDocUtil.addDocumentSQL(any(EDoc.class)));
        }
    }

    @Test
    void shouldRefuseDocumentTemplateBeforeSaving_whenTheWriterLacksDocumentAccess() {
        useDocumentTemplate();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(false);
        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, null, CONTEXT))
                .isInstanceOf(SecurityException.class);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null);
        verifyNoInteractions(eformDataManager, eFormValueDao);
    }

    @Test
    void shouldRefuseDocumentTemplateBeforeSaving_whenPatientScopedEdocAccessDenied() {
        useDocumentTemplate();
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE,
                String.valueOf(DEMOGRAPHIC_NO))).thenReturn(false);

        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, null, CONTEXT))
                .isInstanceOf(SecurityException.class)
                .hasMessage("Chart write access denied");
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE, null);
        verify(securityInfoManager).hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.WRITE,
                String.valueOf(DEMOGRAPHIC_NO));
        verifyNoInteractions(eformDataManager, eFormValueDao);
    }

    private static EForm template(boolean current, String roleType) {
        EForm template = new EForm();
        ReflectionTestUtils.setField(template, "id", FID); // the entity has no id setter
        template.setFormName("Vitals");
        template.setSubject("Template subject");
        template.setFormHtml(TEMPLATE_HTML);
        template.setCurrent(current);
        template.setRoleType(roleType);
        return template;
    }

    private static EFormData instance(int fdid, boolean current) {
        EFormData data = new EFormData();
        data.setId(fdid);
        data.setFormId(FID);
        data.setFormName("Vitals");
        data.setSubject("Earlier subject");
        data.setDemographicId(DEMOGRAPHIC_NO);
        data.setCurrent(current);
        data.setFormData("<html>earlier</html>");
        return data;
    }

    private void denyPatientScoped(String privilege) {
        when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(privilege), eq(String.valueOf(DEMOGRAPHIC_NO))))
                .thenReturn(false);
    }

    private List<EFormValue> persistedValues() {
        ArgumentCaptor<EFormValue> captor = ArgumentCaptor.forClass(EFormValue.class);
        verify(eFormValueDao, org.mockito.Mockito.atLeast(0)).persist(captor.capture());
        return captor.getAllValues();
    }

    @Nested
    @DisplayName("create")
    class Create {

        @ParameterizedTest
        @ValueSource(strings = {"1\n2", "1\r2", "1\r\n2", "\n"})
        void shouldRejectLineBreaksInSingleLineInputs_beforeSaving(String value) {
            EForm form = template(true, null);
            form.setFormHtml("<input name=reading>");
            when(eFormDao.findById(FID)).thenReturn(form);
            Map<String, String> values = Map.of("reading", value);
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            verifyNoInteractions(eformDataManager, eFormValueDao);
        }

        @Test
        void shouldPreserveLineBreaks_whenSavingMultilineNotes() {
            String value = "first line\nsecond line";
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("note", value), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).selectFirst("textarea[name=note]").wholeText()).isEqualTo(value);
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly(value);
        }

        @Test
        void shouldClearDisabledRadioCompetitors_onlyInTheSavedForm() {
            EForm form = template(true, null);
            form.setFormHtml("<form id=save><input type=radio name=route value=IV>"
                    + "<input type=radio disabled name=route value=PO checked>"
                    + "<fieldset disabled><input type=radio name=route checked></fieldset></form>"
                    + "<input form=save type=radio name=route checked disabled>"
                    + "<form><input id=elsewhere type=radio name=route checked disabled></form>");
            when(eFormDao.findById(FID)).thenReturn(form);
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("route", "IV"), CONTEXT);
            var document = Jsoup.parse(saved.getFormData());
            assertThat(document.select("input[checked]")).extracting(box -> box.attr("value")).containsExactly("IV", "");
            assertThat(document.select("#elsewhere[checked]")).hasSize(1);
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("IV");
        }

        @ParameterizedTest
        @ValueSource(strings = {"2026-02-30", "2026-02-29", "2026-2-03", "0000-01-01", "  "})
        void shouldRefuseUndisplayableDates_beforeWritingAnything(String date) {
            EForm form = template(true, null);
            form.setFormHtml("<input type=date name=visit>");
            when(eFormDao.findById(FID)).thenReturn(form);
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("visit", date), CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            verifyNoInteractions(eformDataManager, eFormValueDao);
        }

        @ParameterizedTest
        @ValueSource(strings = {"2024-02-29", ""})
        void shouldRenderTheDate_whenItIsValidOrExplicitlyCleared(String date) {
            EForm form = template(true, null);
            form.setFormHtml("<input type=date name=visit value=2026-01-01>");
            when(eFormDao.findById(FID)).thenReturn(form);
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("visit", date), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("input[name=visit]").val()).isEqualTo(date);
            assertThat(persistedValues()).hasSize(date.isEmpty() ? 0 : 1);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"number,120.5", "range,70", "time,14:30", "datetime-local,2026-12-07T14:30", "week,2026-W50",
                "month,2026-12", "email,fake@example.org", "tel,416-555-0100", "url,https://example.org/a?b=c",
                "search,FAKE term"})
        void shouldShowAndStoreTheValue_forEveryKindOfTextBox(String type, String value) {
            EForm form = template(true, null);
            form.setFormHtml("<input type=" + type + " name=answer value=1>");
            when(eFormDao.findById(FID)).thenReturn(form);
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("answer", value), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("input[name=answer]").val()).isEqualTo(value);
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly(value);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"number", "time", "datetime-local", "week", "month", "email", "tel", "url", "search"})
        void shouldClearTheDefault_whenAnyKindOfTextBoxIsSentBlank(String type) {
            EForm form = template(true, null);
            form.setFormHtml("<input type=" + type + " name=answer value=1>");
            when(eFormDao.findById(FID)).thenReturn(form);
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("answer", ""), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("input[name=answer]").val()).isEmpty();
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest(name = "{0} {1}")
        @CsvSource({"number,'1,5'", "number,5 mg", "time,9:30", "datetime-local,2026-12-07 14:30", "week,2025-W53",
                "month,2026-13", "range,101", "range,''", "email,' fake@example.org'", "tel,'1\n2'", "search,'1\n2'"})
        void shouldRefuseValuesTheBoxWouldNotShow_beforeWritingAnything(String type, String value) {
            EForm form = template(true, null);
            form.setFormHtml("<input type=" + type + " name=answer>");
            when(eFormDao.findById(FID)).thenReturn(form);
            Map<String, String> values = Map.of("answer", value);
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            verifyNoInteractions(eformDataManager, eFormValueDao);
        }

        @Test
        void shouldNotFileATemplateDefault_whenItsBoxCannotShowIt() {
            // A browser shows and submits nothing for these defaults.
            EForm form = template(true, null);
            form.setFormHtml("<input type=number name=dose value='5 mg'><input type=time name=at value=9>"
                    + "<input type=number name=count value=3>");
            when(eFormDao.findById(FID)).thenReturn(form);
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT);
                ArgumentCaptor<List<String>> names = ArgumentCaptor.captor();
                writer.verify(() -> EFormUtil.writeInstanceTemplate(eq(loggedInInfo), names.capture(), any(),
                        any(), anyString(), nullable(String.class), eq(CONTEXT)));
                assertThat(names.getValue()).containsExactly("count");
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"<option disabled>IV</option>",
                "<optgroup disabled><option>IV</option></optgroup>"})
        void shouldRejectNewSelection_whenOnlyDisabledOptionsMatch(String option) {
            EForm template = template(true, null);
            template.setFormHtml("<select name=route>" + option + "<option>PO</option></select>");
            when(eFormDao.findById(FID)).thenReturn(template);
            Map<String, String> values = Map.of("route", "IV");
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldUseEnabledMatch_whenDuplicateIsDisabled() {
            EForm template = template(true, null);
            template.setFormHtml("<select name=route><option disabled>IV</option><option>IV</option></select>");
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("route", "IV"), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("option[selected]:not([disabled])").eachText()).containsExactly("IV");
        }


        @Test
        @DisplayName("should fill the template and store nonblank values when the template is active")
        void shouldFillTemplateAndStoreNonblankValues_whenTemplateActive() {
            Map<String, String> values = new LinkedHashMap<>();
            values.put("bp", "120/80");
            values.put("note", "");          // explicit clear
            values.put("untouched", null);   // not submitted: template default stays

            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT);

            assertThat(saved.getId()).isEqualTo(SAVED_FDID);
            assertThat(saved.isCurrent()).isTrue();
            assertThat(saved.getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(saved.getProviderNo()).isEqualTo("999998");
            assertThat(saved.getSubject()).isEqualTo("Template subject");
            assertThat(saved.getFormData())
                    .contains("value=\"120/80\"")
                    .doesNotContain("template default")
                    .contains("value=\"kept\"")
                    .contains("addEForm?efmfid=3");

            List<EFormValue> rows = persistedValues();
            assertThat(rows).hasSize(1);
            assertThat(rows.get(0).getVarName()).isEqualTo("bp");
            assertThat(rows.get(0).getVarValue()).isEqualTo("120/80");
            assertThat(rows.get(0).getFormDataId()).isEqualTo(SAVED_FDID);
            assertThat(rows.get(0).getFormId()).isEqualTo(FID);
            assertThat(rows.get(0).getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
        }

        @Test
        @DisplayName("should escape markup when a value contains HTML")
        void shouldEscapeMarkup_whenValueContainsHtml() {
            Map<String, String> values = Map.of("note", "</textarea><script>alert(1)</script>");

            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, "s", values, CONTEXT);

            assertThat(saved.getFormData()).doesNotContain("<script>alert(1)</script>");
            assertThat(saved.getFormData()).contains("&lt;script&gt;");
        }

        @Test
        @DisplayName("should refuse when the template is retired")
        void shouldRefuse_whenTemplateRetired() {
            when(eFormDao.findById(FID)).thenReturn(template(false, null));

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.TEMPLATE_UNAVAILABLE);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse when the patient does not exist")
        void shouldRefuse_whenPatientMissing() {
            when(demographicDao.getDemographicById(DEMOGRAPHIC_NO)).thenReturn(null);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.PATIENT_NOT_FOUND);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should answer as for a missing patient, before looking the patient up, when the caller may not write their eForms")
        void shouldReportPatientNotFound_whenPatientScopedWriteDenied() {
            denyPatientScoped(SecurityInfoManager.WRITE);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.PATIENT_NOT_FOUND);
            verifyNoInteractions(demographicDao);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse when the template is role restricted and the caller lacks the role object")
        void shouldRefuse_whenRoleTypeDenied() {
            when(eFormDao.findById(FID)).thenReturn(template(true, "doctor"));
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_eform.doctor)");
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse when a field name is blank")
        void shouldRefuse_whenFieldNameBlank() {
            Map<String, String> values = Map.of(" ", "x");
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.INVALID_FIELD_NAME);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse without saving when a value names a field the renderer cannot fill")
        void shouldRefuseWithoutSaving_whenFieldUnsupported() {
            for (String name : List.of("absent", "script")) {
                Map<String, String> values = Map.of(name, "7");
                assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                        .as(name)
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason())
                        .isEqualTo(Reason.UNSUPPORTED_FIELD);
            }
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse without saving when a radio or select value matches no choice")
        void shouldRefuseWithoutSaving_whenChoiceUnknown() {
            Map<String, String> badRadio = Map.of("side", "X");
            Map<String, String> badSelect = Map.of("route", "im");
            Map<String, String> blankSingleSelectWithoutEmptyOption = Map.of("route", "");
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, badRadio, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class);
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, badSelect, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class);
            // route has only PO and IV; clearing a single select with no empty option would silently show PO.
            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                    blankSingleSelectWithoutEmptyOption, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.UNSUPPORTED_FIELD);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse whitespace on a single select even when it has an empty option")
        void shouldRefuseWhitespace_whenSingleSelectHasEmptyOption() {
            String templateHtml = "<html><body><form><select name=\"dose\">"
                    + "<option value=\"\">Choose</option><option value=\"5\" selected>5 mg</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            Map<String, String> whitespace = Map.of("dose", "   ");

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, whitespace, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.UNSUPPORTED_FIELD);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should accept an empty string to clear every selection of a multiple select")
        void shouldClearSelections_whenMultipleSelectClearedWithEmptyString() {
            String templateHtml = "<html><body><form><select name=\"tags\" multiple>"
                    + "<option value=\"a\" selected>A</option><option value=\"b\" selected>B</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);

            EFormData cleared = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("tags", ""), CONTEXT);

            assertThat(Jsoup.parse(cleared.getFormData()).select("select[name=tags] option[selected]")).isEmpty();
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        @DisplayName("should uncheck a checked-by-default checkbox when its value is explicitly cleared")
        void shouldUncheckCheckbox_whenValueExplicitlyCleared() {
            EFormData cleared = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("smoker", ""), CONTEXT);
            assertThat(org.jsoup.Jsoup.parse(cleared.getFormData()).selectFirst("input[name=smoker]").hasAttr("checked"))
                    .isFalse();

            EFormData kept = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, new HashMap<>(Map.of("bp", "1")), CONTEXT);
            assertThat(org.jsoup.Jsoup.parse(kept.getFormData()).selectFirst("input[name=smoker]").hasAttr("checked"))
                    .isTrue();
            assertThat(persistedValues()).extracting(EFormValue::getVarName).containsExactly("bp");
        }

        @Test
        @DisplayName("should accept a checkbox value only when it is the box's own value, as a browser submits it")
        void shouldAcceptCheckboxValue_onlyWhenItIsTheBoxValue() {
            EFormData checked = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("smoker", "yes", "flag", "on"), CONTEXT);
            var html = org.jsoup.Jsoup.parse(checked.getFormData());
            assertThat(html.selectFirst("input[name=smoker]").hasAttr("checked")).isTrue();
            assertThat(html.selectFirst("input[name=flag]").hasAttr("checked")).isTrue();

            for (Map<String, String> refused : List.of(Map.of("smoker", "on"), Map.of("smoker", "X"),
                    Map.of("flag", "yes"), Map.of("pair", "a"))) {
                assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, refused, CONTEXT))
                        .as(refused.toString())
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason())
                        .isEqualTo(Reason.UNSUPPORTED_FIELD);
            }
        }

        @Test
        @DisplayName("should answer as for a missing patient, before looking the patient up, when the record is restricted")
        void shouldReportPatientNotFound_whenPatientRecordRestricted() {
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.PATIENT_NOT_FOUND);
            verifyNoInteractions(demographicDao);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should use the caller's subject when one is given")
        void shouldUseCallerSubject_whenSubjectGiven() {
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, "Caller subject", Map.of(), CONTEXT);

            assertThat(saved.getSubject()).isEqualTo("Caller subject");
        }

        @Test
        @DisplayName("should save the template defaults and no value rows when no values are given")
        void shouldSaveTemplateDefaultsWithoutValueRows_whenValuesNull() {
            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, null, CONTEXT);

            assertThat(saved.getFormData()).contains("template default").contains("value=\"kept\"");
            verify(eFormValueDao, never()).persist(any());
        }

        @Test
        @DisplayName("should store no value row for a whitespace-only value, as the browser save does")
        void shouldStoreNoValueRow_whenValueIsWhitespace() {
            service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("bp", "   "), CONTEXT);

            verify(eFormValueDao, never()).persist(any());
        }

        @Test
        @DisplayName("should refuse when the template does not exist")
        void shouldRefuse_whenTemplateMissing() {
            when(eFormDao.findById(FID)).thenReturn(null);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.TEMPLATE_UNAVAILABLE);
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse before looking up the template or patient when the caller has no eForm write right")
        void shouldRefuseBeforeLookup_whenGlobalWriteDenied() {
            when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(SecurityException.class);
            verifyNoInteractions(eFormDao, demographicDao, eformDataManager);
        }

        @Test
        @DisplayName("should fail rather than return nothing when the saved row cannot be read back")
        void shouldFail_whenSavedRowCannotBeReadBack() {
            when(eFormDataDao.find(SAVED_FDID)).thenReturn(null);

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(IllegalStateException.class);
        }
        @Test
        void shouldStoreBothAnswers_whenLongFieldNamesStartAlike() {
            EForm form = template(true, null);
            form.setFormHtml("<input name=patientReportedMedicationHistoryFirst>"
                    + "<input name=patientReportedMedicationHistorySecond>");
            when(eFormDao.findById(FID)).thenReturn(form);

            service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("patientReportedMedicationHistoryFirst", "ONE",
                    "patientReportedMedicationHistorySecond", "TWO"), CONTEXT);

            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactlyInAnyOrder(tuple("patientReportedMedicationHistoryFirst", "ONE"),
                            tuple("patientReportedMedicationHistorySecond", "TWO"));
        }

        /** A name the service accepts but the column cuts could not be read back. */
        @ParameterizedTest
        @ValueSource(strings = {"on", "bc"})
        void shouldAcceptNames_asLongAsTheStoredColumn(String province) throws Exception {
            var contract = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                    java.nio.file.Path.of("database/mysql/schema-contract", province + ".json").toFile());
            List<String> types = new ArrayList<>();
            for (var column : contract.at("/schema/columns")) {
                if ("eform_values".equals(column.get(0).asText()) && "var_name".equals(column.get(1).asText())) {
                    types.add(column.get(2).asText());
                }
            }
            assertThat(types).containsExactly("varchar(" + EFormInstanceService.FIELD_NAME_MAX_LENGTH + ")");
        }

        @Test
        @DisplayName("should refuse before any lookup when a field name is longer than eform_values.var_name")
        void shouldRefuseBeforeLookup_whenFieldNameTooLong() {
            Map<String, String> values = Map.of("f".repeat(EFormInstanceService.FIELD_NAME_MAX_LENGTH + 1), "x");

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.INVALID_FIELD_NAME);
            verifyNoInteractions(eFormDao, demographicDao, eformDataManager);
        }

        @Test
        @DisplayName("should refuse a subject longer than eform_data.subject and accept one that fits")
        void shouldRefuseSubject_whenLongerThanColumn() {
            String tooLong = "s".repeat(EFormInstanceService.SUBJECT_MAX_LENGTH + 1);
            Map<String, String> empty = Map.of();

            assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, tooLong, empty, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.INVALID_SUBJECT);
            verify(eformDataManager, never()).saveEformData(any(), any());

            String fits = "s".repeat(EFormInstanceService.SUBJECT_MAX_LENGTH);
            assertThat(service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, fits, empty, CONTEXT).getSubject()).isEqualTo(fits);
        }

        @Test
        @DisplayName("should fill oscarDB fields the caller leaves out, as the new-form page does, and store their values")
        void shouldPrefillDatabaseFields_whenCallerLeavesThemOut() {
            EForm template = template(true, null);
            template.setFormHtml("<html><body><form id=save>"
                    + "<input type=\"text\" name=\"visit\" oscarDB=today>"
                    + "<input type=\"text\" name=\"seen\" oscarDB=today>"
                    + "<input type=\"text\" name=\"bp\" value=\"\">"
                    + "</form><form><input name=outside type=text oscarDB=today></form>"
                    + "<input form=save type=text name=external oscarDB=today></body></html>");
            when(eFormDao.findById(FID)).thenReturn(template);

            try (org.mockito.MockedStatic<EFormUtil> util = org.mockito.Mockito.mockStatic(EFormUtil.class,
                    org.mockito.Mockito.CALLS_REAL_METHODS)) {
                util.when(() -> EFormUtil.getValues(org.mockito.ArgumentMatchers.anyList(),
                        any(io.github.carlos_emr.carlos.report.data.ParameterizedSql.class)))
                        .thenReturn(new ArrayList<>(List.of("2026-11-26")));

                EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                        Map.of("seen", "2026-11-01", "bp", "120/80"), CONTEXT);

                Document html = Jsoup.parse(saved.getFormData());
                assertThat(html.selectFirst("input[name=visit]").attr("value")).isEqualTo("2026-11-26");
                // The caller's value replaces the prefill rather than sitting beside it.
                assertThat(html.selectFirst("input[name=seen]").attr("value")).isEqualTo("2026-11-01");
                assertThat(html.selectFirst("input[name=external]").attr("value")).isEqualTo("2026-11-26");
                assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                        .containsExactlyInAnyOrder(org.assertj.core.groups.Tuple.tuple("seen", "2026-11-01"),
                                org.assertj.core.groups.Tuple.tuple("bp", "120/80"),
                                org.assertj.core.groups.Tuple.tuple("external", "2026-11-26"),
                                org.assertj.core.groups.Tuple.tuple("visit", "2026-11-26"));
            }
        }

        @ParameterizedTest
        @CsvSource({"false, 0", "true, 10016"})
        @DisplayName("should run the template's chart writes once with effective nonblank values including untouched defaults")
        void shouldRunTemplateChartWrites_withSavedFdidAndProgram(boolean programsEnabled, String expectedProgram) {
            var config = mock(CarlosProperties.class);
            when(config.isProgramsEnabled()).thenReturn(programsEnabled);
            when(ectProgramManager.getProgramBeans("999998", null)).thenReturn(
                    List.of(new io.github.carlos_emr.carlos.util.LabelValueBean("Clinic", "10016")));
            when(ectProgramManager.getDefaultProgramId("999998")).thenReturn(10016);

            try (var properties = org.mockito.Mockito.mockStatic(CarlosProperties.class);
                    var util = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                properties.when(CarlosProperties::getInstance).thenReturn(config);
                service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("bp", "120/80", "note", ""), CONTEXT);

                ArgumentCaptor<ArrayList<String>> names = ArgumentCaptor.forClass(ArrayList.class);
                ArgumentCaptor<ArrayList<String>> values = ArgumentCaptor.forClass(ArrayList.class);
                util.verify(() -> EFormUtil.writeInstanceTemplate(eq(loggedInInfo), names.capture(), values.capture(),
                        any(io.github.carlos_emr.carlos.eform.data.EForm.class), eq(String.valueOf(SAVED_FDID)),
                        eq(expectedProgram), eq(CONTEXT)), times(1));
                if (!programsEnabled) {
                    verifyNoInteractions(ectProgramManager);
                }
                // Submitted values plus untouched nonblank template defaults reach chart writes,
                // while the explicitly cleared note stays absent.
                Map<String, String> chartMap = new LinkedHashMap<>();
                for (int i = 0; i < names.getValue().size(); i++) {
                    chartMap.put(names.getValue().get(i), values.getValue().get(i));
                }
                assertThat(chartMap)
                        .containsEntry("bp", "120/80")
                        .containsEntry("untouched", "kept")
                        .containsEntry("smoker", "yes")
                        .containsEntry("route", "po")
                        .doesNotContainKey("note")
                        .doesNotContainKey("flag")
                        .doesNotContainKey("side");
                // eform_values retains its existing nonblank submitted/prefilled-only contract.
                assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                        .containsExactly(org.assertj.core.groups.Tuple.tuple("bp", "120/80"));
            }
        }

        @Test
        @DisplayName("should clear every selection of a multiple select even when it contains an empty-valued option")
        void shouldClearMultipleSelectWithoutSelectingEmptyOption_whenBlankValueSubmitted() {
            String templateHtml = "<html><body><form><select name=\"tags\" multiple>"
                    + "<option value=\"\">None</option>"
                    + "<option value=\"a\" selected>A</option>"
                    + "<option value=\"b\" selected>B</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);

            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("tags", ""), CONTEXT);

            assertThat(Jsoup.parse(saved.getFormData()).select("select[name=tags] option[selected]")).isEmpty();
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        @DisplayName("should update only the exact-case control when another control differs only in letter case")
        void shouldUpdateOnlyExactCaseControl_whenFieldNamesDifferInCase() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"text\" name=\"Dose\" value=\"10mg\">"
                    + "<input type=\"text\" name=\"dose\" value=\"1mg\">"
                    + "<input type=\"radio\" name=\"Side\" value=\"L\" checked>"
                    + "<input type=\"radio\" name=\"Side\" value=\"R\">"
                    + "<input type=\"radio\" name=\"side\" value=\"L\" checked>"
                    + "<input type=\"radio\" name=\"side\" value=\"R\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);

            EFormData saved = service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                    Map.of("dose", "5mg", "side", "R"), CONTEXT);

            Document html = Jsoup.parse(saved.getFormData());
            assertThat(html.select("input[type=text]").stream()
                    .filter(el -> el.attr("name").equals("Dose")).findFirst().orElseThrow().attr("value"))
                    .isEqualTo("10mg");
            assertThat(html.select("input[type=text]").stream()
                    .filter(el -> el.attr("name").equals("dose")).findFirst().orElseThrow().attr("value"))
                    .isEqualTo("5mg");
            assertThat(html.select("input[type=radio][checked]").stream()
                    .map(el -> el.attr("name") + "=" + el.attr("value")).toList())
                    .containsExactly("Side=L", "side=R");
        }

        @Test
        @DisplayName("should let a chart-write failure propagate out of create")
        void shouldPropagateFailure_whenChartWritesFail() {
            Map<String, String> values = Map.of("bp", "1");
            try (org.mockito.MockedStatic<EFormUtil> util = org.mockito.Mockito.mockStatic(EFormUtil.class,
                    org.mockito.Mockito.CALLS_REAL_METHODS)) {
                util.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), any(), any(), any()))
                        .thenThrow(new IllegalStateException("note save failed"));

                // Only propagation is shown here: the service is built directly and persistence is
                // mocked. The rollback itself is @Transactional's, on the Spring-managed bean.
                assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, values, CONTEXT))
                        .isInstanceOf(IllegalStateException.class);
            }
        }
    }

    @Nested
    @DisplayName("revise")
    class Revise {

        @ParameterizedTest
        @ValueSource(strings = {"1\n2", "1\r2", "1\r\n2"})
        void shouldRefuseSingleLineEditsAndEchoes_whenTheBrowserWouldJoinLines(String value) {
            String input = "<input type=text name=reading>";
            EFormData original = storedChoice("reading", "1\n2", "<textarea name=reading>1\n2</textarea>", input);
            Map<String, String> values = Map.of("reading", value);
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            assertThat(original.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        private EFormData storedChoice(String name, String value, String html, String currentTemplate) {
            EForm template = template(true, null);
            template.setFormHtml(currentTemplate);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            previous.setFormData(html);
            when(eFormDataDao.find(5)).thenReturn(previous);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            if (value != null) {
                EFormValue stored = new EFormValue();
                stored.setVarName(name);
                stored.setVarValue(value);
                when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));
            }
            return previous;
        }

        @ParameterizedTest
        @ValueSource(strings = {"<input type=checkbox name=choice value=B>", "<form></form>", "<input name=other>"})
        void shouldKeepCheckboxEmpty_whenAStoredOptionReturnsAsCheckedByDefault(String previousHtml) {
            storedChoice("choice", "A", previousHtml,
                    "<input type=checkbox name=choice value=A checked>");
            Map<String, String> echo = service.get(loggedInInfo, 5).values();
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                EFormData revision = service.revise(loggedInInfo, 5, null, echo, CONTEXT);
                assertThat(Jsoup.parse(revision.getFormData()).select("input[name=choice][checked]")).isEmpty();
                assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("A");
                ArgumentCaptor<List<String>> names = ArgumentCaptor.captor();
                writer.verify(() -> EFormUtil.writeInstanceTemplate(eq(loggedInInfo), names.capture(), any(),
                        any(), anyString(), nullable(String.class), eq(CONTEXT)));
                assertThat(names.getValue()).doesNotContain("choice");
            }
        }

        @Test
        void shouldAcceptANewCheckboxValue_whenTheSavedGroupWasEmpty() {
            String checkbox = "<input type=checkbox name=choice value=B>";
            storedChoice("choice", "A", checkbox, checkbox);
            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("choice", "B"), CONTEXT);
            assertThat(Jsoup.parse(revision.getFormData()).select("input[checked]").val()).isEqualTo("B");
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("B");
        }

        @Test
        void shouldKeepTheSourceCurrent_whenAStoredTextDateCannotFitTheNewDateInput() {
            EFormData previous = storedChoice("visit", "2026-02-30", "<input name=visit value=2026-02-30>",
                    "<input type=date name=visit>");
            for (Map<String, String> values : List.of(NO_VALUES, Map.of("visit", "2026-02-30"))) {
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldRefuseCheckboxEcho_whenTheOnlyCheckedOptionContradictsTheStoredValue() {
            String boxes = "<input type=checkbox name=choice value=A><input type=checkbox name=choice value=B checked>";
            EFormData previous = storedChoice("choice", "A", boxes, boxes);
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("choice", "A"), CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.AMBIGUOUS_CHECKBOXES);
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldRefuseReplacementOfUniqueCheckbox_whenTheCheckedIdChanges() {
            EFormData previous = storedChoice("consent", "yes", "<input type=checkbox id=A name=consent value=yes checked>",
                    "<input type=checkbox id=B name=consent value=yes>");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("consent", "yes"), CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.AMBIGUOUS_CHECKBOXES);
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldKeepEmptySelection_whenAHistoricalOptionReturns() {
            storedChoice("sites", "A", "<select name=sites multiple><option>B</option></select>",
                    "<select name=sites multiple><option selected>A</option><option>B</option></select>");
            EFormData saved = service.revise(loggedInInfo, 5, null, Map.of("sites", "A"), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("option[selected]")).isEmpty();
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("A");
        }

        @ParameterizedTest
        @ValueSource(strings = {"<option value=x>Home</option><option value=x>Clinic</option>",
                "<option value=x>Home</option>"})
        void shouldRefuseGuessingWhichOptionWasSelected_whenValuesRepeat(String options) {
            EFormData previous = storedChoice("sites", "x", "<select name=sites multiple><option value=x>Home</option>"
                    + "<option value=x selected>Clinic</option></select>", "<select name=sites multiple>" + options + "</select>");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("sites", "x"), CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @ParameterizedTest
        @ValueSource(strings = {"<option>PO</option><option>IV</option>", "<option>PO</option>"})
        void shouldRefuseToFileAnotherRoute_whenMultipleOptionsAreReorderedOrRemoved(String options) {
            EFormData previous = storedChoice("route", "IV", "<select name=route multiple><option selected>IV</option>"
                    + "<option selected>PO</option></select>", "<select multiple name=route>" + options
                    + "</select><!-- <template><EncounterNote>$t{route}</EncounterNote></template> -->");
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("route", "IV"), CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
                writer.verify(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString()), never());
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "<!-- <template><EncounterNote>Route $t{route}</EncounterNote></template> -->"})
        void shouldRefuseAnEcho_whenReorderingPutsABlankBeforeTheSavedRoute(String chartAction) {
            EFormData previous = storedChoice("route", "IV",
                    "<select name=route multiple><option selected>IV</option>"
                            + "<option selected value=''>Unspecified</option></select>",
                    "<select name=route multiple><option value=''>Unspecified</option><option>IV</option></select>" + chartAction);
            var echo = service.get(loggedInInfo, 5).values();
            assertThat(echo).containsEntry("route", "IV");
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                writer.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString())).thenAnswer(call -> null);
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, echo, CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
                writer.verify(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString()), never());
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "<option disabled value=''>None</option>"})
        void shouldKeepSurvivingChoices_whenTheBlankFirstOptionIsUnavailableWithoutChartActions(String placeholder) {
            storedChoice("sites", null,
                    "<select name=sites multiple><option selected value=''>None</option>"
                            + "<option selected>B</option><option selected>C</option></select>",
                    "<select name=sites multiple>" + placeholder
                            + "<option selected>A</option><option>B</option><option>C</option></select>");
            var echo = service.get(loggedInInfo, 5).values();
            assertThat(echo).containsEntry("sites", "");
            EFormData revision = service.revise(loggedInInfo, 5, null, echo, CONTEXT);
            assertThat(Jsoup.parse(revision.getFormData()).select("option[selected]").eachText())
                    .containsExactly("B", "C");
            assertThat(persistedValues()).isEmpty();

            // The blank has no value row and is no longer in the template. A later
            // GET/PUT must still preserve both choices instead of restoring default A.
            when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID)).thenReturn(SAVED_FDID);
            when(eFormDataDao.lockForAttachmentSync(SAVED_FDID)).thenReturn(revision);
            var secondEcho = service.get(loggedInInfo, SAVED_FDID).values();
            assertThat(secondEcho).containsEntry("sites", "");
            EFormData next = service.revise(loggedInInfo, SAVED_FDID, null, secondEcho, CONTEXT);
            assertThat(Jsoup.parse(next.getFormData()).select("option[selected]").eachText())
                    .containsExactly("B", "C");
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "<option value=''>None</option>"})
        void shouldRefuseToFileASurvivingRoute_whenTheBlankFirstOptionIsRemovedOrReordered(String placeholder) {
            EFormData previous = storedChoice("route", null,
                    "<select name=route multiple><option selected value=''>None</option><option selected>IV</option></select>",
                    "<select name=route multiple><option>IV</option>" + placeholder + "</select>"
                            + "<!-- <template><EncounterNote>Route $t{route}</EncounterNote></template> -->");
            var echo = service.get(loggedInInfo, 5).values();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, echo, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldKeepSourceCurrent_whenCheckedDuplicateIsRemoved() {
            String other = "<input type=checkbox name=consent id=B>";
            EFormData previous = storedChoice("consent", "on",
                    "<input type=checkbox name=consent id=A checked>" + other, other);
            Map<String, String> echo = service.get(loggedInInfo, 5).values();

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, echo, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.AMBIGUOUS_CHECKBOXES);
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldRestoreTheCheckedBox_whenOnlyTheUncheckedDuplicateIsRemoved() {
            String box = "<input type=checkbox name=consent id=A>";
            storedChoice("consent", "on", box.replace(">", " checked>") + "<input type=checkbox name=consent id=B>", box);
            EFormData saved = service.revise(loggedInInfo, 5, null, Map.of("consent", "on"), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("input[checked]"))
                    .extracting(org.jsoup.nodes.Element::id).containsExactly("A");
        }

        @ParameterizedTest
        @ValueSource(strings = {"<input type=password name=dose value=1>",
                "<input name=dose value=1><textarea name=dose></textarea>"})
        void shouldRefuseBeforeFiling_whenTemplateDefaultConflictsWithCarriedDose(String controls) {
            String template = "<form>" + controls + "</form>"
                    + "<!-- <template><prevention><type>MMR</type><dose>$t{dose}</dose></prevention></template> -->";
            EFormData previous = storedChoice("dose", "2", "<form><input name=dose value=2></form>", template);
            Map<String, String> echo = service.get(loggedInInfo, 5).values();
            assertThat(echo).containsEntry("dose", "2");
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                for (Map<String, String> values : List.of(echo, NO_VALUES)) {
                    assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                            .isInstanceOf(EFormInstanceException.class)
                            .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.VALUE_CONFLICT);
                }
                writer.verify(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString()), never());
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"2", "1"})
        void shouldShowTheStoredDose_whenItsBoxBecameANumberBox(String templateDefault) {
            storedChoice("dose", "2", "<input name=dose value=2>",
                    "<input type=number name=dose value=" + templateDefault + ">");
            EFormData revision = service.revise(loggedInInfo, 5, null, service.get(loggedInInfo, 5).values(), CONTEXT);
            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=dose]").val()).isEqualTo("2");
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("2");
        }

        @Test
        void shouldTreatANumberBoxAsATextBox_whenItsValueIsChangedOrLeftOut() {
            String box = "<input type=number name=dose value=1>";
            storedChoice("dose", "2", box.replace("=1", "=2"), box);
            assertThat(Jsoup.parse(service.revise(loggedInInfo, 5, null, Map.of("dose", "3"), CONTEXT).getFormData())
                    .select("input[name=dose]").val()).isEqualTo("3");
            storedChoice("dose", "2", box.replace("=1", "=2"), box);
            assertThat(Jsoup.parse(service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT).getFormData())
                    .select("input[name=dose]").val()).isEqualTo("1");
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("3");
        }

        @Test
        void shouldReportAClearedNumberBox_whenItsTemplateHasADefault() {
            storedChoice("dose", null, "<input type=number name=dose value=''>", "<input type=number name=dose value=1>");
            Map<String, String> echo = service.get(loggedInInfo, 5).values();
            assertThat(echo).containsExactly(Map.entry("dose", ""));
            EFormData revision = service.revise(loggedInInfo, 5, null, echo, CONTEXT);
            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=dose]").val()).isEmpty();
        }

        @Test
        void shouldKeepTheSourceCurrent_whenAStoredAnswerCannotFitTheNumberBox() {
            EFormData previous = storedChoice("dose", "2 mg", "<input name=dose value='2 mg'>", "<input type=number name=dose>");
            for (Map<String, String> values : List.of(NO_VALUES, Map.of("dose", "2 mg"))) {
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.UNSUPPORTED_FIELD);
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
        }

        @Test
        void shouldKeepSourceCurrent_whenAStoredRouteWouldFallBackToAnotherRoute() {
            EFormData previous = storedChoice("route", "IV", "<select name=route><option selected>IV</option></select>",
                    "<select name=route><option disabled>Other</option><option>PO</option><option>IM</option></select>");
            Map<String, String> echo = service.get(loggedInInfo, 5).values();
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                for (Map<String, String> values : List.of(NO_VALUES, echo)) {
                    assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                            .isInstanceOf(EFormInstanceException.class)
                            .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SELECT_CONFLICT);
                }
                writer.verify(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString()), never());
            }
            assertThat(previous.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
            assertThat(persistedValues()).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"<select name=route><option disabled>IV</option><option>PO</option></select>",
                "<select size=3 name=route><option>PO</option></select>"})
        void shouldCarryHistoricalValue_whenNoNewRouteWouldBeSubmitted(String template) {
            storedChoice("route", "IV", "<select name=route><option selected>IV</option></select>", template);
            EFormData saved = service.revise(loggedInInfo, 5, null, Map.of("route", "IV"), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("option[selected]").eachText()).doesNotContain("PO");
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("IV");
        }

        @Test
        void shouldKeepHistoricalRoute_whenTheRemainingPlaceholderIsBlank() {
            storedChoice("route", "IV", "<select name=route><option selected>IV</option></select>",
                    "<select name=route><option value=''>Choose</option><option selected>PO</option></select>");
            EFormData saved = service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("option[selected]")).isEmpty();
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("IV");
        }

        @Test
        void shouldUseTheEchoedValue_whenMultipleSelectBecomesSingle() {
            // An earlier edit removed A, so only B survived in the old HTML. Both are now available again.
            storedChoice("sites", "A", "<select multiple name=sites><option selected>B</option></select>",
                    "<select name=sites><option>B</option><option>A</option></select>");
            EFormData saved = service.revise(loggedInInfo, 5, null, Map.of("sites", "A"), CONTEXT);
            assertThat(Jsoup.parse(saved.getFormData()).select("option[selected]").eachText()).containsExactly("A");
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("A");
        }

        @ParameterizedTest
        @ValueSource(strings = {"disabled", "form=other"})
        void shouldPreserveOnlySubmittedChoices_whenRevisingTwice(String excluded) {
            String other = "<select multiple name=sites " + excluded + "><option selected>C</option></select>";
            String choices = "<select multiple name=sites><option selected>A</option><option selected>B</option>"
                    + "<option selected disabled>D</option><optgroup disabled><option selected>E</option></optgroup></select>";
            String before = "<form id=save>" + other + choices + "</form><form id=other></form>";
            String after = "<form><select multiple name=sites><option>A</option><option>B</option>"
                    + "<option>C</option><option>D</option><option>E</option></select></form>";
            storedChoice("sites", "A", before, after);
            int fdid = 5;
            for (int i = 0; i < 2; i++) {
                Map<String, String> echo = service.get(loggedInInfo, fdid).values();
                EFormData revision = service.revise(loggedInInfo, fdid, null, echo, CONTEXT);
                assertThat(Jsoup.parse(revision.getFormData()).select("option[selected]").eachText()).containsExactly("A", "B");
                fdid = revision.getId();
                when(eFormDataDao.lockForAttachmentSync(fdid)).thenReturn(revision);
                EFormValue current = persistedValues().getLast();
                when(eFormValueDao.findByFormDataId(fdid)).thenReturn(List.of(current));
            }
            assertThat(persistedValues()).extracting(EFormValue::getVarValue).containsExactly("A", "A");
        }


        @Test
        @DisplayName("should save a new revision and retire the old row when the instance is current")
        void shouldSaveRevisionAndRetireOldRow_whenInstanceCurrent() {
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("bp", "130/85"), CONTEXT);

            assertThat(revision.getId()).isEqualTo(SAVED_FDID);
            assertThat(revision.isCurrent()).isTrue();
            assertThat(revision.getDemographicId()).isEqualTo(DEMOGRAPHIC_NO);
            assertThat(revision.getSubject()).isEqualTo("Earlier subject");
            assertThat(revision.getFormData()).contains("value=\"130/85\"");
            assertThat(previous.isCurrent()).isFalse();
            assertThat(previous.getFormData()).isEqualTo("<html>earlier</html>");
            verify(eFormDataDao).merge(previous);
        }

        @Test
        @DisplayName("should refuse without saving when the instance was already retired")
        void shouldRefuseWithoutSaving_whenInstanceRetired() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, false));
            Map<String, String> values = Map.of("bp", "1");

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.RETIRED);
            verify(eformDataManager, never()).saveEformData(any(), any());
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should report not found when no instance has the id")
        void shouldReportNotFound_whenInstanceMissing() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(null);

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse as an instance-level denial without saving when the caller may not write this patient's eForms")
        void shouldRefuseWithoutSaving_whenPatientScopedWriteDenied() {
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            denyPatientScoped(SecurityInfoManager.WRITE);

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse as an instance-level denial when the patient record is restricted")
        void shouldRefuseAsInstanceDenial_whenPatientRecordRestricted() {
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, NO_VALUES, CONTEXT))
                    .isInstanceOf(EFormInstanceService.InstanceAccessDeniedException.class);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should carry forward a stored value the template cannot show, sent back or omitted")
        void shouldCarryForwardStoredUnsupportedValue_whenSentBackOrOmitted() {
            EFormValue stored = new EFormValue();
            stored.setVarName("script");
            stored.setVarValue("7");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> instance(5, true));

            service.revise(loggedInInfo, 5, null, Map.of("script", "7", "bp", "1"), CONTEXT);
            service.revise(loggedInInfo, 5, null, Map.of("bp", "2"), CONTEXT);

            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("bp", "1"), org.assertj.core.groups.Tuple.tuple("script", "7"),
                            org.assertj.core.groups.Tuple.tuple("bp", "2"), org.assertj.core.groups.Tuple.tuple("script", "7"));
        }

        @Test
        @DisplayName("should refuse a changed value for a field the template cannot show")
        void shouldRefuse_whenUnsupportedStoredValueChanged() {
            EFormValue stored = new EFormValue();
            stored.setVarName("script");
            stored.setVarValue("7");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);

            Map<String, String> changed = Map.of("script", "8");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, changed, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.UNSUPPORTED_FIELD);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should give an omitted field the template default, since values replace the old ones")
        void shouldUseTemplateDefault_whenFieldOmittedFromRevision() {
            storedChoice("note", "Earlier note", "<textarea name=note>Earlier note</textarea>", TEMPLATE_HTML);

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("bp", "130/85"), CONTEXT);

            assertThat(revision.getFormData()).contains("template default", "value=\"kept\"").doesNotContain("Earlier note");
            assertThat(persistedValues()).extracting(EFormValue::getVarName).containsExactly("bp");
        }

        @Test
        @DisplayName("should use the caller's subject when one is given")
        void shouldUseCallerSubject_whenSubjectGiven() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));

            EFormData revision = service.revise(loggedInInfo, 5, "Corrected", Map.of(), CONTEXT);

            assertThat(revision.getSubject()).isEqualTo("Corrected");
        }

        @Test
        @DisplayName("should still revise an instance whose template has since been retired, as the browser re-save does")
        void shouldSaveRevision_whenTemplateRetired() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            when(eFormDao.findById(FID)).thenReturn(template(false, null));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("bp", "130/85"), CONTEXT);

            assertThat(revision.getId()).isEqualTo(SAVED_FDID);
        }

        @Test
        @DisplayName("should refuse without retiring the old row when its template has been removed")
        void shouldRefuseWithoutRetiring_whenTemplateRemoved() {
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(eFormDao.findById(FID)).thenReturn(null);

            Map<String, String> empty = Map.of();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, empty, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.TEMPLATE_UNAVAILABLE);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should refuse without saving when the instance is role restricted and the caller lacks the role object")
        void shouldRefuseWithoutSaving_whenInstanceRoleTypeDenied() {
            EFormData previous = instance(5, true);
            previous.setRoleType("doctor");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            Map<String, String> empty = Map.of();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, empty, CONTEXT))
                    .isInstanceOf(InstanceAccessDeniedException.class)
                    .hasMessage("missing required sec object (_eform.doctor)");
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse before locking the row when a field name is blank")
        void shouldRefuseBeforeLocking_whenFieldNameBlank() {
            Map<String, String> blankName = Map.of("", "x");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, blankName, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.INVALID_FIELD_NAME);
            verify(eFormDataDao, never()).lockForAttachmentSync(anyInt());
        }

        @Test
        @DisplayName("should refuse before locking the row when the caller has no eForm write right")
        void shouldRefuseBeforeLocking_whenGlobalWriteDenied() {
            when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(false);

            Map<String, String> empty = Map.of();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, empty, CONTEXT))
                    .isInstanceOf(SecurityException.class);
            verify(eFormDataDao, never()).lockForAttachmentSync(anyInt());
        }

        @Test
        @DisplayName("should audit the revision against the patient in the service transaction, naming the replaced row")
        void shouldAuditRevision_withReplacedRow() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));

            service.revise(loggedInInfo, 5, null, Map.of(), CONTEXT);

            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE, EFormInstanceService.AUDIT_CONTENT,
                    String.valueOf(SAVED_FDID), String.valueOf(DEMOGRAPHIC_NO), "Revision of eform data 5"));
        }

        @Test
        @DisplayName("should refuse before locking the row when the body names no values, rather than reset the form")
        void shouldRefuseBeforeLocking_whenValuesMissing() {
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, "subject only", null, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.VALUES_REQUIRED);
            verify(eFormDataDao, never()).lockForAttachmentSync(anyInt());
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse a revision of a latest-only form that a newer form of the patient has replaced")
        void shouldRefuseAsSuperseded_whenNewerFormExistsForLatestOnlyTemplate() {
            EForm template = template(true, null);
            template.setShowLatestFormOnly(true);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            EFormData newer = instance(9, true);
            newer.setShowLatestFormOnly(true);
            when(eFormDataDao.lockForAttachmentSync(9)).thenReturn(newer);
            when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID))
                    .thenReturn(9);

            Map<String, String> values = Map.of("bp", "1");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.SUPERSEDED);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse a revision when the saved row itself is latest-only and a newer form exists")
        void shouldRefuseAsSuperseded_whenPreviousRowLatestOnlyHasNewerCurrentRow() {
            EFormData previous = instance(5, true);
            previous.setShowLatestFormOnly(true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID))
                    .thenReturn(9);

            Map<String, String> values = Map.of("bp", "1");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.SUPERSEDED);
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should revise a latest-only form when it is still the patient's newest")
        void shouldRevise_whenLatestOnlyFormIsNewest() {
            EForm template = template(true, null);
            template.setShowLatestFormOnly(true);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID))
                    .thenReturn(5);

            assertThat(service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT).getId()).isEqualTo(SAVED_FDID);
        }

        @ParameterizedTest
        @ValueSource(booleans = {true, false})
        void shouldRespectSavedVisibility_whenTheTemplateFlagChanges(boolean currentlyLatestOnly) {
            EForm current = template(true, null);
            current.setShowLatestFormOnly(currentlyLatestOnly);
            when(eFormDao.findById(FID)).thenReturn(current);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            EFormData newer = instance(9, true);
            newer.setShowLatestFormOnly(!currentlyLatestOnly);
            when(eFormDataDao.latestCurrentIdForUpdate(DEMOGRAPHIC_NO, FID)).thenReturn(9);
            when(eFormDataDao.lockForAttachmentSync(9)).thenReturn(newer);

            if (currentlyLatestOnly) {
                assertThat(service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT).getId()).isEqualTo(SAVED_FDID);
            } else {
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.SUPERSEDED);
                verifyNoInteractions(eformDataManager);
            }
        }

        @org.junit.jupiter.params.ParameterizedTest
        @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
        void shouldRequireDelegatedConsultationWrite_whenRevisingALinkedForm(boolean responseLink) {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            var response = new ConsultResponseDoc(109, 5, ConsultResponseDoc.DOCTYPE_EFORM, "111");
            var packet = new io.github.carlos_emr.carlos.commn.model.ConsultDocs(40, 5, "E", "111");
            if (responseLink) {
                when(consultResponseDocDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(response));
            } else {
                when(consultDocsDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(packet));
            }
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, "42")).thenReturn(true);

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT, false))
                    .isInstanceOf(EFormInstanceService.ConsultationScopeRequiredException.class);
            verifyNoInteractions(eformDataManager);
            assertThat(response.getDocumentNo()).isEqualTo(5);
            assertThat(packet.getDocumentNo()).isEqualTo(5);
        }

        @Test
        void shouldMoveConsultationResponse_whenRevisingThroughTheReleaseConstructor() {
            registerMock(ConsultResponseDocDao.class, consultResponseDocDao);
            var compatible = new EFormInstanceService(securityInfoManager, eformDataManager, eFormDao, eFormDataDao,
                    eFormValueDao, demographicDao, eFormDocsDao, consultDocsDao, consultResponseDocDao, ectProgramManager);
            EFormData original = instance(5, true);
            original.setRoleType("doctor");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(original);
            var response = new ConsultResponseDoc(109, 5, ConsultResponseDoc.DOCTYPE_EFORM, "111");
            when(consultResponseDocDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(response));

            EFormData revision = compatible.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT);

            verify(securityInfoManager).hasPrivilege(loggedInInfo, "_eform.doctor", SecurityInfoManager.READ, null);
            assertThat(response.getDocumentNo()).isEqualTo(revision.getId());
            verify(consultResponseDocDao).merge(response);
        }

        @Test
        void shouldRefuseBeforeWriting_whenConsultationResponseAccessIsMissing() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            var response = new ConsultResponseDoc(109, 5, ConsultResponseDoc.DOCTYPE_EFORM, "111");
            when(consultResponseDocDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(response));
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, "42")).thenReturn(false);
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT))
                    .isInstanceOf(SecurityException.class);
            verifyNoInteractions(eformDataManager);
            assertThat(response.getDocumentNo()).isEqualTo(5);
        }

        @Test
        @DisplayName("should give the revision the old row's attachments and the packets and eForms that attached it")
        void shouldMoveAttachments_toRevision() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            io.github.carlos_emr.carlos.commn.model.EFormDocs ownLab =
                    new io.github.carlos_emr.carlos.commn.model.EFormDocs(5, 300, "L", "111");
            ownLab.setLabType("HL7");
            when(eFormDocsDao.findByFdidForUpdate(5)).thenReturn(List.of(ownLab));
            io.github.carlos_emr.carlos.commn.model.ConsultDocs packet =
                    new io.github.carlos_emr.carlos.commn.model.ConsultDocs(40, 5, "E", "111");
            when(consultDocsDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(packet));
            io.github.carlos_emr.carlos.commn.model.EFormDocs otherEForm =
                    new io.github.carlos_emr.carlos.commn.model.EFormDocs(88, 5, "E", "111");
            when(eFormDocsDao.findActiveEFormLinksForUpdate(5, DEMOGRAPHIC_NO)).thenReturn(List.of(otherEForm));

            service.revise(loggedInInfo, 5, null, Map.of("bp", "1"), CONTEXT);

            ArgumentCaptor<io.github.carlos_emr.carlos.commn.model.EFormDocs> copies =
                    ArgumentCaptor.forClass(io.github.carlos_emr.carlos.commn.model.EFormDocs.class);
            verify(eFormDocsDao).persist(copies.capture());
            assertThat(copies.getValue().getFdid()).isEqualTo(SAVED_FDID);
            assertThat(copies.getValue().getDocumentNo()).isEqualTo(300);
            assertThat(copies.getValue().getDocType()).isEqualTo("L");
            assertThat(copies.getValue().getLabType()).isEqualTo("HL7");
            // The retired row keeps its own attachment, so its history still shows what it carried.
            assertThat(ownLab.getFdid()).isEqualTo(5);
            assertThat(packet.getDocumentNo()).isEqualTo(SAVED_FDID);
            verify(consultDocsDao).merge(packet);
            assertThat(otherEForm.getDocumentNo()).isEqualTo(SAVED_FDID);
            verify(eFormDocsDao).merge(otherEForm);
        }

        @Test
        @DisplayName("should refuse cleanly with attachment unavailable when EFormDocsDao rejects an unrouted lab copy")
        void shouldRefuseWithAttachmentUnavailable_whenLabLinkRejectedByDao() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            io.github.carlos_emr.carlos.commn.model.EFormDocs unroutedLab =
                    new io.github.carlos_emr.carlos.commn.model.EFormDocs(5, 301, "L", "111");
            unroutedLab.setLabType("MDS");
            when(eFormDocsDao.findByFdidForUpdate(5)).thenReturn(List.of(unroutedLab));
            doThrow(new IllegalArgumentException("Lab attachment does not belong to this patient"))
                    .when(eFormDocsDao).persist(any(io.github.carlos_emr.carlos.commn.model.EFormDocs.class));

            Map<String, String> values = Map.of("bp", "1");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.ATTACHMENT_UNAVAILABLE);
        }

        @Test
        @DisplayName("should propagate the original error when a non-lab attachment copy fails")
        void shouldPropagateCopyFailure_whenDocumentLinkRejectedByDao() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));
            var document = new io.github.carlos_emr.carlos.commn.model.EFormDocs(5, 302, "D", "111");
            when(eFormDocsDao.findByFdidForUpdate(5)).thenReturn(List.of(document));
            var failure = new IllegalArgumentException("Invalid document link");
            doThrow(failure).when(eFormDocsDao).persist(any(io.github.carlos_emr.carlos.commn.model.EFormDocs.class));

            Map<String, String> values = Map.of("bp", "1");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isSameAs(failure);
        }

        @Test
        @DisplayName("should refuse as an instance-level denial, not a 409, when a retired row's patient is closed to the caller")
        void shouldRefuseAsInstanceDenial_whenRetiredRowDenied() {
            EFormData previous = instance(5, false);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            denyPatientScoped(SecurityInfoManager.WRITE);

            Map<String, String> empty = Map.of();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, empty, CONTEXT))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormDataDao, never()).merge(any());
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should refuse plainly, not as not-found, when the template but not the row is role restricted")
        void shouldRefuseAsAccessDenied_whenOnlyTemplateRoleTypeDenied() {
            when(eFormDao.findById(FID)).thenReturn(template(true, "doctor"));
            EFormData previous = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            // The row passed its own checks, so the caller can GET and DELETE it: hiding it as
            // not found on PUT alone would be inconsistent.
            Map<String, String> empty = Map.of();
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, empty, CONTEXT))
                    .isInstanceOf(SecurityException.class)
                    .isNotInstanceOf(InstanceAccessDeniedException.class)
                    .hasMessage("missing required sec object (_eform.doctor)");
            assertThat(previous.isCurrent()).isTrue();
            verify(eformDataManager, never()).saveEformData(any(), any());
        }

        @Test
        @DisplayName("should keep every choice of a multiple select sent back unchanged, and replace them when it changes")
        void shouldKeepMultipleSelections_whenValueSentBackUnchanged() {
            String templateHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"a\">A</option><option value=\"b\">B</option><option value=\"c\">C</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> {
                EFormData data = instance(5, true);
                data.setFormData(templateHtml.replace("\"a\">", "\"a\" selected>").replace("\"c\">", "\"c\" selected>"));
                return data;
            });
            EFormValue stored = new EFormValue();
            stored.setVarName("sites");
            stored.setVarValue("a"); // the browser save stores the first choice only
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData unchanged = service.revise(loggedInInfo, 5, null, Map.of("sites", "a"), CONTEXT);
            assertThat(Jsoup.parse(unchanged.getFormData()).select("select[name=sites] option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("a", "c");

            EFormData changed = service.revise(loggedInInfo, 5, null, Map.of("sites", "b"), CONTEXT);
            assertThat(Jsoup.parse(changed.getFormData()).select("select[name=sites] option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("b");
        }

        @Test
        @DisplayName("should keep remaining multiple select choices when the first stored choice was removed from the template")
        void shouldKeepRemainingMultipleChoices_whenFirstChoiceRemovedFromTemplate() {
            String oldHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"a\" selected>A</option><option value=\"b\">B</option><option value=\"c\" selected>C</option>"
                    + "</select></form></body></html>";
            String currentTemplateHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"b\">B</option><option value=\"c\">C</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(currentTemplateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> {
                EFormData data = instance(5, true);
                data.setFormData(oldHtml);
                return data;
            });
            EFormValue stored = new EFormValue();
            stored.setVarName("sites");
            stored.setVarValue("a");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("sites", "a"), CONTEXT);

            assertThat(Jsoup.parse(revision.getFormData()).select("select[name=sites] option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("c");
            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("sites", "a"));
        }

        @Test
        @DisplayName("should uncheck every radio, as a browser re-save does, when a carried value is no longer a choice")
        void shouldUncheckEveryRadio_whenCarriedValueIsNoLongerAChoice() {
            // The template was edited from Y/N to Yes/No (No checked) after the row stored allergy=Y.
            String templateHtml = "<html><body><form>"
                    + "<input type=\"radio\" name=\"allergy\" value=\"Yes\">"
                    + "<input type=\"radio\" name=\"allergy\" value=\"No\" checked>"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> instance(5, true));
            EFormValue stored = new EFormValue();
            stored.setVarName("allergy");
            stored.setVarValue("Y");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("allergy", "Y"), CONTEXT);

            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=allergy][checked]")).isEmpty();
            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("allergy", "Y"));
        }

        @Test
        @DisplayName("should check the box a browser save checked when a carried checkbox group value is sent back")
        void shouldCheckBox_whenCarriedCheckboxGroupValueSentBack() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"symptoms\" value=\"cough\">"
                    + "<input type=\"checkbox\" name=\"symptoms\" value=\"fever\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            previous.setFormData(templateHtml.replace("value=\"fever\"", "value=\"fever\" checked"));
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            EFormValue stored = new EFormValue();
            stored.setVarName("symptoms");
            stored.setVarValue("fever");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            // fever is the group's second box; setValues would check only the first (cough).
            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("symptoms", "fever"), CONTEXT);

            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=symptoms][checked]"))
                    .extracting(box -> box.attr("value")).containsExactly("fever");
            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("symptoms", "fever"));
        }

        @Test
        @DisplayName("should carry a left-out stored value that is no longer one of its control's choices")
        void shouldCarryOmittedValue_whenNoLongerAChoice() {
            // The template was edited from Y/N to Yes/No (No checked) after the row stored allergy=Y.
            String templateHtml = "<html><body><form>"
                    + "<input type=\"radio\" name=\"allergy\" value=\"Yes\">"
                    + "<input type=\"radio\" name=\"allergy\" value=\"No\" checked>"
                    + "<input type=\"text\" name=\"bp\" value=\"\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> instance(5, true));
            EFormValue stored = new EFormValue();
            stored.setVarName("allergy");
            stored.setVarValue("Y");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("bp", "120/80"), CONTEXT);

            // Shown as a browser re-save shows it (no choice checked), and its value row kept.
            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=allergy][checked]")).isEmpty();
            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("bp", "120/80"),
                            org.assertj.core.groups.Tuple.tuple("allergy", "Y"));
        }

        @Test
        @DisplayName("should clear only the checkbox named exactly as sent, not a differently cased one")
        void shouldClearOnlyExactName_whenCheckboxNamesDifferInCase() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"flag\" checked>"
                    + "<input type=\"checkbox\" name=\"Flag\" checked>"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> instance(5, true));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("flag", ""), CONTEXT);

            var html = Jsoup.parse(revision.getFormData());
            assertThat(html.select("input[checked]")).extracting(box -> box.attr("name")).containsExactly("Flag");
        }

        @Test
        @DisplayName("should keep a single surviving multiple select choice across two consecutive unchanged revisions")
        void shouldKeepSurvivingMultipleSelectChoice_acrossTwoConsecutiveUnchangedRevisions() {
            String oldHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"a\" selected>A</option><option value=\"b\">B</option><option value=\"c\" selected>C</option>"
                    + "</select></form></body></html>";
            String currentTemplateHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"b\">B</option><option value=\"c\">C</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(currentTemplateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> {
                EFormData data = instance(5, true);
                data.setFormData(oldHtml);
                return data;
            });
            EFormValue stored = new EFormValue();
            stored.setVarName("sites");
            stored.setVarValue("a");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData rev1 = service.revise(loggedInInfo, 5, null, Map.of("sites", "a"), CONTEXT);
            assertThat(Jsoup.parse(rev1.getFormData()).select("select[name=sites] option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("c");

            // Feed rev1 back as the previous row for a second consecutive unchanged revision.
            when(eFormDataDao.lockForAttachmentSync(6)).thenAnswer(call -> {
                EFormData data = instance(6, true);
                data.setFormData(rev1.getFormData());
                return data;
            });
            List<EFormValue> firstRevisionValues = persistedValues();
            assertThat(firstRevisionValues).extracting(EFormValue::getVarName).containsExactly("sites");
            when(eFormValueDao.findByFormDataId(6)).thenReturn(firstRevisionValues);
            when(eFormDataDao.find(6)).thenReturn(rev1);
            Map<String, String> readBack = service.get(loggedInInfo, 6).values();
            EFormData rev2 = service.revise(loggedInInfo, 6, null, readBack, CONTEXT);
            assertThat(Jsoup.parse(rev2.getFormData()).select("select[name=sites] option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("c");
        }

        @Test
        @DisplayName("should preserve only the previously checked box when carried checkboxes share both name and value")
        void shouldPreserveCheckedIndex_whenCarriedDuplicateValueCheckboxesDisambiguated() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "</form></body></html>";
            String previousHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "<input type=\"checkbox\" name=\"consent\" checked=\"checked\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> {
                EFormData data = instance(5, true);
                data.setFormData(previousHtml);
                return data;
            });
            EFormValue stored = new EFormValue();
            stored.setVarName("consent");
            stored.setVarValue("on");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("consent", "on"), CONTEXT);

            var boxes = Jsoup.parse(revision.getFormData()).select("input[type=checkbox][name=consent]");
            assertThat(boxes).hasSize(2);
            assertThat(boxes.get(0).hasAttr("checked")).isFalse();
            assertThat(boxes.get(1).hasAttr("checked")).isTrue();
        }

        @Test
        void shouldRestoreAllCheckedChoices_whenOnlyTheFirstStoredValueIsUnique() {
            String boxes = "<input type=checkbox name=flag id=first value=a><input type=checkbox name=flag id=second value=b>"
                    + "<input type=checkbox name=flag id=third value=b>";
            EForm template = template(true, null);
            template.setFormHtml("<form>" + boxes + "</form>");
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            previous.setFormData("<form>" + boxes.replace("id=first", "id=first checked").replace("id=third", "id=third checked") + "</form>");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            EFormValue stored = new EFormValue();
            stored.setVarName("flag");
            stored.setVarValue("a");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));
            EFormData revised = service.revise(loggedInInfo, 5, null, Map.of("flag", "a"), CONTEXT);
            assertThat(Jsoup.parse(revised.getFormData()).select("input[checked]"))
                    .extracting(org.jsoup.nodes.Element::id).containsExactly("first", "third");
        }

        @Test
        void shouldRefuseTheEcho_whenReorderingCheckedBoxesChangesTheFirstChartValue() {
            String iv = "<input type=checkbox name=route id=iv value=IV checked>";
            String po = "<input type=checkbox name=route id=po value=PO checked>";
            EFormData source = storedChoice("route", "IV", "<form>" + iv + po + "</form>",
                    "<form>" + po + iv + "</form><!-- <template><EncounterNote>$t{route}</EncounterNote></template> -->");
            Map<String, String> echo = service.get(loggedInInfo, 5).values();
            assertThat(echo).containsEntry("route", "IV");
            try (var writer = org.mockito.Mockito.mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
                assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, echo, CONTEXT))
                        .isInstanceOf(EFormInstanceException.class)
                        .extracting(e -> ((EFormInstanceException) e).getReason()).isEqualTo(Reason.AMBIGUOUS_CHECKBOXES);
                writer.verify(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(),
                        nullable(String.class), anyString()), never());
            }
            assertThat(source.isCurrent()).isTrue();
            verifyNoInteractions(eformDataManager);
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        void shouldPreserveCheckedIdentity_whenTheTemplateReordersBoxes() {
            String first = "<input type='checkbox' name='consent' id='first'>";
            String second = "<input type='checkbox' name='consent' id='second'>";
            EForm template = template(true, null);
            template.setFormHtml("<form>" + second + first + "</form>");
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData previous = instance(5, true);
            previous.setFormData("<form>" + first.replace(">", " checked>") + second + "</form>");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(previous);
            EFormValue stored = new EFormValue();
            stored.setVarName("consent");
            stored.setVarValue("on");
            EFormValue missing = new EFormValue();
            missing.setVarName("retired");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored, missing));

            EFormData revised = service.revise(loggedInInfo, 5, null, Map.of("consent", "on"), CONTEXT);
            assertThat(Jsoup.parse(revised.getFormData()).select("input[checked]"))
                    .extracting(org.jsoup.nodes.Element::id).containsExactly("first");
            assertThat(persistedValues()).extracting(EFormValue::getVarName).doesNotContain("retired");
        }

        @Test
        @DisplayName("should refuse carrying duplicate-value checkboxes when the previous HTML cannot disambiguate them")
        void shouldRefuse_whenCarriedDuplicateValueCheckboxesCannotBeDisambiguated() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "</form></body></html>";
            String previousHtml = "<html><body><form>"
                    + "<input type=\"checkbox\" name=\"consent\">"
                    + "<input type=\"checkbox\" name=\"consent\" checked=\"checked\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> {
                EFormData data = instance(5, true);
                data.setFormData(previousHtml);
                return data;
            });
            EFormValue stored = new EFormValue();
            stored.setVarName("consent");
            stored.setVarValue("on");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            Map<String, String> values = Map.of("consent", "on");
            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, null, values, CONTEXT))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.AMBIGUOUS_CHECKBOXES);
        }

        @Test
        @DisplayName("should restore template default when a checkbox group whose stored choice still exists is omitted")
        void shouldRestoreTemplateDefault_whenCheckboxGroupOmittedFromRevision() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"text\" name=\"bp\" value=\"\">"
                    + "<input type=\"checkbox\" name=\"symptoms\" value=\"cough\">"
                    + "<input type=\"checkbox\" name=\"symptoms\" value=\"fever\">"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.lockForAttachmentSync(5)).thenAnswer(call -> instance(5, true));
            EFormValue stored = new EFormValue();
            stored.setVarName("symptoms");
            stored.setVarValue("fever");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(stored));

            EFormData revision = service.revise(loggedInInfo, 5, null, Map.of("bp", "120/80"), CONTEXT);

            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=symptoms][checked]")).isEmpty();
            assertThat(persistedValues()).extracting(EFormValue::getVarName, EFormValue::getVarValue)
                    .containsExactly(org.assertj.core.groups.Tuple.tuple("bp", "120/80"));
        }

    }

    @Nested
    @DisplayName("delete")
    class Delete {

        @Test
        @DisplayName("should retire the row with write access alone, as the browser delete does")
        void shouldRetireRow_withWriteAccessAlone() {
            // Deny by default, then grant _eform w (and the r and u it implies), globally and for
            // the patient. _eform d stays denied, so any extra requirement fails this test.
            when(securityInfoManager.hasPrivilege(any(), anyString(), anyString(), nullable(String.class)))
                    .thenReturn(false);
            for (String implied : List.of(SecurityInfoManager.WRITE, SecurityInfoManager.UPDATE, SecurityInfoManager.READ)) {
                when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(implied), isNull())).thenReturn(true);
                when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(implied), eq(String.valueOf(DEMOGRAPHIC_NO))))
                        .thenReturn(true);
            }
            EFormData data = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);

            service.delete(loggedInInfo, 5);

            assertThat(data.isCurrent()).isFalse();
            verify(eFormDataDao).merge(data);
        }

        @Test
        @DisplayName("should refuse when the instance was already retired")
        void shouldRefuse_whenAlreadyRetired() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, false));

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.RETIRED);
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should refuse when the caller may not write this patient's eForms")
        void shouldRefuse_whenPatientScopedWriteDenied() {
            EFormData data = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            denyPatientScoped(SecurityInfoManager.WRITE);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            assertThat(data.isCurrent()).isTrue();
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should report not found when no instance has the id")
        void shouldReportNotFound_whenInstanceMissing() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(null);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.NOT_FOUND);
        }

        @Test
        @DisplayName("should refuse when the instance is role restricted and the caller lacks the role object")
        void shouldRefuse_whenInstanceRoleTypeDenied() {
            EFormData data = instance(5, true);
            data.setRoleType("doctor");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            assertThat(data.isCurrent()).isTrue();
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should refuse before locking the row when the caller has no eForm write right")
        void shouldRefuseBeforeLocking_whenGlobalWriteDenied() {
            when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.WRITE), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5)).isInstanceOf(SecurityException.class);
            verify(eFormDataDao, never()).lockForAttachmentSync(anyInt());
        }

        @Test
        @DisplayName("should audit the deletion against the patient in the service transaction")
        void shouldAuditDeletion_againstPatient() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, true));

            service.delete(loggedInInfo, 5);

            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.DELETE, EFormInstanceService.AUDIT_CONTENT,
                    "5", String.valueOf(DEMOGRAPHIC_NO), null));
        }

        @Test
        @DisplayName("should refuse as an instance-level denial when the patient record is restricted")
        void shouldRefuseAsInstanceDenial_whenPatientRecordRestricted() {
            EFormData data = instance(5, true);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            assertThat(data.isCurrent()).isTrue();
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should refuse as an instance-level denial, not a 409, when a retired row's patient is closed to the caller")
        void shouldRefuseAsInstanceDenial_whenRetiredRowDenied() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, false));
            denyPatientScoped(SecurityInfoManager.WRITE);

            assertThatThrownBy(() -> service.delete(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormDataDao, never()).merge(any());
        }

        @Test
        @DisplayName("should allow deleting a patient-independent form when demographicId is zero")
        void shouldAllowPatientIndependentDelete_whenDemographicIdIsZero() {
            EFormData independent = instance(5, true);
            independent.setPatientIndependent(true);
            independent.setDemographicId(0);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(independent);
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(0))).thenReturn(false);

            service.delete(loggedInInfo, 5);

            assertThat(independent.isCurrent()).isFalse();
            verify(eFormDataDao).merge(independent);
            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.DELETE,
                    EFormInstanceService.AUDIT_CONTENT, "5", null, null));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = 0)
        @DisplayName("should audit null demographicNo when reading a patient-independent form with null or zero demographicId")
        void shouldAuditNullDemographicNo_whenReadingPatientIndependentForm(Integer demographicId) {
            EFormData independent = instance(5, true);
            independent.setPatientIndependent(true);
            independent.setDemographicId(demographicId);
            when(eFormDataDao.find(5)).thenReturn(independent);

            service.get(loggedInInfo, 5);

            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.READ,
                    EFormInstanceService.AUDIT_CONTENT, "5", null, null));
        }

        @ParameterizedTest
        @NullSource
        @ValueSource(ints = 0)
        @DisplayName("should refuse revising a patient-independent form whose demographicId is null or zero")
        void shouldRefuseRevision_whenPatientIndependentFormHasNoPositiveDemographicId(Integer demographicId) {
            EFormData independent = instance(5, true);
            independent.setPatientIndependent(true);
            independent.setDemographicId(demographicId);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(independent);

            assertThatThrownBy(() -> service.revise(loggedInInfo, 5, "subject", Map.of(), "/carlos", Set.of()))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(ex -> ((EFormInstanceException) ex).getReason())
                    .isEqualTo(EFormInstanceException.Reason.CHART_REVISION_REQUIRED);
            verify(eFormDataDao, never()).merge(any());
        }
    }

    @Nested
    @DisplayName("restore")
    class Restore {

        @Test
        @DisplayName("should restore a soft-deleted instance and audit when authorized")
        void shouldRestoreDeletedInstance_whenAuthorized() {
            EFormData deleted = instance(5, false);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(deleted);
            when(eFormDataDao.restoreDeleted(5)).thenReturn(true);

            service.restore(loggedInInfo, 5);

            verify(eFormDataDao).lockPatientForRevision(5);
            verify(eFormDataDao).lockForAttachmentSync(5);
            verify(eFormDataDao).restoreDeleted(5);
            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.UPDATE,
                    EFormInstanceService.AUDIT_CONTENT, "5", String.valueOf(DEMOGRAPHIC_NO), "Restored eform data 5"));
        }

        @Test
        @DisplayName("should refuse restore before state checks when patient-scoped write is denied")
        void shouldRefuseRestore_whenPatientScopedWriteDenied() {
            EFormData deleted = instance(5, false);
            deleted.retireForRevision(99);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(deleted);
            denyPatientScoped(SecurityInfoManager.WRITE);

            assertThatThrownBy(() -> service.restore(loggedInInfo, 5))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormDataDao, never()).restoreDeleted(anyInt());
            logActionMock.verifyNoInteractions();
        }

        @Test
        @DisplayName("should refuse restore when patient record is restricted")
        void shouldRefuseRestore_whenPatientRecordRestricted() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, false));
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

            assertThatThrownBy(() -> service.restore(loggedInInfo, 5))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormDataDao, never()).restoreDeleted(anyInt());
        }

        @Test
        @DisplayName("should refuse restore when template role privilege is missing")
        void shouldRefuseRestore_whenRoleTypeDenied() {
            EFormData deleted = instance(5, false);
            deleted.setRoleType("doctor");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(deleted);
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.restore(loggedInInfo, 5))
                    .isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormDataDao, never()).restoreDeleted(anyInt());
        }

        @Test
        @DisplayName("should report not found when instance does not exist")
        void shouldReportNotFound_whenRestoreInstanceMissing() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(null);

            assertThatThrownBy(() -> service.restore(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.NOT_FOUND);
            verify(eFormDataDao, never()).restoreDeleted(anyInt());
        }

        @Test
        @DisplayName("should refuse with RETIRED when row cannot be restored")
        void shouldRefuseWithRetired_whenInstanceNotRestorable() {
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(instance(5, false));
            when(eFormDataDao.restoreDeleted(5)).thenReturn(false);

            assertThatThrownBy(() -> service.restore(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.RETIRED);
            logActionMock.verifyNoInteractions();
        }
    }

    @Nested
    @DisplayName("get")
    class Get {

        @Test
        @DisplayName("should return the row and its stored values when the caller may read them")
        void shouldReturnRowAndValues_whenReadAllowed() {
            EFormData data = instance(5, false);
            when(eFormDataDao.find(5)).thenReturn(data);
            EFormValue value = new EFormValue();
            value.setVarName("bp");
            value.setVarValue("120/80");
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of(value));

            EFormInstanceService.Instance instance = service.get(loggedInInfo, 5);

            assertThat(instance.data()).isSameAs(data);
            assertThat(instance.values()).containsExactly(Map.entry("bp", "120/80"));
        }

        @Test
        @DisplayName("should report a field cleared from its template default as an empty value")
        void shouldReportClearedDefault_asEmptyValue() {
            EFormData data = instance(5, true);
            data.setFormData(TEMPLATE_HTML
                    .replace("template default", "")
                    .replace(" checked>", ">"));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            EFormInstanceService.Instance instance = service.get(loggedInInfo, 5);

            // note and smoker were cleared; untouched still shows its default; bp has no default.
            assertThat(instance.values()).containsExactly(Map.entry("note", ""), Map.entry("smoker", ""));
        }

        @Test
        @DisplayName("should keep a select cleared to its empty placeholder when a read is sent back as a revision")
        void shouldKeepSelectPlaceholder_whenReadIsSentBackAsRevision() {
            String templateHtml = "<html><body><form><select name=\"dose\">"
                    + "<option value=\"\">Choose</option><option value=\"5\" selected>5 mg</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml
                    .replace("<option value=\"\">", "<option value=\"\" selected>")
                    .replace(" selected>5 mg", ">5 mg"));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            Map<String, String> read = service.get(loggedInInfo, 5).values();
            EFormData revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);

            assertThat(read).containsExactly(Map.entry("dose", ""));
            Document revised = Jsoup.parse(revision.getFormData());
            assertThat(revised.select("select[name=dose] option[selected]"))
                    .extracting(option -> option.attr("value"))
                    .containsExactly("");
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        @DisplayName("should refuse as an instance-level denial when the caller may not read this patient's eForms")
        void shouldRefuseAsInstanceDenial_whenPatientScopedReadDenied() {
            when(eFormDataDao.find(5)).thenReturn(instance(5, true));
            denyPatientScoped(SecurityInfoManager.READ);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceService.InstanceAccessDeniedException.class);
        }

        @Test
        @DisplayName("should refuse without reading values when the caller may not read this patient's eForms")
        void shouldRefuseWithoutReadingValues_whenPatientScopedReadDenied() {
            when(eFormDataDao.find(5)).thenReturn(instance(5, true));
            denyPatientScoped(SecurityInfoManager.READ);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormValueDao, never()).findByFormDataId(5);
        }

        @Test
        @DisplayName("should refuse before any lookup when the caller has no eForm read right")
        void shouldRefuseBeforeLookup_whenGlobalReadDenied() {
            when(securityInfoManager.hasPrivilege(any(), eq("_eform"), eq(SecurityInfoManager.READ), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5)).isInstanceOf(SecurityException.class);
            verify(eFormDataDao, never()).find(any());
        }

        @Test
        @DisplayName("should report not found when no instance has the id")
        void shouldReportNotFound_whenInstanceMissing() {
            when(eFormDataDao.find(5)).thenReturn(null);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5))
                    .isInstanceOf(EFormInstanceException.class)
                    .extracting(e -> ((EFormInstanceException) e).getReason())
                    .isEqualTo(Reason.NOT_FOUND);
            verify(eFormValueDao, never()).findByFormDataId(anyInt());
        }

        @Test
        @DisplayName("should refuse without reading values when the instance is role restricted and the caller lacks the role object")
        void shouldRefuseWithoutReadingValues_whenInstanceRoleTypeDenied() {
            EFormData data = instance(5, true);
            data.setRoleType("doctor");
            when(eFormDataDao.find(5)).thenReturn(data);
            when(securityInfoManager.hasPrivilege(any(), eq("_eform.doctor"), anyString(), nullable(String.class)))
                    .thenReturn(false);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormValueDao, never()).findByFormDataId(anyInt());
        }

        @Test
        @DisplayName("should audit the read against the patient")
        void shouldAuditRead_againstPatient() {
            when(eFormDataDao.find(5)).thenReturn(instance(5, true));

            service.get(loggedInInfo, 5);

            // In its own transaction: the read's transaction is read-only (see EFormInstanceService.get).
            logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, LogConst.READ,
                    EFormInstanceService.AUDIT_CONTENT, "5", String.valueOf(DEMOGRAPHIC_NO), null));
            logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), eq(LogConst.READ), anyString(),
                    anyString(), anyString(), any()), never());
        }

        @Test
        @DisplayName("should refuse as an instance-level denial without reading values when the patient record is restricted")
        void shouldRefuseAsInstanceDenial_whenPatientRecordRestricted() {
            when(eFormDataDao.find(5)).thenReturn(instance(5, true));
            when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

            assertThatThrownBy(() -> service.get(loggedInInfo, 5)).isInstanceOf(InstanceAccessDeniedException.class);
            verify(eFormValueDao, never()).findByFormDataId(anyInt());
        }

        @Test
        @DisplayName("should keep a checked blank-valued radio choice when a read is sent back as a revision")
        void shouldKeepBlankRadioChoice_whenReadIsSentBackAsRevision() {
            String templateHtml = "<html><body><form>"
                    + "<input type=\"radio\" name=\"side\" value=\"\">"
                    + "<input type=\"radio\" name=\"side\" value=\"L\">"
                    + "<input type=\"radio\" name=\"side\" value=\"R\" checked>"
                    + "</form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml.replace("value=\"\">", "value=\"\" checked>").replace(" checked></form>", "></form>"));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            Map<String, String> read = service.get(loggedInInfo, 5).values();
            EFormData revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);

            assertThat(read).containsExactly(Map.entry("side", ""));
            assertThat(Jsoup.parse(revision.getFormData()).select("input[name=side][checked]"))
                    .extracting(radio -> radio.attr("value")).containsExactly("");
        }

        @Test
        @DisplayName("should keep an implicit first-option single select cleared to empty when read is revised")
        void shouldKeepImplicitSelectCleared_whenReadIsSentBackAsRevision() {
            String templateHtml = "<html><body><form><select name=\"status\">"
                    + "<option>Normal</option><option value=\"\">Not assessed</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml.replace("value=\"\">", "value=\"\" selected>"));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            Map<String, String> read = service.get(loggedInInfo, 5).values();
            EFormData revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);

            assertThat(read).containsExactly(Map.entry("status", ""));
            assertThat(Jsoup.parse(revision.getFormData()).select("select[name=status] option[selected]"))
                    .extracting(option -> option.attr("value"))
                    .containsExactly("");
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        @DisplayName("should skip disabled leading options and disabled optgroups when checking implicit select default")
        void shouldSkipDisabledLeadingOptions_whenDetectingClearedImplicitSelect() {
            String templateHtml = "<html><body><form><select name=\"status\">"
                    + "<option value=\"\" disabled>Choose</option>"
                    + "<optgroup label=\"Old\" disabled><option value=\"\">Legacy</option></optgroup>"
                    + "<option value=\"Normal\">Normal</option>"
                    + "<option value=\"\">Not assessed</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml.replace("<option value=\"\">Not assessed", "<option value=\"\" selected>Not assessed"));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            assertThat(service.get(loggedInInfo, 5).values()).containsExactly(Map.entry("status", ""));
        }

        @Test
        @DisplayName("should not report an untouched single select as cleared when its implicit leading option is empty")
        void shouldOmitEmptySelect_whenLeadingOptionIsAlreadyEmpty() {
            String templateHtml = "<html><body><form><select name=\"status\">"
                    + "<option value=\"\">Choose</option><option value=\"Normal\">Normal</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml);
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            assertThat(service.get(loggedInInfo, 5).values()).isEmpty();
        }

        @Test
        void shouldNotInventAClear_whenDisabledDropdownBecomesEnabled() {
            EForm template = template(true, null);
            template.setFormHtml("<form><select name=dose><option selected>5</option><option>10</option></select></form>");
            EFormData data = instance(5, true);
            data.setFormData(template.getFormHtml().replace("name=dose", "disabled name=dose"));
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            var read = service.get(loggedInInfo, 5).values();
            assertThat(read).doesNotContainKey("dose");
            var revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);
            assertThat(Jsoup.parse(revision.getFormData()).select("option[selected]").eachText()).containsExactly("5");
        }

        @Test
        void shouldKeepMultipleSelections_whenTheFirstSelectedChoiceIsBlank() {
            String options = "<select name=sites multiple><option value=''>None</option>"
                    + "<option value=b>B</option></select>";
            EForm template = template(true, null);
            template.setFormHtml("<form>" + options + "</form>");
            EFormData data = instance(5, true);
            data.setFormData(template.getFormHtml().replace("<option ", "<option selected "));
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            Map<String, String> read = service.get(loggedInInfo, 5).values();
            assertThat(read).containsEntry("sites", "");
            EFormData revised = service.revise(loggedInInfo, 5, null, read, CONTEXT);
            assertThat(Jsoup.parse(revised.getFormData()).select("option[selected]"))
                    .extracting(option -> option.attr("value")).containsExactly("", "b");
        }

        @Test
        void shouldNotReportAClear_whenTheSavedDropdownImplicitlySelectsTheFirstEnabledChoice() {
            EForm template = template(true, null);
            template.setFormHtml("<form><select name=dose><option disabled></option>"
                    + "<option selected>5</option><option>10</option></select></form>");
            EFormData data = instance(5, true);
            data.setFormData(template.getFormHtml().replace(" selected", ""));
            when(eFormDao.findById(FID)).thenReturn(template);
            when(eFormDataDao.find(5)).thenReturn(data);
            assertThat(service.get(loggedInInfo, 5).values()).doesNotContainKey("dose");
        }

        @Test
        @DisplayName("should retain browser input types and option text when a template uses legacy markup")
        void shouldUseBrowserValues_whenInputCaseAndOptionWhitespaceVary() {
            EForm template = template(true, " null ");
            template.setFormHtml("<form><input type=TEXT name=note><input type=Checkbox name=smoker>"
                    + "<select name=route><option>Other</option><option>A&nbsp;B</option></select></form>");
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData old = instance(5, true);
            old.setRoleType("null");
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(old);
            EFormData revision = service.revise(loggedInInfo, 5, null,
                    Map.of("note", "updated", "smoker", "on", "route", "A\u00a0B"), CONTEXT);
            Document rendered = Jsoup.parse(revision.getFormData());
            assertThat(rendered.selectFirst("[name=note]").val()).isEqualTo("updated");
            assertThat(rendered.selectFirst("[name=smoker]").hasAttr("checked")).isTrue();
            assertThat(rendered.selectFirst("option[selected]").wholeText()).isEqualTo("A\u00a0B");
            verify(securityInfoManager, never()).hasPrivilege(any(), eq("_eform.null"), anyString(), nullable(String.class));
        }

        @Test
        @DisplayName("should keep a cleared multiple select empty when a read is sent back as a revision")
        void shouldKeepClearedMultipleSelect_whenReadIsSentBackAsRevision() {
            String templateHtml = "<html><body><form><select name=\"sites\" multiple>"
                    + "<option value=\"a\" selected>A</option><option value=\"b\">B</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(templateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(templateHtml.replace(" selected", ""));
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            Map<String, String> read = service.get(loggedInInfo, 5).values();
            EFormData revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);

            assertThat(read).containsExactly(Map.entry("sites", ""));
            assertThat(Jsoup.parse(revision.getFormData()).select("select[name=sites] option[selected]")).isEmpty();
            assertThat(persistedValues()).isEmpty();
        }

        @Test
        @DisplayName("should not emit an empty clear for a single select whose current template removed its empty option")
        void shouldNotEmitEmptyClear_whenTemplateRemovedEmptyOptionFromSingleSelect() {
            String savedHtml = "<html><body><form><select name=\"status\">"
                    + "<option value=\"Normal\">Normal</option>"
                    + "<option value=\"\" selected>None</option>"
                    + "</select></form></body></html>";
            String currentTemplateHtml = "<html><body><form><select name=\"status\">"
                    + "<option value=\"Normal\">Normal</option>"
                    + "<option value=\"Abnormal\">Abnormal</option>"
                    + "</select></form></body></html>";
            EForm template = template(true, null);
            template.setFormHtml(currentTemplateHtml);
            when(eFormDao.findById(FID)).thenReturn(template);
            EFormData data = instance(5, true);
            data.setFormData(savedHtml);
            when(eFormDataDao.find(5)).thenReturn(data);
            when(eFormDataDao.lockForAttachmentSync(5)).thenReturn(data);
            when(eFormValueDao.findByFormDataId(5)).thenReturn(List.of());

            Map<String, String> read = service.get(loggedInInfo, 5).values();
            assertThat(read).doesNotContainKey("status");

            // Echoing GET back to PUT succeeds instead of failing with UNSUPPORTED_FIELD.
            EFormData revision = service.revise(loggedInInfo, 5, null, read, CONTEXT);
            assertThat(revision.getId()).isEqualTo(SAVED_FDID);
        }
    }

    @Test
    void shouldBindStrictSigner_whenCreatingInstance() {
        EForm template = template(true, null);
        template.setFormHtml("<input type='hidden' name='current_user_id'>");
        when(eFormDao.findById(FID)).thenReturn(template);
        assertThatThrownBy(() -> service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null,
                Map.of("current_user_id", "900003"), CONTEXT)).isInstanceOf(SecurityException.class);
        assertThat(savedForms).isEmpty();

        service.create(loggedInInfo, FID, DEMOGRAPHIC_NO, null, Map.of("current_user_id", "999998"), CONTEXT);
        assertThat(savedForms.getFirst().getStampSigner()).isEqualTo("999998");
    }
}
