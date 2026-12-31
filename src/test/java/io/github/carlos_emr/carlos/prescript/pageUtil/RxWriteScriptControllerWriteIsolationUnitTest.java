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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import org.junit.jupiter.params.provider.CsvSource;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDate;
import java.time.Month;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Per-patient write isolation for {@link RxWriteScriptController}'s legacy default path and
 * {@code updateLongTermStatus} (#3875): an {@code update*} action or a long-term toggle that names
 * no patient must not change the session's last-opened Rx patient, while a request that names
 * its patient, and the non-update re-render, keep working.
 *
 * @since 2026-09-24
 */
@DisplayName("RxWriteScriptController write isolation")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxWriteScriptControllerWriteIsolationUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 1001;

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private UserPropertyDAO mockUserPropertyDAO;
    @Mock
    private PartialDateDao mockPartialDateDao;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private RxManager mockRxManager;
    @Mock
    private PrescriptionSignatureStampService mockSignatureStampService;
    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxSessionBean bean;
    private RxPrescriptionData.Prescription stagedCard;
    private RxWriteScriptController action;
    private final RxScriptForm form = new RxScriptForm();
    @Mock
    private RxSubmissionReceiptService receipts;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        org.mockito.Mockito.when(receipts.start(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class, receipts);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(UserPropertyDAO.class, mockUserPropertyDAO);
        registerMock(PartialDateDao.class, mockPartialDateDao);
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(RxManager.class, mockRxManager);
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, new NoDatabaseTransactions());
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        // The patient is open in Rx and is the session's active (fallback) patient.
        bean = new RxSessionBean();
        bean.setDemographicNo(DEMOGRAPHIC_NO);
        bean.setProviderNo("999998");
        stagedCard = mock(RxPrescriptionData.Prescription.class);
        bean.getStashList().add(stagedCard);
        bean.setStashIndex(0);
        RxSessionBeanResolver.register(request.getSession(), bean);

        action = newController(RxWriteScriptController.class, mockSignatureStampService);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"9999", "malformed"})
    @DisplayName("saveDrug safely refuses a request whose patient bean cannot be resolved")
    void shouldSkipSave_whenPatientBeanCannotBeResolved(String patient) {
        request.setParameter("demographicNo", patient);

        action.saveDrug(request, response);

        assertThat(bean.getStash()).containsExactly(stagedCard);
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("AJAX save returns its persisted prescription ID without rereading a changed stash")
    void shouldReturnSavedPrescriptionId_whenPrintClientRequestsJson() throws Exception {
        bean.clearStash();
        bean.getStashList().add(draft(1, "first"));
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "First medication");
        submitDraftRevision("1");
        request.addHeader("Accept", "application/json");
        action = spy(action);
        doAnswer(invocation -> {
            // A stash-derived identity is deliberately different from the persistence result.
            bean.getStashItem(0).setScript_no("8002");
            return "9001";
        }).when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString())
                .get("scriptId").asText()).isEqualTo("9001");
        assertThat(request.getAttribute("scriptId")).isEqualTo("9001");
        verify(action).persistStash(request, mockLoggedInInfo, bean);
    }

    @Test
    @DisplayName("saving cards whose keys share a prefix preserves each medication name")
    void shouldMatchExactCardKey_whenDrugNameKeysSharePrefix() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = draft(1, "first");
        RxPrescriptionData.Prescription second = draft(12, "second");
        bean.getStashList().add(first);
        bean.getStashList().add(second);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "First medication");
        submitDraftRevision("1");
        request.setParameter("drugName_12", "Second medication");
        submitDraftRevision("12");
        action = spy(action);
        doReturn("9001").when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");

        assertThat(first.getBrandName()).isEqualTo("First medication");
        assertThat(second.getBrandName()).isEqualTo("Second medication");
        verify(action).persistStash(request, mockLoggedInInfo, bean);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "rxComment_,false", "comment_,false", "rxComment_,true", "comment_,true"
    })
    @DisplayName("Rx comments preserve clinical text and prefer the namespaced field in either order")
    void shouldSaveExactComment_whenNewOrLegacyFormIsSubmitted(String firstPrefix, boolean both) throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "comment draft");
        RxPrescriptionData.Prescription other = draft(12, "another draft");
        other.setComment("Keep the other card");
        bean.getStashList().add(card);
        bean.getStashList().add(other);
        String clinical = "Patient's wound <?> — ../../images/ecg.png";
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "Custom medication");
        submitDraftRevision("1");
        request.setParameter("drugName_12", "Second medication");
        submitDraftRevision("12");
        request.setParameter(firstPrefix + "1", firstPrefix.equals("rxComment_") || !both ? clinical : "Old comment");
        if (both) {
            request.setParameter((firstPrefix.equals("rxComment_") ? "comment_" : "rxComment_") + "1",
                    firstPrefix.equals("rxComment_") ? "Old comment" : clinical);
        }
        action = spy(action);
        doReturn("9001").when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");

        assertThat(card.getComment()).isEqualTo(clinical);
        assertThat(other.getComment()).isEqualTo("Keep the other card");
        verify(action).persistStash(request, mockLoggedInInfo, bean);
    }

    @Test
    @DisplayName("an intentionally cleared namespaced Rx comment overrides the old field")
    void shouldClearComment_whenNamespacedValueIsEmpty() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "comment draft");
        card.setComment("Before editing");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "Custom medication");
        submitDraftRevision("1");
        request.setParameter("rxComment_1", "");
        request.setParameter("comment_1", "Old comment");
        action = spy(action);
        doReturn("9001").when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");

        assertThat(card.getComment()).isEmpty();
        verify(action).persistStash(request, mockLoggedInInfo, bean);
    }

    @Test
    @DisplayName("concurrent close cannot shift a saved card's index onto another medication")
    void shouldSaveSubmittedCards_whenAnotherWindowClosesCardDuringSave() throws Exception {
        try (ConcurrentRxStashClose concurrentBean = new ConcurrentRxStashClose(111111)) {
            concurrentBean.setDemographicNo(DEMOGRAPHIC_NO);
            concurrentBean.setProviderNo("999998");
            RxPrescriptionData.Prescription first = draft(111111, "closed");
            RxPrescriptionData.Prescription second = draft(222222, "second");
            RxPrescriptionData.Prescription third = draft(333333, "third");
            concurrentBean.getStashList().add(first);
            concurrentBean.getStashList().add(second);
            concurrentBean.getStashList().add(third);
            RxSessionBeanResolver.register(request.getSession(), concurrentBean);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("drugName_111111", "First medication");
        submitDraftRevision("111111");
            request.setParameter("drugName_222222", "Second medication");
        submitDraftRevision("222222");
            request.setParameter("drugName_333333", "Third medication");
        submitDraftRevision("333333");
            action = spy(action);
            doAnswer(invocation -> {
                assertThat(concurrentBean.getStash()).containsExactly(first, second, third);
                assertThat(second.getBrandName()).isEqualTo("Second medication");
                assertThat(third.getBrandName()).isEqualTo("Third medication");
                return "9001";
            }).when(action).persistStash(request, mockLoggedInInfo, concurrentBean);

            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");
            concurrentBean.awaitCompletion();

            assertThat(concurrentBean.getStash()).containsExactly(second, third);
            verify(action).persistStash(request, mockLoggedInInfo, concurrentBean);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"draft", "customNote", "persisted"})
    @DisplayName("a stale form cannot remove or save a card staged in another window")
    void shouldPreserveAllState_whenSaveOmitsCurrentCard(String cardType) throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = draft(1, "original first");
        RxPrescriptionData.Prescription unseen = new RxPrescriptionData.Prescription(
                "persisted".equals(cardType) ? 9001 : 0, "999998", DEMOGRAPHIC_NO);
        unseen.setRandomId(2);
        unseen.setBrandName("unseen second");
        unseen.setCustomNote("customNote".equals(cardType));
        unseen.setDrugReferenceId(55);
        bean.getStashList().add(first);
        bean.getStashList().add(unseen);
        bean.setStashIndex(1);
        bean.addReRxDrugIdList("55");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "submitted change");
        submitDraftRevision("1");
        request.setParameter("instructions_1", "submitted new instruction");
        RxSessionBean otherPatient = new RxSessionBean();
        otherPatient.setDemographicNo(2002);
        RxPrescriptionData.Prescription otherDraft = draft(3, "other patient");
        otherPatient.getStashList().add(otherDraft);
        RxSessionBeanResolver.register(request.getSession(), otherPatient);
        RxSessionBean reprint = new RxSessionBean();
        reprint.setDemographicNo(DEMOGRAPHIC_NO);
        RxReprintWorkspace.Entry previous = RxReprintWorkspace.store(request.getSession(), reprint, "saved note");
        action = spy(action);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentType()).isEqualTo("application/json");
        assertThat(response.getContentAsString()).isEqualTo("{\"error\":\"STALE_RX_STASH\"}");
        assertThat(bean.getStashList()).containsExactly(first, unseen);
        assertThat(first.getBrandName()).isEqualTo("original first");
        assertThat(first.getSpecial()).isEqualTo("Take daily");
        assertThat(unseen.getBrandName()).isEqualTo("unseen second");
        assertThat(bean.getStashIndex()).isEqualTo(1);
        assertThat(bean.getReRxDrugIdList()).containsExactly("55");
        assertThat(otherPatient.getStashList()).containsExactly(otherDraft);
        assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO)).isSameAs(previous);
        verify(action, never()).persistStash(any(), any(), any());
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"saveOnly", "saveAndPrint", "revisionOnly", "legacy"})
    void shouldRejectEntireSave_whenAnotherWindowRemovedARenderedCard(String mode) throws Exception {
        bean.clearStash();
        var retained = draft(1, "first");
        var removed = draft(2, "second");
        bean.getStashList().add(retained);
        bean.getStashList().add(removed);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.addHeader("Accept", "application/json");
        request.setParameter("drugName_1", "first edited");
        if (!"revisionOnly".equals(mode)) request.setParameter("drugName_2", "second");
        submitDraftRevision("1");
        submitDraftRevision("2");
        if ("saveOnly".equals(mode)) request.setParameter("clearSaved", "true");

        // A close in a second window does not change the surviving card's revision.
        bean.removeStashItem(1);
        action = spy(action);
        doReturn("9001").when(action).persistStash(request, mockLoggedInInfo, bean);
        if ("legacy".equals(mode)) {
            assertThat(
                    newController(RxStashSaveService.class).validateRenderedStash(request, response, bean, false)).isFalse();
        } else {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
        assertThat(bean.getStashList()).containsExactly(retained);
        assertThat(retained.getBrandName()).isEqualTo("first");
        verify(action, never()).persistStash(any(), any(), any());
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
    }

    @Test
    @DisplayName("an acknowledged close is compatible with saving every remaining card")
    void shouldSaveRemainingCards_whenClosedCardWasAlreadyRemoved() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription closed = draft(1, "closed");
        RxPrescriptionData.Prescription remaining = draft(2, "remaining");
        bean.getStashList().add(closed);
        bean.getStashList().add(remaining);
        bean.removeStashItem(0);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        // A stale extra field cannot bring the acknowledged-close card back.
        request.setParameter("drugName_1", "closed stale form card");
        submitDraftRevision("1");
        request.setParameter("drugName_0002", "current remaining");
        submitDraftRevision("0002");
        action = spy(action);
        doReturn("9001").when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");

        assertThat(bean.getStashList()).containsExactly(remaining);
        assertThat(remaining.getBrandName()).isEqualTo("current remaining");
        verify(action).persistStash(request, mockLoggedInInfo, bean);
    }

    @Test
    @DisplayName("unticking a ReRx source removes every staged copy of that source")
    void shouldRemoveEverySourceCard_whenReRxUnchecked() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = draft(1, "first");
        RxPrescriptionData.Prescription second = draft(2, "second");
        RxPrescriptionData.Prescription other = draft(3, "other");
        first.setDrugReferenceId(55);
        second.setDrugReferenceId(55);
        other.setDrugReferenceId(66);
        bean.getStashList().add(first);
        bean.getStashList().add(second);
        bean.getStashList().add(other);
        bean.setStashIndex(2);
        bean.addReRxDrugIdList("55");
        bean.addReRxDrugIdList("66");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("action", "removeFromReRxDrugIdList");
        request.setParameter("reRxDrugId", "55");

        action.updateReRxDrug(request, response);

        assertThat(bean.getStash()).containsExactly(other);
        assertThat(bean.getCurrentStashItem()).isSameAs(other);
        assertThat(bean.getReRxDrugIdList()).containsExactly("66");
    }

    @Test
    void shouldKeepANamedProductWhenABlankSaveOrStaleCustomRenameArrives() throws Exception {
        var card = draft(1, "Recorded brand");
        card.setGCN_SEQNO("0");
        card.setMedicationComponents("[{\"name\":\"recorded ingredient\"}]");
        bean.clearStash();
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "  ");
        submitDraftRevision("1");
        String displayedRevision = card.getDraftRevision();
        long displayedSequence = card.getCalculationSequence();
        action = spy(action);
        action.updateSaveAllDrugs(request, response);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(action, never()).persistStash(any(), any(), any());
        response.reset();
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", displayedRevision + "-older");
        request.setParameter("calculationAck", Long.toString(displayedSequence));
        request.setParameter("customName", "other product");
        action.saveCustomName(request, response);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(card.getBrandName()).isEqualTo("Recorded brand");
        assertThat(card.getMedicationComponents()).contains("recorded ingredient");
    }

    @Test
    @DisplayName("a concurrent close cannot make a custom-name edit overwrite another card")
    void shouldEditOnlyNamedCard_whenPrecedingCardCloses() throws Exception {
        try (ConcurrentRxStashClose concurrentBean = new ConcurrentRxStashClose(1)) {
            concurrentBean.setDemographicNo(DEMOGRAPHIC_NO);
            RxPrescriptionData.Prescription first = draft(1, "first");
            RxPrescriptionData.Prescription edited = draft(2, "second");
            edited.setBrandName(null);
            edited.setCustomName("second");
            edited.setMedicationComponents("[{\"name\":\"old ingredient\"}]");
            RxPrescriptionData.Prescription other = draft(3, "third");
            concurrentBean.getStashList().addAll(java.util.List.of(first, edited, other));
            RxSessionBeanResolver.register(request.getSession(), concurrentBean);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("randomId", "2");
            request.setParameter("draftRevision", edited.getDraftRevision());
            request.setParameter("calculationAck", String.valueOf(edited.getCalculationSequence()));
            request.setParameter("customName", "Updated medication");

            action.saveCustomName(request, response);
            concurrentBean.awaitCompletion();

            assertThat(concurrentBean.getStash()).containsExactly(edited, other);
            assertThat(edited.getCustomName()).isEqualTo("Updated medication");
            assertThat(edited.getMedicationComponents()).isNull();
            assertThat(other.getBrandName()).isEqualTo("third");
        }
    }

    @Test
    @DisplayName("Save And Print keeps the selected medication until its update and save finish")
    void shouldSaveSelectedCard_whenAnotherWindowClosesIt() throws Exception {
        try (ConcurrentRxStashClose concurrentBean = new ConcurrentRxStashClose(2)) {
            concurrentBean.setDemographicNo(DEMOGRAPHIC_NO);
            RxPrescriptionData.Prescription first = draft(1, "first");
            RxPrescriptionData.Prescription selected = draft(2, "selected");
            RxPrescriptionData.Prescription other = draft(3, "third");
            concurrentBean.getStashList().addAll(java.util.List.of(first, selected, other));
            concurrentBean.setStashIndex(1);
            RxSessionBeanResolver.register(request.getSession(), concurrentBean);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            request.setParameter("randomId", "2");
            request.setParameter("draftRevision", selected.getDraftRevision());
            request.setParameter("draftRevision_1", first.getDraftRevision());
            request.setParameter("draftRevision_2", selected.getDraftRevision());
            request.setParameter("draftRevision_3", other.getDraftRevision());
            action.setAction("updateAndPrint");
            form.setRxDate("2026-09-28");
            form.setGCN_SEQNO("0");
            form.setCustomName("Updated medication");
            form.setSpecial("take one tablet daily");
            form.setUnit("tab");
            form.setDosage("1");
            action = spy(action);
            doAnswer(invocation -> {
                assertThat(concurrentBean.getStash()).containsExactly(first, selected, other);
                assertThat(selected.getCustomName()).isEqualTo("Updated medication");
                return "9001";
            }).when(action).persistStash(request, mockLoggedInInfo, concurrentBean);

            assertThat(action.execute(request, response, form)).isEqualTo("viewScript");
            concurrentBean.awaitCompletion();

            assertThat(concurrentBean.getStash()).containsExactly(first, other);
            verify(action).persistStash(request, mockLoggedInInfo, concurrentBean);
        }
    }

    @Test
    @DisplayName("a last-card close before persistence creates no empty script or archival")
    void shouldSkipPersistence_whenLastCardClosesAfterSavePrecheck() throws Exception {
        try (ConcurrentRxStashClose concurrentBean = new ConcurrentRxStashClose(1);
             var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            concurrentBean.setDemographicNo(DEMOGRAPHIC_NO);
            concurrentBean.getStashList().add(draft(1, "first"));
            concurrentBean.addReRxDrugIdList("55");
            RxSessionBeanResolver.register(request.getSession(), concurrentBean);
            request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
            concurrentBean.armSizeCheck();

            action.saveDrug(request, response);
            concurrentBean.awaitCompletion();

            assertThat(data.constructed()).isEmpty();
            assertThat(concurrentBean.getReRxDrugIdList()).containsExactly("55");
            verifyNoInteractions(mockRxManager);
        }
    }

    @Test
    @DisplayName("saving clears only the reprint that existed before the save")
    void shouldPreserveNewReprint_whenOpenedDuringSave() throws Exception {
        bean.clearStash();
        bean.getStashList().add(draft(1, "first"));
        RxSessionBean prior = new RxSessionBean();
        prior.setDemographicNo(DEMOGRAPHIC_NO);
        RxSessionBean newer = new RxSessionBean();
        newer.setDemographicNo(DEMOGRAPHIC_NO);
        RxReprintWorkspace.store(request.getSession(), prior, "previous");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "First medication");
        submitDraftRevision("1");
        action = spy(action);
        doAnswer(invocation -> {
            RxReprintWorkspace.store(request.getSession(), newer, "newer");
            return "9001";
        }).when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");

        assertThat(RxReprintWorkspace.find(request.getSession(), DEMOGRAPHIC_NO).bean()).isSameAs(newer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"elementId", "propertyValue"})
    @DisplayName("a missing property edit parameter returns 400 before touching the card")
    void shouldRejectPropertyEdit_whenParameterIsMissing(String missing) throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("elementId", "method_1");
        request.setParameter("propertyValue", "oral");
        request.removeParameter(missing);

        assertThat(action.updateProperty(request, response)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(stagedCard);
    }

    private static RxPrescriptionData.Prescription draft(int key, String name) {
        RxPrescriptionData.Prescription card = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        card.setRandomId(key);
        card.setBrandName(name);
        card.setSpecial("Take daily");
        card.setQuantity("30");
        return card;
    }

    @ParameterizedTest
    @ValueSource(strings = {"updateProperty", "updateDrug", "updateReRxDrug"})
    void shouldRejectRetiredEditorBeforeDispatch_whenAnOperationIsAlsoNamed(String operation) throws Exception {
        var card = draft(1, "First medication");
        bean.clearStash();
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("action", "updateAndPrint");
        request.setParameter("parameterValue", operation);
        request.setParameter("elementId", "method_1");
        request.setParameter("propertyValue", "Changed");
        request.setParameter("draftRevision", card.getDraftRevision());
        request.setParameter("calculationAck", "0");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("NOT saved");
        assertThat(card.getMethod()).isNotEqualTo("Changed");
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "SAVED,true,already saved. Review", "SAVED,false,An earlier version", "PENDING,false,unresolved save"
    })
    void shouldReconcileRetiredSave_whenAnEarlierReceiptExists(String outcome, boolean exact, String message) throws Exception {
        String revision = java.util.UUID.randomUUID().toString();
        String token = RxSubmissionReceiptService.fingerprint(java.util.Map.of("1", revision));
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("action", "updateAndPrint");
        request.setParameter("draftRevision_1", revision);
        var pending = draft(1, "Unacknowledged");
        pending.setPendingSubmission(token);
        var other = draft(2, "Another submission");
        other.setPendingSubmission("other-token");
        bean.getStashList().add(pending);
        bean.getStashList().add(other);
        var receipt = new RxSubmissionReceiptService.Receipt(17, outcome);
        when(receipts.find("999998", DEMOGRAPHIC_NO, token)).thenReturn(receipt);
        when(receipts.storedContent(eq("999998"), eq(DEMOGRAPHIC_NO), eq(receipt), anyString())).thenReturn(exact);

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains(message);
        if ("SAVED".equals(outcome)) {
            assertThat(bean.getStash()).containsExactly(stagedCard, other);
            verify(stagedCard, org.mockito.Mockito.only()).getPendingSubmission();
        } else {
            assertThat(bean.getStash()).containsExactly(stagedCard, pending, other);
            verifyNoInteractions(stagedCard);
        }
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldReportUnknownOutcome_whenRetiredSaveLacksPatientOrRevision(boolean withPatient) throws Exception {
        request.setParameter("action", "updateAndPrint");
        if (withPatient) request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        else request.setParameter("draftRevision_1", java.util.UUID.randomUUID().toString());
        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("could not confirm");
        if (withPatient) assertThat(response.getContentAsString()).contains("/rx/choosePatient?demographicNo=" + DEMOGRAPHIC_NO);
        else assertThat(response.getContentAsString()).doesNotContain("href=");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService, receipts);
    }

    @Test
    void shouldRejectRetiredEditorSelector_whenMixedWithCardAction() throws Exception {
        request.setParameter("parameterValue", "updateDrug");
        request.setParameter("action", "updateQty", "updateAndPrint");
        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("NOT saved");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRejectRetiredEditorBeforeRecovery_whenMethodIsNotPost(String method) throws Exception {
        request.setMethod(method);
        request.setParameter("action", "update");
        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
    }

    /** An empty answer would look like a change that was made. */
    @Test
    void shouldRefuseTheRequest_forAnUnknownOperation() throws Exception {
        request.setParameter("parameterValue", "FAKE");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(stagedCard);
    }

    @ParameterizedTest
    @ValueSource(strings = {"updateQty", "parseInstructions"})
    void shouldDispatchCalculations_forCurrentCardActions(String operation) throws Exception {
        request.setParameter("parameterValue", "updateDrug");
        request.setParameter("action", operation);
        action = spy(action);
        doReturn(null).when(action).updateDrug(any(), any());

        assertThat(action.execute(request, response, form)).isNull();
        verify(action).updateDrug(any(), any());
    }

    @ParameterizedTest(name = "action={0}")
    @ValueSource(strings = {"update", "updateAddAnother", "updateAndPrint"})
    @DisplayName("should not rewrite the staged item when an update names no patient")
    void shouldKeepStagedItem_whenUpdateNamesNoPatient(String updateAction) throws Exception {
        action.setAction(updateAction);

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashItem(0)).isSameAs(stagedCard);
        verifyNoInteractions(stagedCard);
        verifyNoInteractions(mockSignatureStampService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "updateAddAnother", "updateAndPrint"})
    void shouldRejectLegacyUpdate_whenNamedWorkspaceIsMissing(String updateAction) throws Exception {
        action.setAction(updateAction);
        request.setParameter("demographicNo", "9999");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRedirectRender_whenNamedWorkspaceIsMissing() throws Exception {
        action.setAction("refresh");
        request.setParameter("demographicNo", "9999");

        assertThat(action.execute(request, response, form)).isNull();

        assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
    }

    @Test
    @DisplayName("should rewrite the named patient's staged item")
    void shouldRewriteStagedItem_whenUpdateNamesPatient() throws Exception {
        stagedCard = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        stagedCard.setRandomId(1L);
        bean.getStashList().set(0, stagedCard);
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", stagedCard.getDraftRevision());
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        action.setAction("update");
        form.setGCN_SEQNO("0");
        form.setCustomName("Custom drug");
        form.setRxDate("2026-09-24");
        form.setWrittenDate("2026-09-24");
        form.setSpecial("take one tablet daily");
        form.setUnit("tab");
        form.setDosage("1");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo("refresh");
        assertThat(stagedCard.getCustomName()).isEqualTo("Custom drug");
        assertThat(stagedCard.getSpecial()).isEqualTo("take one tablet daily");
    }

    @Test
    @DisplayName("should refuse an update when no staged item is selected instead of failing")
    void shouldRefuseUpdate_whenCursorSelectsNothing() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        bean.setStashIndex(-1);
        action.setAction("update");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(stagedCard, mockSignatureStampService);
    }

    @Test
    @DisplayName("should skip a malformed card key in a save instead of failing")
    void shouldSkipMalformedCardKey_whenSaving() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        request.setParameter("drugName_abc", "MALFORMED");
        submitDraftRevision("abc");

        String result = action.execute(request, response, form);

        // Only a malformed key: nothing names a staged card, so it is an empty save (400).
        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(bean.getStashList()).containsExactly(stagedCard);
    }

    @Test
    @DisplayName("should refuse a render that does not name its patient")
    void shouldRefuseRefresh_whenNonUpdateActionNamesNoPatient() throws Exception {
        action.setAction("refresh");

        String result = action.execute(request, response, form);

        assertThat(result).isNull();
        assertThat(response.getRedirectedUrl()).isEqualTo("error.html");
        verifyNoInteractions(stagedCard);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should reject a non-POST save before resolving or touching the stash")
    void shouldRejectSave_whenMethodIsNotPost(String httpMethod) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        request.setParameter("drugName_111111", "CARD");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0} action={1}")
    @org.junit.jupiter.params.provider.CsvSource({"GET,update", "GET,updateAndPrint", "HEAD,updateAddAnother"})
    @DisplayName("should reject a non-POST update before rewriting or saving the staged item")
    void shouldRejectUpdate_whenMethodIsNotPost(String httpMethod, String updateAction) throws Exception {
        request.setMethod(httpMethod);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        action.setAction(updateAction);
        form.setGCN_SEQNO("0");
        form.setCustomName("Custom drug");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0} {1}")
    @org.junit.jupiter.params.provider.CsvSource({
            "GET,updateLongTermStatus", "HEAD,updateLongTermStatus", "GET,saveCustomName", "GET,newCustomNote",
            "GET,newCustomDrug", "GET,normalDrugSetCustom", "GET,createNewRx", "GET,updateDrug",
            "GET,previewLegacyQuantity", "HEAD,previewLegacyQuantity",
            "GET,updateReRxDrug", "HEAD,updateReRxDrug",
            "GET,listPreviousInstructions", "HEAD,listPreviousInstructions",
            "GET,updateSpecialInstruction", "HEAD,updateProperty"})
    @DisplayName("should reject a non-POST stash or chart write dispatch before touching anything")
    void shouldRejectWriteDispatch_whenMethodIsNotPost(String httpMethod, String dispatch) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        request.setMethod(httpMethod);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("parameterValue", dispatch);
        request.setParameter("ltDrugId", "77");
        request.setParameter("isLongTerm", "true");
        request.setParameter("randomId", "111111");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should end Struts processing after writing the special-instruction JSON")
    void shouldReturnNone_afterWritingSpecialInstructionJson() throws Exception {
        // A named result forwarded prescribe.jsp over the JSON the autocomplete reads.
        request.setParameter("query", "take");
        // Dispatched before execute(): the read requires global _rx read (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(mockRxManager.getStoredInstructionsMatching("take")).thenReturn(java.util.Set.of("take one daily"));

        String result = action.searchSpecialInstructions(request, response);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(response.getContentAsString()).contains("take one daily");
    }

    @Test
    @DisplayName("should still allow a GET re-render that is not an update")
    void shouldAllowGet_whenNonUpdateRenderNamesPatient() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setMethod("GET");
        action.setAction("edit");

        assertThat(action.execute(request, response, form)).isEqualTo("refresh");
        verifyNoInteractions(stagedCard);
    }

    @Test
    @DisplayName("should refuse an empty save without pruning the staged medications")
    void shouldKeepStash_whenSaveSubmitsNoStagedMedication() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        RxPrescriptionData.Prescription second = mock(RxPrescriptionData.Prescription.class);
        bean.getStashList().add(second);

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(bean.getStashList()).containsExactly(stagedCard, second);
        for (Object card : java.util.List.of(stagedCard, second)) {
            assertThat(org.mockito.Mockito.mockingDetails(card).getInvocations())
                    .allSatisfy(invocation -> assertThat(invocation.getMethod().getName()).startsWith("get"));
        }
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should refuse a save whose cards are all stale without pruning the staged medications")
    void shouldKeepStash_whenSaveNamesOnlyStaleCards() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("parameterValue", "updateSaveAllDrugs");
        request.setParameter("drugName_999999", "STALE CARD");
        submitDraftRevision("999999");
        when(stagedCard.getRandomId()).thenReturn(111111L);

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        verifyNoInteractions(mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"updateReRxDrug", "saveCustomName", "newCustomNote", "newCustomDrug",
            "normalDrugSetCustom", "createNewRx", "updateDrug", "previewLegacyQuantity",
            "updateLongTermStatus", "updateSpecialInstruction", "updateProperty", "updateSaveAllDrugs"})
    @DisplayName("should return an AJAX failure when the named patient has no workspace")
    void shouldRejectAjaxMutation_whenPatientWorkspaceIsMissing(String method) throws Exception {
        request.setParameter("parameterValue", method);
        request.setParameter("demographicNo", "9999");
        request.setParameter("ltDrugId", "77");
        request.setParameter("action", "removeFromReRxDrugIdList");
        request.setParameter("reRxDrugId", "77");
        bean.addReRxDrugIdList("77");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        assertThat(bean.getReRxDrugIdList()).containsExactly("77");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"malformed", "9999"})
    @DisplayName("should reject renewal removal without falsely acknowledging an unresolved patient")
    void shouldRejectReRxRemoval_whenPatientCannotBeResolved(String patient) throws Exception {
        request.setParameter("parameterValue", "updateReRxDrug");
        if (patient != null) request.setParameter("demographicNo", patient);
        request.setParameter("action", "removeFromReRxDrugIdList");
        request.setParameter("reRxDrugId", "77");
        bean.addReRxDrugIdList("77");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(bean.getStashList()).containsExactly(stagedCard);
        assertThat(bean.getReRxDrugIdList()).containsExactly("77");
        verifyNoInteractions(stagedCard, mockRxManager, mockSignatureStampService);
    }

    @Test
    @DisplayName("should not change a drug's long-term status when the request names no patient")
    void shouldNotArchive_whenLongTermToggleNamesNoPatient() throws Exception {
        request.setParameter("parameterValue", "updateLongTermStatus");
        request.setParameter("ltDrugId", "77");
        request.setParameter("isLongTerm", "true");

        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getRedirectedUrl()).isNull();
        verifyNoInteractions(mockRxManager);
    }

    private void submitDraftRevision(String key) {
        RxSessionBean current = RxSessionBeanResolver.find(request.getSession(), DEMOGRAPHIC_NO);
        for (RxPrescriptionData.Prescription card : current.getStash()) {
            if (Long.toString(card.getRandomId()).equals(key.replaceFirst("^0+(?!$)", ""))) {
                request.setParameter("draftRevision_" + key, card.getDraftRevision());
            }
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL, TABLET", "TABLET, TABLET", "CAPSULE, CAPSULE"}, nullValues = "NULL")
    void shouldPreserveCatalogueIdentityAndForm_whenTheLegacyEditorReceivesSeveralForms(String storedForm, String expectedForm) throws Exception {
        bean.clearStash();
        var card = draft(1, null);
        card.setGenericName("Recorded generic");
        card.setUnit("tablet");
        card.setDrugForm(storedForm);
        card.setGCN_SEQNO("123");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        action.setAction("update");
        form.setRxDate("2026-09-28");
        form.setWrittenDate("2026-09-28");
        form.setBrandName("");
        form.setCustomName("");
        form.setGCN_SEQNO("123");
        form.setSpecial("Take as directed");
        form.setQuantity("30");
        try (var lookup = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.carlos.prescript.data.RxDrugData.class,
                (drugData, construction) -> when(drugData.getDrugForm("123")).thenReturn("TABLET,CAPSULE"))) {
            assertThat(action.execute(request, response, form)).isEqualTo("refresh");
            assertThat(lookup.constructed()).hasSize(1);
        }
        assertThat(card.getDrugForm()).isEqualTo(expectedForm);
        assertThat(card.getGCN_SEQNO()).isEqualTo("123");
        assertThat(card.getUnit()).isEqualTo("tablet");
        assertThat(card.getPrescribingName()).isEqualTo("Recorded generic");
        assertThat(card.getCustomName()).isNull();
        assertThat(card.hasCarriedDirections()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"0,0,2,0,INVALID_RX_DOSE_RANGE", "1,1,2,1,INVALID_RX_DOSE_RANGE", "1,1,2,0,INVALID_RX_DOSE"})
    void shouldKeepTheOriginalDraft_whenTheLegacyEditorSubmitsAnInvalidNewRange(
            float originalMinimum, float originalMaximum, String minimum, String maximum, String expectedError)
            throws Exception {
        bean.clearStash();
        var card = draft(1, "Recorded medication");
        card.setTakeMin(originalMinimum);
        card.setTakeMax(originalMaximum);
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        action.setAction("update");
        form.setRxDate("2026-09-28");
        form.setWrittenDate("2026-09-28");
        form.setTakeMin(minimum);
        form.setTakeMax(maximum);

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.getContentAsString()).get("error").asText())
                .isEqualTo(expectedError);
        assertThat(card.getTakeMin()).isEqualTo(originalMinimum);
        assertThat(card.getTakeMax()).isEqualTo(originalMaximum);
        verifyNoInteractions(mockRxManager);
    }

    @Test
    @DisplayName("should refuse a repeated save before writing another prescription")
    void shouldRefuseDuplicateSave_whenSameDraftIsSubmittedTwice() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = spy(draft(1, "first"));
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "First medication");
        submitDraftRevision("1");
        doReturn(true).when(card).Save("9001");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo("refresh");
            response.reset();
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).contains("STALE_RX_STASH");
            assertThat(data.constructed()).hasSize(1);
            verify(data.constructed().getFirst()).saveScript(mockLoggedInInfo, bean);
            verify(card).Save("9001");
        }
    }

    @Test
    @DisplayName("should refuse a stale form when a removed numeric card key is reused")
    void shouldRefuseReusedKey_whenRenderedDraftWasRemoved() throws Exception {
        bean.clearStash();
        bean.getStashList().add(draft(1, "original"));
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "Stale submitted name");
        submitDraftRevision("1");
        bean.removeStashItem(0);
        RxPrescriptionData.Prescription replacement = draft(1, "replacement");
        bean.getStashList().add(replacement);
        action = spy(action);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(replacement.getBrandName()).isEqualTo("replacement");
        verify(action, never()).persistStash(any(), any(), any());
    }

    @Test
    @DisplayName("should return not found when the long-term drug was deleted")
    void shouldReturnNotFound_whenLongTermDrugIsMissing() throws Exception {
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("ltDrugId", "77");
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
        assertThat(action.updateLongTermStatus(request, response)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
        verify(dao).find(77);
        verifyNoInteractions(mockRxManager);
    }

    @Test
    @DisplayName("should reject malformed fields before changing or saving any card")
    void shouldRejectMalformedFields_whenSaveWouldOtherwisePartiallyUpdateCard() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "original");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "changed");
        request.setParameter("repeats_1", "invalid-repeat");
        submitDraftRevision("1");
        action = spy(action);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("INVALID_RX_DRAFT");
        assertThat(card.getBrandName()).isEqualTo("original");
        verify(action, never()).persistStash(any(), any(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"drug", "archive", "refused"})
    @DisplayName("should report an incomplete save and preserve the workspace when persistence fails")
    void shouldReportIncompleteSave_whenPersistenceFails(String failure) throws Exception {
        createAndRegisterMock(DrugDao.class);
        bean.clearStash();
        RxPrescriptionData.Prescription card = spy(draft(1, "first"));
        card.setDrugReferenceId(55);
        bean.getStashList().add(card);
        bean.addReRxDrugIdList("55");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "first");
        request.setParameter("clearSaved", "true");
        submitDraftRevision("1");
        String revision = card.getDraftRevision();
        if ("drug".equals(failure)) {
            org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                    .when(card).Save("9001");
        } else {
            doReturn(!"refused".equals(failure)).when(card).Save("9001");
        }
        if ("archive".equals(failure)) {
            when(mockRxManager.archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), anyString(), any()))
                    .thenThrow(new IllegalStateException("archive unavailable"));
        }
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains("INCOMPLETE_RX_SAVE");
            assertThat(bean.getStash()).containsExactly(card);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55");
            assertThat(card.getDraftRevision()).isEqualTo(revision);
            verify(card, times(1)).Save("9001");
            verify(mockRxManager, "archive".equals(failure) ? times(1) : never())
                    .archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), anyString(), any());
            verifyNoInteractions(mockSignatureStampService);
            response.reset();
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains("INCOMPLETE_RX_SAVE");
            verify(card, times(2)).Save("9001");
            verify(mockRxManager, "archive".equals(failure) ? times(2) : never())
                    .archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), anyString(), any());
            assertThat(data.constructed()).hasSize(2);
            verify(data.constructed().getLast()).saveScript(mockLoggedInInfo, bean);
        }
    }

    /** Issue #6480: CDS renewal history pairs a replacement with its source by second. */
    @Test
    void shouldArchiveTheRenewedSourceAtTheCardsCreationTime_whenTheStashIsSaved() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = spy(draft(1, "first"));
        card.setDrugReferenceId(55);
        bean.getStashList().add(card);
        bean.addReRxDrugIdList("55");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "first");
        request.setParameter("clearSaved", "true");
        submitDraftRevision("1");
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class));
        java.util.Date created = new java.util.Date(1767225599999L);
        doReturn(true).when(card).Save("9001");
        doReturn(created).when(card).getSavedCreateDate();
        // Stop the save at the archive so the fixture needs no audit or print collaborators.
        when(mockRxManager.archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), anyString(), any()))
                .thenThrow(new IllegalStateException("archive observed"));
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            action.updateSaveAllDrugs(request, response);
        }
        verify(mockRxManager).archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), eq(created));
    }

    /** Issue #6480: each source of a multi-card save is archived at its own card's creation time. */
    @Test
    void shouldArchiveEachRenewedSourceAtItsOwnCardsCreationTime_whenAMultiCardStashIsSaved() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = spy(draft(1, "first"));
        first.setDrugReferenceId(55);
        RxPrescriptionData.Prescription second = spy(draft(2, "second"));
        second.setDrugReferenceId(56);
        bean.getStashList().add(first);
        bean.getStashList().add(second);
        bean.addReRxDrugIdList("55");
        bean.addReRxDrugIdList("56");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "first");
        request.setParameter("drugName_2", "second");
        request.setParameter("clearSaved", "true");
        submitDraftRevision("1");
        submitDraftRevision("2");
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class));
        java.util.Date firstCreated = new java.util.Date(1767225599999L);
        java.util.Date secondCreated = new java.util.Date(1767225601000L);
        doReturn(true).when(first).Save("9001");
        doReturn(firstCreated).when(first).getSavedCreateDate();
        doReturn(true).when(second).Save("9001");
        doReturn(secondCreated).when(second).getSavedCreateDate();
        // Stop each archive so the fixture needs no audit or print collaborators; a refused
        // archive is counted and the next staged source is still attempted.
        when(mockRxManager.archiveDrug(any(), anyInt(), eq(DEMOGRAPHIC_NO), anyString(), any()))
                .thenThrow(new IllegalStateException("archive observed"));
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            action.updateSaveAllDrugs(request, response);
        }
        verify(mockRxManager).archiveDrug(any(), eq(55), eq(DEMOGRAPHIC_NO), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), eq(firstCreated));
        verify(mockRxManager).archiveDrug(any(), eq(56), eq(DEMOGRAPHIC_NO), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), eq(secondCreated));
    }

    /** Runs the real Spring completion callbacks for mocked database writes. */
    private static class NoDatabaseTransactions extends org.springframework.transaction.support.AbstractPlatformTransactionManager {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override
        protected void doBegin(Object transaction, org.springframework.transaction.TransactionDefinition definition) {
            // No database: Spring manages synchronization for this fixture.
        }
        @Override
        protected void doCommit(org.springframework.transaction.support.DefaultTransactionStatus status) {
            // Spring dispatches successful commit callbacks.
        }
        @Override
        protected void doRollback(org.springframework.transaction.support.DefaultTransactionStatus status) {
            // Spring reports confirmed rollback to synchronization listeners.
        }
    }

    @Test
    @DisplayName("should preserve another window's draft staged immediately after save-only cleanup")
    void shouldKeepConcurrentDraft_whenSaveOnlyCompletes() throws Exception {
        bean.clearStash();
        bean.getStashList().add(draft(1, "saved"));
        RxPrescriptionData.Prescription newDraft = draft(2, "other window");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "saved");
        request.setParameter("clearSaved", "true");
        request.addHeader("Accept", "application/json");
        submitDraftRevision("1");
        action = spy(action);
        java.util.concurrent.CountDownLatch ready = new java.util.concurrent.CountDownLatch(1);
        Thread otherWindow = new Thread(() -> {
            ready.countDown();
            synchronized (bean) {
                bean.getStashList().add(newDraft);
            }
        }, "concurrent-stage-after-save");
        doAnswer(invocation -> {
            assertThat(Thread.holdsLock(bean)).isTrue();
            otherWindow.start();
            assertThat(ready.await(5, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            return "9001";
        }).when(action).persistStash(request, mockLoggedInInfo, bean);

        assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
        otherWindow.join(5000);

        assertThat(otherWindow.isAlive()).isFalse();
        assertThat(bean.getStash()).containsExactly(newDraft);
        assertThat(response.getContentAsString()).contains("9001");
    }

    @Test
    @DisplayName("should save the submitted legacy card once despite a cursor move and repeated POST")
    void shouldRefuseDuplicateLegacySave_whenAnotherWindowMovesCursor() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = spy(draft(1, "first"));
        RxPrescriptionData.Prescription other = spy(draft(2, "other"));
        bean.getStashList().addAll(java.util.List.of(first, other));
        bean.setStashIndex(1);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", first.getDraftRevision());
        submitDraftRevision("1");
        submitDraftRevision("2");
        action.setAction("updateAndPrint");
        form.setRxDate("2026-09-28");
        form.setGCN_SEQNO("0");
        form.setCustomName("updated first");
        form.setSpecial("take one tablet daily");
        form.setUnit("tab");
        form.setDosage("1");
        doReturn(true).when(first).Save("9001");
        doReturn(true).when(other).Save("9001");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.execute(request, response, form)).isEqualTo("viewScript");
            assertThat(first.getCustomName()).isEqualTo("updated first");
            assertThat(other.getBrandName()).isEqualTo("other");
            response.reset();
            assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(data.constructed()).hasSize(1);
            verify(first).Save("9001");
            verify(other).Save("9001");
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "invalid"})
    @DisplayName("should reject a missing prescription header ID without writing any drugs")
    void shouldReportIncompleteSave_whenHeaderReturnsInvalidId(String scriptId) throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = spy(draft(1, "first"));
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "first");
        submitDraftRevision("1");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn(scriptId))) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains("INCOMPLETE_RX_SAVE");
            verify(card, never()).Save(any());
            verifyNoInteractions(mockRxManager);
            assertThat(bean.getStash()).containsExactly(card);
        }
    }

    @Test
    @DisplayName("should stop and retain every draft when a later drug write fails")
    void shouldRetainDraftsAndSources_whenSecondDrugWriteFails() throws Exception {
        createAndRegisterMock(DrugDao.class);
        bean.clearStash();
        RxPrescriptionData.Prescription first = spy(draft(1, "first"));
        RxPrescriptionData.Prescription second = spy(draft(2, "second"));
        first.setDrugReferenceId(55);
        second.setDrugReferenceId(66);
        bean.getStashList().addAll(java.util.List.of(first, second));
        bean.addReRxDrugIdList("55");
        bean.addReRxDrugIdList("66");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "first");
        request.setParameter("drugName_2", "second");
        request.setParameter("clearSaved", "true");
        submitDraftRevision("1");
        submitDraftRevision("2");
        doReturn(true).when(first).Save("9001");
        org.mockito.Mockito.doThrow(new IllegalStateException("database unavailable"))
                .when(second).Save("9001");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).contains("INCOMPLETE_RX_SAVE");
            assertThat(first.getScript_no()).isNull();
            assertThat(bean.getStash()).containsExactly(first, second);
            assertThat(bean.getReRxDrugIdList()).containsExactly("55", "66");
            verify(first).Save("9001");
            verify(second).Save("9001");
            verifyNoInteractions(mockRxManager);
            response.reset();
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            verify(first, times(2)).Save("9001");
            verify(second, times(2)).Save("9001");
            verifyNoInteractions(mockRxManager);
            assertThat(data.constructed()).hasSize(2);
            verify(data.constructed().getLast()).saveScript(mockLoggedInInfo, bean);
        }
    }

    @Test
    @DisplayName("should reject legacy Save and Print before mutation when another window adds a card")
    void shouldRejectLegacySave_whenFormOmitsAnotherWindowsDraft() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription first = draft(1, "first");
        RxPrescriptionData.Prescription unseen = draft(2, "other window");
        bean.getStashList().addAll(java.util.List.of(first, unseen));
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", first.getDraftRevision());
        submitDraftRevision("1");
        action.setAction("updateAndPrint");
        form.setCustomName("changed");
        action = spy(action);

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(first.getBrandName()).isEqualTo("first");
        assertThat(bean.getStash()).containsExactly(first, unseen);
        verify(action, never()).persistStash(any(), any(), any());
    }

    @Test
    @DisplayName("should reject an invalid diagnosis code before changing or saving the prescription")
    void shouldRejectInvalidReason_whenCodeIsUnavailable() throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "original");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", "changed");
        request.setParameter("reasonCode_1", "invalid-code");
        request.setParameter("codingSystem_1", "icd9");
        submitDraftRevision("1");
        action = spy(action);
        try (var coding = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.managers.CodingSystemManager.class)) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_DRAFT");
            assertThat(card.getBrandName()).isEqualTo("original");
            assertThat(card.getDrugReasonCode()).isNull();
            verify(coding.constructed().getFirst()).isCodeAvailable("icd9", "invalid-code");
            verify(action, never()).persistStash(any(), any(), any());
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "2026-02-30", "not-a-date", "2026-09-28junk", "0000-00-00", "0000-01-01", "1582-10-10"})
    @DisplayName("should reject invalid legacy prescription dates before changing a draft or inserting a header")
    void shouldRejectLegacySave_whenPrescriptionDateIsMissingOrMalformed(String date) throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "original");
        java.util.Date originalDate = new java.util.Date(0);
        card.setRxDate(originalDate);
        bean.getStashList().add(card);
        bean.setStashIndex(-1);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        submitDraftRevision("1");
        action.setAction("updateAndPrint");
        form.setRxDate(date);
        form.setCustomName("must not replace draft");
        action = spy(action);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString()).contains("INVALID_RX_DRAFT");
            assertThat(card.getBrandName()).isEqualTo("original");
            assertThat(card.getRxDate()).isSameAs(originalDate);
            assertThat(bean.getStashIndex()).isEqualTo(-1);
            assertThat(data.constructed()).isEmpty();
            verify(action, never()).persistStash(any(), any(), any());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2024-02-29,2024-02-29", "1900-01-01,1900-01-01", "2026-09-28,"})
    @DisplayName("should accept valid full legacy dates and preserve an optional blank written date")
    void shouldAcceptLegacyDates_whenCalendarValuesAreValid(String rxDate, String writtenDate) throws Exception {
        stagedCard = new RxPrescriptionData.Prescription(0, "999998", DEMOGRAPHIC_NO);
        stagedCard.setRandomId(1L);
        bean.getStashList().set(0, stagedCard);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", stagedCard.getDraftRevision());
        action.setAction("update");
        form.setRxDate(rxDate);
        form.setWrittenDate(writtenDate);
        form.setGCN_SEQNO("0");
        form.setCustomName("Custom drug");
        form.setSpecial("take one tablet daily");
        form.setUnit("tab");
        form.setDosage("1");

        assertThat(action.execute(request, response, form)).isEqualTo("refresh");
        assertThat(stagedCard.getRxDate()).isEqualTo(io.github.carlos_emr.carlos.prescript.util.RxUtil.StringToDate(rxDate, "yyyy-MM-dd"));
        assertThat(stagedCard.getWrittenDate()).isEqualTo(writtenDate == null ? null
                : io.github.carlos_emr.carlos.prescript.util.RxUtil.StringToDate(writtenDate, "yyyy-MM-dd"));
    }

    @Test
    @DisplayName("should reject an impossible submitted written date before touching the draft")
    void shouldRejectLegacyUpdate_whenWrittenDateIsMalformed() throws Exception {
        when(stagedCard.getRandomId()).thenReturn(1L);
        when(stagedCard.getDraftRevision()).thenReturn("current-revision");
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", "current-revision");
        action.setAction("update");
        form.setRxDate("2026-09-28");
        form.setWrittenDate("2025-02-29");

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verify(stagedCard, never()).setRxDate(any());
        verify(stagedCard, never()).setWrittenDate(any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
        "7.5,D,0", "seven,D,0", "-7,D,0", "2147483648,D,0", "7,unknown,0", "100000,M,0", "7,W,2147483647"
    })
    void shouldRejectUnrepresentableCourseBeforeChangingDraft_whenSavingAndPrinting(String duration, String unit, int repeats)
            throws Exception {
        bean.clearStash();
        var card = draft(1, "original");
        card.setDuration("14");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        submitDraftRevision("1");
        action.setAction("updateAndPrint");
        form.setRxDate("2026-09-28");
        form.setDuration(duration);
        form.setDurationUnit(unit);
        form.setRepeat(repeats);
        action = spy(action);

        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).contains("whole number");
        assertThat(card.getDuration()).isEqualTo("14");
        assertThat(card.getBrandName()).isEqualTo("original");
        verify(action, never()).persistStash(any(), any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(delimiter = '|', value = {
        "2 to 3 | tablets", "1,000 | mL", "1/2 | tablet", "2.50 | mL"
    })
    void shouldKeepSeparateDispenseFieldsAtPersistence_whenSaveOnlyEchoesCard(String amount, String unit)
            throws Exception {
        bean.clearStash();
        var card = draft(1, "Synthetic medication");
        card.setQuantity(amount);
        card.setUnitName(unit);
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("drugName_1", card.getBrandName());
        request.setParameter("quantity_1", amount + " " + unit);
        request.setParameter("clearSaved", "true");
        request.addHeader("Accept", "application/json");
        submitDraftRevision("1");
        var dao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, dao);
        doAnswer(call -> {
            io.github.carlos_emr.carlos.commn.model.Drug stored = call.getArgument(0);
            assertThat(stored.getQuantity()).isEqualTo(amount);
            assertThat(stored.getUnitName()).isEqualTo(unit);
            assertThat(stored.getSpecial()).contains("Qty:" + amount + " " + unit + " Repeats:0");
            stored.setId(77);
            var converter = new io.github.carlos_emr.carlos.webserv.rest.conversion.DrugConverterImpl();
            var edit = converter.getAsTransferObject(mockLoggedInInfo, stored);
            edit.setQuantity(14);
            var replacement = converter.getAsDomainObject(mockLoggedInInfo, edit);
            replacement.preserveUnchangedMedicationValues(stored);
            assertThat(replacement.getQuantity()).isEqualTo("14");
            assertThat(replacement.getUnitName()).isEqualTo(unit);
            return null;
        }).when(dao).persist(any());
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.updateSaveAllDrugs(request, response)).isEqualTo(RxWriteScriptController.NONE);
            verify(dao).persist(any());
            assertThat(bean.getStash()).isEmpty();
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
        "30, D, NONE, 30", "7, D, days, 7", "7.0, D, days, 7", "7.00, D, NONE, 7", "0.5, M, days, 15",
        "0.0, D, days, 30", "0, D, days, 30", "NONE, D, weeks, 210", "'', D, days, 30"
    })
    @DisplayName("should persist the submitted legacy course and end date independently of dispense quantity")
    void shouldPersistLegacyDates_whenValidEditorFormIsSubmitted(String course, String courseUnit, String dispenseUnit, int coveredDays)
            throws Exception {
        bean.clearStash();
        RxPrescriptionData.Prescription card = draft(1, "original");
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        submitDraftRevision("1");
        action.setAction("updateAndPrint");
        form.setGCN_SEQNO("0");
        form.setCustomName("Custom drug");
        form.setRxDate("2026-09-28");
        form.setWrittenDate("2026-09-28");
        form.setDuration(course);
        form.setDurationUnit(courseUnit);
        form.setQuantity("30");
        form.setUnitName(dispenseUnit);
        form.setSpecial("take one tablet daily");
        form.setUnit("tab");
        form.setDosage("1");
        var drugDao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);
        doAnswer(invocation -> {
            io.github.carlos_emr.carlos.commn.model.Drug drug = invocation.getArgument(0);
            assertThat(drug.getRxDate()).isNotNull();
            assertThat(drug.getEndDate()).isEqualTo(java.sql.Date.valueOf(
                    LocalDate.of(2026, Month.SEPTEMBER, 28).plusDays(coveredDays)));
            assertThat(drug.getQuantity()).isEqualTo("30");
            assertThat(drug.getUnitName()).isEqualTo(dispenseUnit);
            assertThat(drug.getWrittenDate()).isEqualTo(drug.getRxDate());
            drug.setId(77);
            return null;
        }).when(drugDao).persist(any());
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.execute(request, response, form)).isEqualTo("viewScript");
            verify(drugDao).persist(any());
            assertThat(card.getDrugId()).isEqualTo(77);
            assertThat(card.getScript_no()).isEqualTo("9001");
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
        "1.5,W,NONE,2026-10-09", "until reviewed,NONE,2026-10-10,2026-10-10"
    })
    void shouldIssueTheUnchangedFavoriteCourseFromTheLegacyForm(String duration, String unit, String end, String expectedEnd)
            throws Exception {
        var card = legacyFavoriteCard(1, duration, unit);
        bean.clearStash();
        bean.getStashList().add(card);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", card.getDraftRevision());
        submitDraftRevision("1");
        action.setAction("updateAndPrint");
        form.setGCN_SEQNO("0");
        form.setCustomName("Synthetic favorite");
        form.setRxDate("2026-09-28");
        form.setWrittenDate("2026-09-28");
        form.setDuration(duration);
        form.setDurationUnit(unit == null ? "" : unit);
        form.setEndDate(end);
        form.setQuantity("30");
        form.setSpecial("Take daily");
        var drugDao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        registerMock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);
        doAnswer(invocation -> {
            io.github.carlos_emr.carlos.commn.model.Drug drug = invocation.getArgument(0);
            assertThat(drug.getDuration()).isEqualTo(duration);
            assertThat(drug.getDurUnit()).isEqualTo(unit);
            assertThat(drug.getEndDate()).isEqualTo(java.sql.Date.valueOf(expectedEnd));
            drug.setId(77);
            return null;
        }).when(drugDao).persist(any());
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.saveScript(mockLoggedInInfo, bean)).thenReturn("9001"))) {
            assertThat(action.execute(request, response, form)).isEqualTo("viewScript");
            verify(drugDao).persist(any());
        }
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NONE", value = {
        "true,NONE,NONE", "true,2026-09-27,NONE", "true,2026-02-31,NONE", "false,NONE,NONE",
        "true,NONE,months"
    })
    void shouldKeepEveryDraftUnchanged_whenALegacyFavoriteStillNeedsAnEndDate(boolean selected, String end, String supplyUnit) throws Exception {
        bean.clearStash();
        var favorite = legacyFavoriteCard(selected ? 1 : 2, "until reviewed", null);
        var current = selected ? favorite : draft(1, "Other drug");
        bean.getStashList().add(current);
        if (!selected) bean.getStashList().add(favorite);
        request.setParameter("demographicNo", String.valueOf(DEMOGRAPHIC_NO));
        request.setParameter("randomId", "1");
        request.setParameter("draftRevision", current.getDraftRevision());
        submitDraftRevision("1");
        if (!selected) submitDraftRevision("2");
        action.setAction("updateAndPrint");
        form.setRxDate("2026-09-28");
        form.setDuration(selected ? "until reviewed" : "7");
        form.setDurationUnit(selected ? "" : "D");
        if (supplyUnit != null) {
            form.setRxDate("9999-12-01");
            form.setDuration("");
            form.setQuantity("30");
            form.setUnitName(supplyUnit);
        }
        form.setSpecial("Updated directions");
        form.setEndDate(end);
        action = spy(action);
        String originalDirections = current.getSpecial();
        assertThat(action.execute(request, response, form)).isEqualTo(RxWriteScriptController.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).contains("end date");
        assertThat(current.getSpecial()).isEqualTo(originalDirections);
        assertThat(favorite.getEndDate()).isNull();
        verify(action, never()).persistStash(any(), any(), any());
    }

    private RxPrescriptionData.Prescription legacyFavoriteCard(int key, String duration, String unit) {
        var favorite = mock(RxPrescriptionData.Favorite.class);
        when(favorite.getDuration()).thenReturn(duration);
        when(favorite.getDurationUnit()).thenReturn(unit);
        when(favorite.getQuantity()).thenReturn("30");
        when(favorite.getSpecial()).thenReturn("Take daily");
        when(favorite.getCustomName()).thenReturn("Synthetic favorite");
        var card = new RxPrescriptionData().newPrescription("999998", DEMOGRAPHIC_NO, favorite);
        card.setRandomId(key);
        return card;
    }

}
