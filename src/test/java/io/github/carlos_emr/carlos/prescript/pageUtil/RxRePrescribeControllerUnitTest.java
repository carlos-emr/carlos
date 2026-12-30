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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("RxRePrescribeController prescription signature tests")
@Tag("integration")
@Tag("prescript")
class RxRePrescribeControllerUnitTest extends CarlosWebTestBase {

    /** The patient the fixture prescription belongs to; the patient-scoped _rx check targets this. */
    private static final int SIGNATURE_DEMOGRAPHIC_NO = 4242;
    private static final int SCRIPT_ID = 1234;
    private static final int SIGNATURE_ID = 5678;

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private PrescriptionManager mockPrescriptionManager;

    @Mock
    private DigitalSignatureManager mockDigitalSignatureManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private RxRePrescribeController action;

    @BeforeEach
    void setUp() {
        var receipts = org.mockito.Mockito.mock(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class);
        org.mockito.Mockito.when(receipts.start(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any())).thenReturn(true);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService.class, receipts);
        mocks = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        request.setRemoteAddr("127.0.0.1");

        // The signature window's patient has its own open Rx bean; patient 1 is opened last, so it
        // is the active (fallback) patient.
        RxSessionBean signatureWindowBean = new RxSessionBean();
        signatureWindowBean.setDemographicNo(SIGNATURE_DEMOGRAPHIC_NO);
        signatureWindowBean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), signatureWindowBean);

        RxSessionBean rxSessionBean = new RxSessionBean();
        rxSessionBean.setDemographicNo(1);
        rxSessionBean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), rxSessionBean);

        replaceSpringUtilsBean(SecurityInfoManager.class, mockSecurityInfoManager);
        replaceSpringUtilsBean(PrescriptionManager.class, mockPrescriptionManager);
        replaceSpringUtilsBean(DigitalSignatureManager.class, mockDigitalSignatureManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull()))
                .thenReturn(true);
        // Patient-level Rx access (the shared Rx write check, #3908) is granted unless a test denies it.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        // By default the prescription row exists and the link persists.
        when(mockPrescriptionManager.setPrescriptionSignature(any(), any(Integer.class), any())).thenReturn(true);
        // The signature update resolves the target prescription and re-checks _rx write against the
        // patient that prescription actually belongs to, so both must be stubbed for the happy path.
        io.github.carlos_emr.carlos.commn.model.Prescription targetPrescription =
                new io.github.carlos_emr.carlos.commn.model.Prescription();
        targetPrescription.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        targetPrescription.setProviderNo("999998");
        when(mockPrescriptionManager.getPrescription(any(), eq(SCRIPT_ID))).thenReturn(targetPrescription);
        DigitalSignature signature = new DigitalSignature();
        signature.setProviderNo("999998");
        signature.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        signature.setModuleType(ModuleType.PRESCRIPTION);
        when(mockDigitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID)).thenReturn(signature);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"),
                eq(String.valueOf(SIGNATURE_DEMOGRAPHIC_NO)))).thenReturn(true);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        action = newController(RxRePrescribeController.class);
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "rePrescribe,represcribe2", "rxRePrescribe,represcribe2",
            "rePrescribe,represcribeMultiple", "rxRePrescribe,represcribeMultiple",
            "rePrescribe,repcbAllLongTerm", "rxRePrescribe,repcbAllLongTerm",
            "rePrescribe2,reprint", "rxRePrescribe2,reprint"})
    void shouldRefuseAnOperationForAnotherView_beforeLoadingOrChangingPrescriptions(String handler, String operation)
            throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("demoNo", "1");
        request.setParameter("method", operation);
        if ("represcribeMultiple".equals(operation)) request.addParameter("method", "nope");
        request.setParameter("drugList", "12");
        request.setParameter("drugIds", "5");
        request.setParameter("drugId", "5");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            assertThat(PageRequests.answer(action, handler, mockSecurityInfoManager, request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(data.constructed()).isEmpty();
        }
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "w", 1);
        verify(mockSecurityInfoManager).isAllowedAccessToPatientRecord(mockLoggedInInfo, 1);
        assertThat(bean.getStashSize()).isZero();
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        assertThat(request.getAttribute("listRxDrugs")).isNull();
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"rePrescribe", "rxRePrescribe"})
    void shouldStillRefuseAClosedWindow_beforeReportingAMismatchedView(String handler) throws Exception {
        request.setParameter("method", "represcribeMultiple");
        request.setParameter("demographicNo", "9999");

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            assertThat(PageRequests.answer(action, handler, mockSecurityInfoManager, request, response))
                    .isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(data.constructed()).isEmpty();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"rePrescribe2", "rxRePrescribe2"})
    void shouldStillRenderRenewalCards_onTheStagingAddress(String handler) throws Exception {
        request.setParameter("method", "represcribeMultiple");
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5");

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (source, context) -> when(source.getRenewalSelection(1, java.util.List.of(5)))
                        .thenReturn(java.util.Map.of()))) {
            assertThat(PageRequests.answer(action, handler, mockSecurityInfoManager, request, response))
                    .isEqualTo("represcribe");
            assertThat(response.getStatus()).isEqualTo(200);
            verify(data.constructed().getFirst()).getRenewalSelection(1, java.util.List.of(5));
            assertThat(request.getAttribute("listRxDrugs")).isEqualTo(java.util.List.of());
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "saveReRxDrugIdToStash,", "saveReRxDrugIdToStash,''", "saveReRxDrugIdToStash,abc",
            "saveReRxDrugIdToStash,0", "saveReRxDrugIdToStash,-1", "saveReRxDrugIdToStash,2147483648",
            "represcribe2,", "represcribe2,''", "represcribe2,abc",
            "represcribe2,0", "represcribe2,-1", "represcribe2,2147483648"})
    @DisplayName("invalid source IDs fail before loading or staging a prescription")
    void shouldReturnBadRequest_whenReRxDrugIdIsInvalid(String method, String drugId) throws Exception {
        request.setParameter("demographicNo", "1");
        if (drugId != null) {
            request.setParameter("drugId", drugId);
        }
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            String result = "represcribe2".equals(method) ? action.represcribe2(request, response) : action.saveReRxDrugIdToStash(request, response);
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(data.constructed()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(bean.getStashSize()).isZero();
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        assertThat(request.getAttribute("listRxDrugs")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"saveReRxDrugIdToStash", "represcribe2"})
    @DisplayName("failed replacement creation cannot report successful staging")
    void shouldReturnServerError_whenReRxCopyCreationFails(String method) throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugId", "5");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription source = new RxPrescriptionData.Prescription(5, "999998", 1);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getPrescription(5)).thenReturn(source);
            when(mock.getPrescriptionIfPresent(5)).thenReturn(source);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(5, source));
            when(mock.newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Prescription.class)))
                    .thenThrow(new IllegalStateException("simulated staging failure"));
        })) {
            String result = "represcribe2".equals(method) ? action.represcribe2(request, response) : action.saveReRxDrugIdToStash(request, response);
            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(data.constructed()).hasSize(1);
        }
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(bean.getStashSize()).isZero();
        assertThat(bean.getReRxDrugIdList()).isEmpty();
        assertThat(request.getAttribute("listRxDrugs")).isNull();
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"saveReRxDrugIdToStash", "represcribe2", "represcribe", "represcribeMultiple"})
    @DisplayName("concurrent saves observe a replacement and its ReRx source together")
    void shouldPublishReplacementAndSourceTogether_whenReprescribing(String method) throws Exception {
        try (ConcurrentSaveBean concurrentBean = new ConcurrentSaveBean()) {
            concurrentBean.setDemographicNo(1);
            concurrentBean.setProviderNo("999998");
            RxSessionBeanResolver.register(request.getSession(), concurrentBean);
            request.setParameter("demographicNo", "1");
            request.setParameter("drugId", "5");
            request.setParameter("drugIds", "5");
            RxPrescriptionData.Prescription source = new RxPrescriptionData.Prescription(5, "999998", 1);
            source.setBrandName("SOURCE DRUG");
            try (var _ = stagingData(source)) {
                switch (method) {
                    case "saveReRxDrugIdToStash" -> action.saveReRxDrugIdToStash(request, response);
                    case "represcribe2" -> action.represcribe2(request, response);
                    case "represcribeMultiple" -> action.represcribeMultiple(request, response);
                    default -> {
                        action.represcribe(request, response, "5");
                    }
                }
            }
            concurrentBean.awaitSave();

            assertThat(concurrentBean.savedCardCount).isEqualTo(1);
            assertThat(concurrentBean.savedSource).isTrue();
        }
    }

    private static final class ConcurrentSaveBean extends RxSessionBean implements AutoCloseable {
        private Thread save;
        private int savedCardCount;
        private boolean savedSource;

        @Override
        public int addStashItem(LoggedInInfo info, RxPrescriptionData.Prescription item) {
            save = new Thread(() -> {
                synchronized (this) {
                    savedCardCount = getStashSize();
                    savedSource = getReRxDrugIdList().contains("5");
                }
            }, "concurrent-rx-save");
            save.start();
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (save.getState() != Thread.State.BLOCKED && save.isAlive() && System.nanoTime() < deadline) {
                java.util.concurrent.locks.LockSupport.parkNanos(java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(1));
            }
            assertThat(save.getState()).isIn(Thread.State.BLOCKED, Thread.State.TERMINATED);
            return super.addStashItem(info, item);
        }

        void awaitSave() throws InterruptedException {
            if (save != null) {
                save.join(java.util.concurrent.TimeUnit.SECONDS.toMillis(5));
                assertThat(save.isAlive()).isFalse();
            }
        }

        @Override
        public void close() throws InterruptedException {
            awaitSave();
        }
    }

    @Test
    @DisplayName("should refuse to stage a re-prescription for a request that names no patient")
    void shouldRefuseReRxStaging_whenRequestNamesNoPatient() throws Exception {
        request.setParameter("drugId", "5");

        String result = action.represcribe2(request, response);

        // Falling back to the most recently opened Rx patient would stage the drug in another
        // chart's stash (#3875).
        // AJAX callers get 409, not a redirect they would follow to a 200 page (#3908).
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(RxSessionBeanResolver.find(request.getSession(), 1).getStashSize()).isZero();
    }

    @Test
    @DisplayName("should check _rx write and require a named patient before staging a saved drug")
    void shouldRefuseSaveReRxToStash_whenRequestNamesNoPatient() throws Exception {
        request.setParameter("method", "saveReRxDrugIdToStash");
        request.setParameter("drugId", "5");

        String result = PageRequests.answer(action, "rePrescribe", mockSecurityInfoManager, request, response);

        // AJAX callers get 409, not a redirect they would follow to a 200 page (#3908).
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(mockSecurityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull());
    }

    @Test
    @DisplayName("should keep the staged source drug ids so the save archives the source medication")
    void shouldArchiveSourceDrug_whenReprescribedFromDrugIdsParameter() throws Exception {
        // drugIds path of represcribeMultiple: the request list says what to stage. Every staged,
        // owned source id must end up on the session ReRx list, because saveDrug() archives a
        // re-prescribed source only when its id is in that list. Clearing it (older behaviour)
        // saved the replacement and left the source active. Ids already listed are kept (#3908):
        // archiveReRxDrugs archives only sources whose replacement is actually saved.
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5,6");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        bean.addReRxDrugIdList("99");

        RxPrescriptionData.Prescription ownSource = new RxPrescriptionData.Prescription(5, "999998", 1);
        ownSource.setBrandName("SOURCE DRUG");
        RxPrescriptionData.Prescription otherPatientsDrug = new RxPrescriptionData.Prescription(6, "999998", 2);
        try (var _ = org.mockito.Mockito.mockConstruction(
                RxPrescriptionData.class, (mock, context) -> {
                    when(mock.getPrescription(5)).thenReturn(ownSource);
            when(mock.getPrescriptionIfPresent(5)).thenReturn(ownSource);
                    when(mock.getPrescription(6)).thenReturn(otherPatientsDrug);
            when(mock.getPrescriptionIfPresent(6)).thenReturn(otherPatientsDrug);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(5, ownSource, 6, otherPatientsDrug));
                    // Staging preloads interactions from the patient's current ATC codes.
                    when(mock.getCurrentATCCodesByPatient(org.mockito.ArgumentMatchers.anyInt()))
                            .thenReturn(new java.util.Vector<>());
                    when(mock.newPrescription(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                            any(RxPrescriptionData.Prescription.class))).thenAnswer(invocation -> {
                        RxPrescriptionData.Prescription source = invocation.getArgument(2);
                        RxPrescriptionData.Prescription staged =
                                new RxPrescriptionData.Prescription(0, invocation.getArgument(0), invocation.getArgument(1));
                        staged.setBrandName(source.getBrandName());
                        staged.setDrugReferenceId(source.getDrugId());
                        return staged;
                    });
                })) {
            assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");
        }

        assertThat(bean.getStashSize()).isEqualTo(1);
        assertThat(bean.getStashItem(0).getDrugReferenceId()).isEqualTo(5);
        assertThat(bean.getReRxDrugIdList()).containsExactly("99", "5");

        // The save then archives that source, as saveDrug() does with the saved replacements.
        io.github.carlos_emr.carlos.managers.RxManager rxManager =
                mock(io.github.carlos_emr.carlos.managers.RxManager.class);
        when(rxManager.archiveDrug(eq(mockLoggedInInfo), eq(5), eq(1), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), any()))
                .thenReturn(true);
        newController(RxStashSaveService.class, rxManager).archiveReRxDrugs(mockLoggedInInfo, bean, java.util.Set.of(5), java.util.Map.of(), "127.0.0.1", "audit");

        verify(rxManager).archiveDrug(eq(mockLoggedInInfo), eq(5), eq(1), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), any());
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.CsvSource({
            "saveReRxDrugIdToStash,1/2,bottle", "represcribe2,1/2,bottle", "represcribe,1/2,bottle",
            "saveReRxDrugIdToStash,'1,000',mL", "represcribe2,'1,000',mL", "represcribe,'1,000',mL"})
    @DisplayName("should record the ReRx source in the same request that stages its copy")
    void shouldRecordReRxSource_whenStagingSingleReprescription(String method, String quantity, String unit) throws Exception {
        // StaticScript2 used to send addToReRxDrugIdList as a separate, un-awaited request; losing
        // that race left the source unarchived after the replacement was saved (#3908).
        request.setParameter("demographicNo", "1");
        request.setParameter("drugId", "5");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription ownSource = new RxPrescriptionData.Prescription(5, "999998", 1);
        ownSource.setBrandName("SOURCE DRUG");
        ownSource.setQuantity(quantity);
        ownSource.setUnitName(unit);
        ownSource.setRepeat(2);
        String directions = "Take as directed\nPharmacy: dispense weekly";
        String original = "SOURCE DRUG\n" + directions + "\nQty:" + quantity + " " + unit + " Repeats:2";
        ownSource.setSpecial(original);
        try (var _ = stagingData(ownSource)) {
            if ("represcribe2".equals(method)) {
                action.represcribe2(request, response);
            } else if ("represcribe".equals(method)) {
                // The legacy rx/rePrescribe form path stages the ids posted in drugList.
                action.represcribe(request, response, "5");
            } else {
                action.saveReRxDrugIdToStash(request, response);
            }
        }

        assertThat(bean.getStashSize()).isEqualTo(1);
        // The legacy form also renders the staged card. Saving it rebuilds the heading and footer.
        var staged = bean.getStashItem(0);
        assertThat(staged.getRecordedQuantity()).isEqualTo(quantity);
        assertThat(staged.getRecordedUnitName()).isEqualTo(unit);
        assertThat(staged.getRepeat()).isEqualTo(2);
        assertThat(staged.getRecordedRepeat()).isEqualTo(2);
        assertThat(staged.getDispenseQuantityText()).isEqualTo(quantity + " " + unit);
        assertThat(staged.getSpecial()).isEqualTo(directions);
        assertThat(ownSource.getSpecial()).isEqualTo(original);
        assertThat(staged.getDrugReferenceId()).isEqualTo(5);
        assertThat(bean.getReRxDrugIdList()).containsExactly("5");
    }

    @Test
    @DisplayName("should neither stage nor record another patient's drug as a ReRx source")
    void shouldNotRecordReRxSource_whenSourceBelongsToAnotherPatient() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugId", "6");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription otherPatientsDrug = new RxPrescriptionData.Prescription(6, "999998", 2);
        try (var _ = stagingData(otherPatientsDrug)) {
            assertThat(action.saveReRxDrugIdToStash(request, response)).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        assertThat(bean.getStashSize()).isZero();
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    @Test
    @DisplayName("should archive the sources of two re-prescribe batches staged one after the other")
    void shouldArchiveBothSources_whenReprescribedInTwoBatches() throws Exception {
        // Batch 1 stages source 5; batch 2 stages source 7 while 5's card is still staged. The
        // second batch replaced the ReRx list with its own ids, so saving both cards archived 7
        // but left 5 active (#3908).
        request.setParameter("demographicNo", "1");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription first = new RxPrescriptionData.Prescription(5, "999998", 1);
        first.setBrandName("FIRST DRUG");
        RxPrescriptionData.Prescription second = new RxPrescriptionData.Prescription(7, "999998", 1);
        second.setBrandName("SECOND DRUG");
        try (var _ = org.mockito.Mockito.mockConstruction(
                RxPrescriptionData.class, (mock, context) -> {
                    when(mock.getPrescription(5)).thenReturn(first);
            when(mock.getPrescriptionIfPresent(5)).thenReturn(first);
                    when(mock.getPrescription(7)).thenReturn(second);
            when(mock.getPrescriptionIfPresent(7)).thenReturn(second);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(5, first, 7, second));
                    when(mock.getCurrentATCCodesByPatient(org.mockito.ArgumentMatchers.anyInt()))
                            .thenReturn(new java.util.Vector<>());
                    when(mock.newPrescription(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                            any(RxPrescriptionData.Prescription.class))).thenAnswer(invocation -> {
                        RxPrescriptionData.Prescription from = invocation.getArgument(2);
                        RxPrescriptionData.Prescription staged =
                                new RxPrescriptionData.Prescription(0, invocation.getArgument(0), invocation.getArgument(1));
                        staged.setBrandName(from.getBrandName());
                        staged.setDrugReferenceId(from.getDrugId());
                        return staged;
                    });
                })) {
            request.setParameter("drugIds", "5");
            assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");
            request.setParameter("drugIds", "7");
            assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");
        }

        assertThat(bean.getStashSize()).isEqualTo(2);
        assertThat(bean.getReRxDrugIdList()).containsExactly("5", "7");

        // Saving both cards archives both sources.
        io.github.carlos_emr.carlos.managers.RxManager rxManager =
                mock(io.github.carlos_emr.carlos.managers.RxManager.class);
        when(rxManager.archiveDrug(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt(),
                any(), any())).thenReturn(true);
        newController(RxStashSaveService.class, rxManager).archiveReRxDrugs(mockLoggedInInfo, bean, java.util.Set.of(5, 7), java.util.Map.of(), "127.0.0.1", "audit");

        verify(rxManager).archiveDrug(eq(mockLoggedInInfo), eq(5), eq(1), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), any());
        verify(rxManager).archiveDrug(eq(mockLoggedInInfo), eq(7), eq(1), eq(io.github.carlos_emr.carlos.commn.model.Drug.REPRESCRIBED), any());
    }

    @Test
    @DisplayName("should record a re-staged source once")
    void shouldRecordSourceOnce_whenSameSourceStagedAgain() throws Exception {
        request.setParameter("demographicNo", "1");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription source = new RxPrescriptionData.Prescription(5, "999998", 1);
        source.setBrandName("SOURCE DRUG");
        try (var _ = stagingData(source)) {
            request.setParameter("drugIds", "5");
            action.represcribeMultiple(request, response);
            action.represcribeMultiple(request, response);
        }

        assertThat(bean.getReRxDrugIdList()).containsExactly("5");
    }

    @Test
    @DisplayName("should safely skip a selected drug whose database row no longer exists")
    void shouldSkipMissingSource_whenBatchLookupFindsNoDrug() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5");
        var drugDao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);

        assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");

        verify(drugDao).findSelectedForPatient(1, java.util.List.of(5));
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(RxSessionBeanResolver.find(request.getSession(), 1).getStashSize()).isZero();
    }

    @Test
    @DisplayName("should report a database failure rather than treating the source drug as missing")
    void shouldReportFailure_whenBatchDatabaseLookupFails() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5");
        var drugDao = mock(io.github.carlos_emr.carlos.commn.dao.DrugDao.class);
        replaceSpringUtilsBean(io.github.carlos_emr.carlos.commn.dao.DrugDao.class, drugDao);
        when(drugDao.findSelectedForPatient(1, java.util.List.of(5))).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("Unavailable"));

        assertThat(action.represcribeMultiple(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(request.getAttribute("listRxDrugs")).isNull();
        assertThat(RxSessionBeanResolver.find(request.getSession(), 1).getStashSize()).isZero();
    }

    @Test
    @DisplayName("should preserve the complete draft when a later source lookup fails")
    void shouldPreserveDraft_whenLaterBatchLookupFails() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5,6");
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        var existingDraft = new RxPrescriptionData.Prescription(0, "999998", 1);
        bean.getStashList().add(existingDraft);
        bean.addReRxDrugIdList("99");
        var firstSource = new RxPrescriptionData.Prescription(5, "999998", 1);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getPrescriptionIfPresent(5)).thenReturn(firstSource);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenThrow(new IllegalStateException("Unavailable"));
        })) {
            assertThat(action.represcribeMultiple(request, response)).isEqualTo(PageSupport.NONE);
            verify(data.constructed().get(0), never()).newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Prescription.class));
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        assertThat(bean.getStashList()).containsExactly(existingDraft);
        assertThat(bean.getReRxDrugIdList()).containsExactly("99");
        assertThat(request.getAttribute("listRxDrugs")).isNull();
    }

    @Test
    @DisplayName("should draw a ReRx card for each of two saved drugs of one brand, and one card for a repeated drug")
    void shouldDrawOneCardPerStagedCopy_whenTwoSavedDrugsShareABrand() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(1);
        java.util.List<RxPrescriptionData.Prescription> cards = new java.util.ArrayList<>();
        try (var _ = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) ->
                when(mock.getCurrentATCCodesByPatient(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new java.util.Vector<>()))) {
            // Two saved drugs of the same product with different directions: two copies, two cards.
            RxRePrescribeController.stageReRxCopy(mockLoggedInInfo, bean, copyOf(5, 101L), 5, cards);
            RxRePrescribeController.stageReRxCopy(mockLoggedInInfo, bean, copyOf(7, 102L), 7, cards);
            // The first drug renewed again: addStashItem keeps the card already staged, so no new card.
            RxRePrescribeController.stageReRxCopy(mockLoggedInInfo, bean, copyOf(5, 103L), 5, cards);
        }

        assertThat(bean.getStashSize()).isEqualTo(2);
        assertThat(cards).hasSize(2);
        assertThat(cards).extracting(RxPrescriptionData.Prescription::getDrugReferenceId).containsExactly(5, 7);
        assertThat(cards).containsExactly(bean.getStashItem(0), bean.getStashItem(1));
        assertThat(bean.getReRxDrugIdList()).containsExactly("5", "7");
    }

    /** A staged copy of saved drug {@code sourceDrugId}; every copy is the same brand and GCN. */
    private static RxPrescriptionData.Prescription copyOf(int sourceDrugId, long randomId) {
        RxPrescriptionData.Prescription copy = new RxPrescriptionData.Prescription(0, "999998", 1);
        copy.setBrandName("SYNTHETIC BRAND 10 MG");
        copy.setGCN_SEQNO("12345");
        copy.setDrugReferenceId(sourceDrugId);
        copy.setRandomId(randomId);
        return copy;
    }

    private static org.mockito.MockedConstruction<RxPrescriptionData> stagingData(RxPrescriptionData.Prescription source) {
        return org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getPrescription(source.getDrugId())).thenReturn(source);
            when(mock.getPrescriptionIfPresent(source.getDrugId())).thenReturn(source);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(source.getDrugId(), source));
            when(mock.getCurrentATCCodesByPatient(org.mockito.ArgumentMatchers.anyInt())).thenReturn(new java.util.Vector<>());
            when(mock.newPrescription(anyString(), org.mockito.ArgumentMatchers.anyInt(),
                    any(RxPrescriptionData.Prescription.class))).thenCallRealMethod();
        });
    }

    @Test
    @DisplayName("should only treat a source drug of the Rx window's own patient as re-prescribable")
    void shouldMatchSourceDrugOwner_toBeanPatient() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(1);

        assertThat(RxRePrescribeController.isOwnedByBeanPatient(
                new RxPrescriptionData.Prescription(5, "999998", 1), bean)).isTrue();
        assertThat(RxRePrescribeController.isOwnedByBeanPatient(
                new RxPrescriptionData.Prescription(5, "999998", 2), bean)).isFalse();
        assertThat(RxRePrescribeController.isOwnedByBeanPatient(null, bean)).isFalse();
        assertThat(RxRePrescribeController.isOwnedByBeanPatient(
                new RxPrescriptionData.Prescription(5, "999998", 1), null)).isFalse();
    }

    @Test
    @DisplayName("should reject non-POST methods before mutating prescription signatures")
    void shouldRejectNonPost_beforeMutatingPrescriptionSignatures() throws Exception {
        request.setMethod("PUT");
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        DeclaredMethods.refuse(action, "saveDigitalSignature", request, response);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull());
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should associate a saved digital signature with a prescription")
    void shouldAssociateSavedDigitalSignature_withPrescription() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        String result = PageRequests.answer(action, "saveDigitalSignature", mockSecurityInfoManager, request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isEqualTo("written");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "w", null);
        // Patient-level _rx write and record access for the window's (and the script's) patient.
        verify(mockSecurityInfoManager, org.mockito.Mockito.atLeastOnce())
                .hasPrivilege(mockLoggedInInfo, "_rx", "w", SIGNATURE_DEMOGRAPHIC_NO);
        verify(mockSecurityInfoManager, org.mockito.Mockito.atLeastOnce())
                .isAllowedAccessToPatientRecord(mockLoggedInInfo, SIGNATURE_DEMOGRAPHIC_NO);
        verify(mockPrescriptionManager).setPrescriptionSignature(mockLoggedInInfo, SCRIPT_ID, SIGNATURE_ID);
    }

    @Test
    @DisplayName("should refuse a script of another patient than the signing window's")
    void shouldRefuseSignature_whenScriptBelongsToAnotherPatientThanWindow() throws Exception {
        // The window names patient 1 (its own open Rx bean); the script resolves to
        // SIGNATURE_DEMOGRAPHIC_NO. Linking it would sign another chart's prescription from this
        // window, so it is refused before any write or audit (#3908).
        request.setParameter("demographicNo", "1");
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        try (MockedStatic<LogAction> logActionMock = mockStatic(LogAction.class)) {
            assertThat(action.saveDigitalSignature(request, response)).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
            logActionMock.verifyNoInteractions();
        }
    }

    @Test
    @DisplayName("should audit the signed prescription's patient")
    void shouldAuditPersistedPatient_whenSignatureLinked() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        try (MockedStatic<LogAction> logActionMock = mockStatic(LogAction.class)) {
            action.saveDigitalSignature(request, response);

            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.REPRINT),
                    eq(LogConst.CON_PRESCRIPTION), eq(String.valueOf(SCRIPT_ID)), anyString(),
                    eq(String.valueOf(SIGNATURE_DEMOGRAPHIC_NO))));
        }
    }

    @Test
    @DisplayName("should accept a 10-digit script id the page is able to emit")
    void shouldAcceptScriptId_withTenDigits() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        // ViewScript2's firstValidScriptId emits any 1-10 digit id that parses to a positive int, so
        // a 9-digit cap here would reject a legitimate high script number and silently leave the
        // drawn signature unlinked while the page reported success.
        int tenDigitScript = 1234567890;
        io.github.carlos_emr.carlos.commn.model.Prescription target =
                new io.github.carlos_emr.carlos.commn.model.Prescription();
        target.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        target.setProviderNo("999998");
        when(mockPrescriptionManager.getPrescription(any(), eq(tenDigitScript))).thenReturn(target);
        when(mockPrescriptionManager.setPrescriptionSignature(any(), eq(tenDigitScript), any())).thenReturn(true);
        request.setParameter("scriptId", String.valueOf(tenDigitScript));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isEqualTo("written");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(mockPrescriptionManager).setPrescriptionSignature(mockLoggedInInfo, tenDigitScript, SIGNATURE_ID);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"missing", "wrong-module", "wrong-patient", "null-module", "null-patient"})
    @DisplayName("should independently reject missing or incorrectly bound signature metadata")
    void shouldRejectInvalidSignatureMetadata_withoutWriting(String scenario) throws Exception {
        DigitalSignature signature = new DigitalSignature();
        signature.setProviderNo("999998");
        signature.setDemographicId("null-patient".equals(scenario) ? null
                : "wrong-patient".equals(scenario) ? SIGNATURE_DEMOGRAPHIC_NO + 1 : SIGNATURE_DEMOGRAPHIC_NO);
        signature.setModuleType("null-module".equals(scenario) ? null
                : "wrong-module".equals(scenario) ? ModuleType.CONSULTATION
                        : ModuleType.PRESCRIPTION);
        when(mockDigitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID))
                .thenReturn("missing".equals(scenario) ? null : signature);
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        assertThat(action.saveDigitalSignature(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isNull();
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject a 10-digit script id that overflows an int")
    void shouldRejectScriptId_whenTenDigitsOverflowInt() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        // 9999999999 matches the widened digit pattern but does not fit an int; it must be a 400
        // like any other malformed id, never a NumberFormatException escaping as a 500.
        request.setParameter("scriptId", "9999999999");
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should accept the maximum signed-int digital signature id")
    void shouldAcceptDigitalSignatureId_atSignedIntMaximum() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        int tenDigitSignatureId = Integer.MAX_VALUE;
        DigitalSignature signature = new DigitalSignature();
        signature.setProviderNo("999998");
        signature.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        signature.setModuleType(ModuleType.PRESCRIPTION);
        when(mockDigitalSignatureManager.getDigitalSignatureMetadata(tenDigitSignatureId)).thenReturn(signature);
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(tenDigitSignatureId));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isEqualTo("written");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(mockPrescriptionManager)
                .setPrescriptionSignature(mockLoggedInInfo, SCRIPT_ID, tenDigitSignatureId);
    }

    @Test
    @DisplayName("should reject the first digital signature id above the signed-int range")
    void shouldRejectDigitalSignatureId_aboveSignedIntMaximum() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", "2147483648");

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockDigitalSignatureManager, never()).getDigitalSignatureMetadata(any(Integer.class));
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should report not found when the prescription row does not exist")
    void shouldReturnNotFound_whenPrescriptionMissing() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        when(mockPrescriptionManager.setPrescriptionSignature(mockLoggedInInfo, SCRIPT_ID, SIGNATURE_ID)).thenReturn(false);

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    @DisplayName("should clear the prescription signature when signature id is absent")
    void shouldClearPrescriptionSignature_whenSignatureIdIsAbsent() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("X-Carlos-Signature-Write")).isEqualTo("written");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        verify(mockPrescriptionManager).setPrescriptionSignature(mockLoggedInInfo, SCRIPT_ID, null);
    }

    @Test
    @DisplayName("should refuse to touch a prescription belonging to a patient the caller cannot write")
    void shouldRefuseSignatureUpdate_whenPrescriptionBelongsToAnotherPatient() {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        // Global _rx write is held (stubbed in setUp) but the right for THIS prescription's patient
        // is not: script ids are small sequential integers, so without the patient-scoped re-check a
        // caller could walk them and sign any patient's prescription.
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"),
                eq(SIGNATURE_DEMOGRAPHIC_NO))).thenReturn(false);

        assertThatThrownBy(() -> action.saveDigitalSignature(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_rx");

        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject a signature captured by another provider")
    void shouldRejectSignature_whenItBelongsToAnotherProvider() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        DigitalSignature foreignSignature = new DigitalSignature();
        foreignSignature.setProviderNo("888888");
        foreignSignature.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        foreignSignature.setModuleType(ModuleType.PRESCRIPTION);
        when(mockDigitalSignatureManager.getDigitalSignatureMetadata(SIGNATURE_ID))
                .thenReturn(foreignSignature);

        assertThat(action.saveDigitalSignature(request, response)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject signature replay by a covering provider")
    void shouldRejectSignatureReplay_whenCallerIsNotPrescriber() {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        io.github.carlos_emr.carlos.commn.model.Prescription target =
                new io.github.carlos_emr.carlos.commn.model.Prescription();
        target.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        target.setProviderNo("111111");
        when(mockPrescriptionManager.getPrescription(any(), eq(SCRIPT_ID))).thenReturn(target);

        assertThatThrownBy(() -> action.saveDigitalSignature(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_rx)");

        verify(mockDigitalSignatureManager, never()).getDigitalSignatureMetadata(any(Integer.class));
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject clearing another prescriber's signature")
    void shouldRejectSignatureClear_whenCallerIsNotPrescriber() {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        io.github.carlos_emr.carlos.commn.model.Prescription target =
                new io.github.carlos_emr.carlos.commn.model.Prescription();
        target.setDemographicId(SIGNATURE_DEMOGRAPHIC_NO);
        target.setProviderNo("111111");
        when(mockPrescriptionManager.getPrescription(any(), eq(SCRIPT_ID))).thenReturn(target);

        assertThatThrownBy(() -> action.saveDigitalSignature(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing required sec object (_rx)");

        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should report not found when the script id resolves to no prescription")
    void shouldReturnNotFound_whenScriptIdResolvesToNothing() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));
        when(mockPrescriptionManager.getPrescription(any(), eq(SCRIPT_ID))).thenReturn(null);

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject malformed digital signature ids")
    void shouldRejectMalformedDigitalSignature_whenIdIsMalformed() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", "7<script>");

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should reject malformed prescription script ids")
    void shouldRejectMalformedScriptId_whenIdIsMalformed() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptId", "../123");
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }

    @Test
    @DisplayName("should refuse the signature when the window's patient has no open Rx session")
    void shouldReturnConflict_whenPrescriptionSessionIsMissing() throws Exception {
        request.setParameter("demographicNo", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.getSession().removeAttribute(RxSessionBeanResolver.BEANS_ATTRIBUTE);
        request.setParameter("scriptId", String.valueOf(SCRIPT_ID));
        request.setParameter("digitalSignatureId", String.valueOf(SIGNATURE_ID));

        String result = action.saveDigitalSignature(request, response);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verify(mockPrescriptionManager, never()).setPrescriptionSignature(any(), any(Integer.class), any());
    }
    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a non-POST legacy reprint before any lookup")
    void shouldRejectNonPost_beforeLegacyReprint(String httpMethod) throws Exception {
        // reprint() records a print on the script and puts the patient into reprint mode (#3908).
        request.setMethod(httpMethod);
        request.setParameter("demographicNo", "1");
        RxRePrescribeController legacyReprint = newController(RxRePrescribeController.class);

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class);
             MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(PageRequests.answer(legacyReprint, "rePrescribe", mockSecurityInfoManager, request, response, "12")).isEqualTo(PageSupport.NONE);
            assertThat(data.constructed()).isEmpty();
            verifyNoInteractions(mockPrescriptionManager, mockDigitalSignatureManager);
            audit.verifyNoInteractions();
        }

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), isNull());
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}: {1}")
    @org.junit.jupiter.params.provider.CsvSource({
            "reprint, missing", "reprint2, missing", "reprint, empty", "reprint2, empty",
            "reprint, malformed", "reprint2, malformed", "reprint, unopened", "reprint2, unopened",
            "reprint, conflicting", "reprint2, conflicting"
    })
    @DisplayName("should refuse an unbound reprint before loading or changing print history")
    void shouldRejectReprint_whenPatientBindingIsUnresolved(String method, String binding) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull()))
                .thenReturn(true);
        request.setParameter("method", method);
        request.setParameter("scriptNo", "12");
        switch (binding) {
            case "empty" -> request.setParameter("demographicNo", "");
            case "malformed" -> request.setParameter("demographicNo", "invalid");
            case "unopened" -> request.setParameter("demographicNo", "9999");
            case "conflicting" -> {
                request.setParameter("demographicNo", "1");
                request.setParameter("demographic_no", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
            }
            default -> request.removeParameter("demographicNo");
        }
        RxSessionBean originalReprint = new RxSessionBean();
        originalReprint.setDemographicNo(1);
        RxReprintWorkspace.Entry original = RxReprintWorkspace.store(request.getSession(), originalReprint, "previous");

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class);
             MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(action.execute(request, response, "12")).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(data.constructed()).isEmpty();
            assertThat(RxReprintWorkspace.find(request.getSession(), 1)).isSameAs(original);
            assertThat(RxReprintWorkspace.find(request.getSession(), SIGNATURE_DEMOGRAPHIC_NO)).isNull();
            audit.verifyNoInteractions();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}: {1}")
    @org.junit.jupiter.params.provider.CsvSource({
            "reprint, global write", "reprint2, global write",
            "reprint, patient write", "reprint2, patient write",
            "reprint, record access", "reprint2, record access"
    })
    @DisplayName("should refuse reprint audit writes before any lookup when write access is missing")
    void shouldRejectReprint_whenWriteAccessIsDenied(String method, String denied) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        if ("global write".equals(denied)) {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), isNull())).thenReturn(false);
        } else if ("patient write".equals(denied)) {
            when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), eq(SIGNATURE_DEMOGRAPHIC_NO)))
                    .thenReturn(false);
        } else {
            when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), eq(SIGNATURE_DEMOGRAPHIC_NO)))
                    .thenReturn(false);
        }
        request.setParameter("method", method);
        request.setParameter("demographic_no", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("drugList", "12");
        request.setParameter("scriptNo", "12");
        RxSessionBean originalBean = new RxSessionBean();
        originalBean.setDemographicNo(SIGNATURE_DEMOGRAPHIC_NO);
        RxReprintWorkspace.Entry original = RxReprintWorkspace.store(request.getSession(), originalBean, "previous");

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class);
             MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThatThrownBy(() -> PageRequests.answer(action, "rePrescribe", mockSecurityInfoManager, request, response)).isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_rx)");

            assertThat(data.constructed()).isEmpty();
            assertThat(RxReprintWorkspace.find(request.getSession(), SIGNATURE_DEMOGRAPHIC_NO)).isSameAs(original);
            assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
            verifyNoInteractions(mockPrescriptionManager, mockDigitalSignatureManager);
            audit.verifyNoInteractions();
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"reprint", "reprint2"})
    @DisplayName("should require write on the named patient even when another patient is active")
    void shouldLoadNamedPatient_whenWritePrivilegeIsGranted(String method) throws Exception {
        request.setParameter("method", method);
        request.setParameter("demographic_no", String.valueOf(SIGNATURE_DEMOGRAPHIC_NO));
        request.setParameter("scriptNo", "12");
        // Read permission on the active patient cannot authorize a write to the named patient.
        when(mockSecurityInfoManager.hasPrivilege(any(), eq("_rx"), eq("w"), eq(1))).thenReturn(false);

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            assertThat(action.execute(request, response, "12")).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(data.constructed()).hasSize(1);
            verify(data.constructed().getFirst()).getPrescriptionsByScriptNo(12, SIGNATURE_DEMOGRAPHIC_NO);
            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "w", SIGNATURE_DEMOGRAPHIC_NO);
            verify(mockSecurityInfoManager, never()).hasPrivilege(any(), eq("_rx"), anyString(), eq(1));
        }
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should answer 404 and open no reprint when reprint2 names a script that is not the patient's")
    void shouldRejectReprint2_whenScriptIsNotThePatients() throws Exception {
        // getPrescriptionsByScriptNo is scoped to the patient: an empty answer means the script
        // is another patient's or does not exist. The comment must not be read and no (empty)
        // reprint entry stored under this patient (#3908).
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("method", "reprint2");
        request.setParameter("demographicNo", "1");
        request.setParameter("scriptNo", "12");
        try (var _ = org.mockito.Mockito.mockConstruction(
                RxPrescriptionData.class, (mock, context) ->
                        when(mock.getPrescriptionsByScriptNo(12, 1)).thenReturn(new java.util.ArrayList<>()))) {
            assertThat(newController(RxRePrescribeController.class).execute(request, response, null)).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
    }

    @org.junit.jupiter.api.Test
    @DisplayName("should answer 404 and open no reprint when the legacy reprint names a script that is not the patient's")
    void shouldRejectLegacyReprint_whenScriptIsNotThePatients() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("demographicNo", "1");
        RxRePrescribeController legacyReprint = newController(RxRePrescribeController.class);
        try (var _ = org.mockito.Mockito.mockConstruction(
                RxPrescriptionData.class, (mock, context) ->
                        when(mock.getPrescriptionsByScriptNo(12, 1)).thenReturn(new java.util.ArrayList<>()))) {
            assertThat(legacyReprint.execute(request, response, "12")).isEqualTo(PageSupport.NONE);
        }

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}")
    @org.junit.jupiter.params.provider.ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse a non-POST reprint2 before any lookup")
    void shouldRejectNonPost_beforeReprint2(String httpMethod) throws Exception {
        // reprint2() records a print on the script and puts the patient into reprint mode (#3908).
        request.setMethod(httpMethod);
        request.setParameter("method", "reprint2");
        request.setParameter("demographicNo", "1");
        request.setParameter("scriptNo", "12");

        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class);
             MockedStatic<LogAction> audit = mockStatic(LogAction.class)) {
            assertThat(PageRequests.answer(newController(RxRePrescribeController.class), "rePrescribe", mockSecurityInfoManager, request, response, null)).isEqualTo(PageSupport.NONE);
            assertThat(data.constructed()).isEmpty();
            verifyNoInteractions(mockPrescriptionManager, mockDigitalSignatureManager);
            audit.verifyNoInteractions();
        }

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
        verify(mockSecurityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), isNull());
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "drugList={0}")
    @org.junit.jupiter.params.provider.NullSource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"", "abc", "-1", "12;drop", "1234567890"})
    @DisplayName("should answer 400 for a malformed legacy reprint script number")
    void shouldRejectMalformedScriptNo_beforeLegacyReprint(String drugList) throws Exception {
        request.setParameter("demographicNo", "1");
        RxRePrescribeController legacyReprint = newController(RxRePrescribeController.class);

        assertThat(legacyReprint.execute(request, response, drugList)).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(RxReprintWorkspace.isReprinting(request.getSession(), 1)).isFalse();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"reprint, true", "reprint2, true", "reprint2, false"})
    void shouldOnlyAuditARead_whenViewingVoidedCarlosRxHistory(String method, boolean voided) throws Exception {
        request.setAttribute(io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter.class.getName(), Boolean.TRUE);
        request.setParameter("demographicNo", "1");
        request.setParameter("scriptNo", "12");
        request.setParameter("method", method);
        var first = org.mockito.Mockito.spy(new RxPrescriptionData.Prescription(5, "999998", 1));
        var second = org.mockito.Mockito.spy(new RxPrescriptionData.Prescription(6, "999998", 1));
        org.mockito.Mockito.doReturn(voided).when(first).isVoidedOrSuperseded();
        org.mockito.Mockito.doReturn(true).when(second).Print(mockLoggedInInfo);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.getPrescriptionsByScriptNo(12, 1)).thenReturn(java.util.List.of(first, second)));
             var audit = mockStatic(LogAction.class)) {
            action.execute(request, response, "12");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(RxReprintWorkspace.find(request.getSession(), 1).bean().getStash()).containsExactly(first, second);
            verify(first, never()).Print(any());
            verify(second, org.mockito.Mockito.times(voided ? 0 : 1)).Print(mockLoggedInInfo);
            audit.verify(() -> LogAction.addLog("999998", voided ? LogConst.READ : LogConst.REPRINT,
                    LogConst.CON_PRESCRIPTION, "12", "127.0.0.1", "1", "drugIds=5,6"));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"reprint", "reprint2"})
    @DisplayName("should preserve both saved lines when the same drug has different instructions")
    void shouldPreserveDuplicateSavedDrugs_whenReprinting(String method) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("demographicNo", "1");
        request.setParameter("scriptNo", "12");
        request.setParameter("method", method);
        var first = org.mockito.Mockito.spy(new RxPrescriptionData.Prescription(5, "999998", 1));
        var second = org.mockito.Mockito.spy(new RxPrescriptionData.Prescription(6, "999998", 1));
        for (var drug : java.util.List.of(first, second)) {
            drug.setBrandName("Same product");
            drug.setGCN_SEQNO("123");
            drug.setScript_no("12");
            org.mockito.Mockito.doReturn(true).when(drug).Print(mockLoggedInInfo);
        }
        first.setSpecial("Take twice daily");
        second.setSpecial("Then take once daily");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class,
                (mock, context) -> when(mock.getPrescriptionsByScriptNo(12, 1)).thenReturn(java.util.List.of(first, second)));
             var audit = mockStatic(LogAction.class)) {
            action.execute(request, response, "12");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(RxReprintWorkspace.find(request.getSession(), 1).bean().getStash()).containsExactly(first, second);
            verify(first, never()).Print(any());
            verify(second).Print(mockLoggedInInfo);
            verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_rx", "w", 1);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "saveReRxDrugIdToStash, enteredInError",
            "represcribe2, deleted",
            "represcribeMultiple, prescribingError",
            "represcribe, cds:Nullified",
            "represcribeMultiple, Nullified",
            "represcribeMultiple, " + Drug.ARCHIVED_REASON_LT_ENABLED
    })
    void shouldRefuseVoidedOrdersBeforeStagingAnyRenewal(String method, String correction) throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugId", "6");
        request.setParameter("drugIds", "5,6");
        Drug valid = renewalSource(5);
        Drug voided = renewalSource(6);
        if ("Nullified".equals(correction)) {
            voided.setRxStatus(correction);
        } else {
            voided.setArchived(true);
            voided.setArchivedReason(correction);
        }
        var drugs = mock(DrugDao.class);
        replaceSpringUtilsBean(DrugDao.class, drugs);
        when(drugs.find(6)).thenReturn(voided);
        when(drugs.findSelectedForPatient(1, java.util.List.of(5, 6))).thenReturn(java.util.List.of(valid, voided));
        String result = switch (method) {
            case "saveReRxDrugIdToStash" -> action.saveReRxDrugIdToStash(request, response);
            case "represcribe2" -> action.represcribe2(request, response);
            case "represcribe" -> action.represcribe(request, response, "5,6");
            default -> action.represcribeMultiple(request, response);
        };
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("voided-order");
        var bean = RxSessionBeanResolver.find(request.getSession(), 1);
        assertThat(bean.getStashSize()).isZero();
        assertThat(bean.getReRxDrugIdList()).isEmpty();
    }

    @Test
    void shouldRefuseTheLongTermBatch_whenAnOrderWasCorrectedAfterListing() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("demoNo", "1");
        var listed = renewalSource(6);
        listed.setLongTerm(true);
        var manager = mock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        when(manager.getCurrentPrescriptions(1)).thenReturn(java.util.List.of(listed));
        var corrected = renewalSource(6);
        corrected.setArchived(true);
        corrected.setArchivedReason("enteredInError");
        var drugs = mock(DrugDao.class);
        when(drugs.findSelectedForPatient(1, java.util.List.of(6))).thenReturn(java.util.List.of(corrected));
        replaceSpringUtilsBean(DrugDao.class, drugs);
        action = newController(RxRePrescribeController.class, manager);

        assertThat(action.repcbAllLongTerm(request, response)).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("voided-order");
        assertThat(RxSessionBeanResolver.find(request.getSession(), 1).getStashSize()).isZero();
    }

    @Test
    void shouldAllowRenewalOfExpiredAndDiscontinuedCourses() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5,6");
        Drug expired = renewalSource(5);
        expired.setEndDate(java.sql.Date.valueOf("2001-01-01"));
        Drug stopped = renewalSource(6);
        stopped.setArchived(true);
        stopped.setArchivedReason(Drug.DOSE_CHANGE);
        stopped.setArchivedDate(java.sql.Date.valueOf("2001-01-01"));
        var drugs = mock(DrugDao.class);
        replaceSpringUtilsBean(DrugDao.class, drugs);
        when(drugs.findSelectedForPatient(1, java.util.List.of(5, 6))).thenReturn(java.util.List.of(expired, stopped));

        assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");
        assertThat(RxSessionBeanResolver.find(request.getSession(), 1).getReRxDrugIdList()).containsExactly("5", "6");
    }

    private static Drug renewalSource(int id) {
        Drug drug = new Drug();
        drug.setId(id);
        drug.setDemographicId(1);
        drug.setProviderNo("999998");
        drug.setBrandName("Synthetic product " + id);
        drug.setSpecial("Take one daily");
        drug.setQuantity("30");
        drug.setRepeat(0);
        return drug;
    }

    @Test
    @DisplayName("should flag a historical dispensing conflict before staging any renewal")
    void shouldFlagConflictingHistoricalDispensingBeforeStagingAnyRenewal() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5,6");
        var valid = new RxPrescriptionData.Prescription(5, "999998", 1);
        var conflict = new RxPrescriptionData.Prescription(6, "999998", 1);
        conflict.setQuantity("3");
        conflict.setUnitName("bottles");
        conflict.setSpecial("Take as directed\nQty:2 bottles Repeats:0");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getPrescriptionIfPresent(5)).thenReturn(valid);
            when(mock.getPrescriptionIfPresent(6)).thenReturn(conflict);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(5, valid, 6, conflict));
        })) {
            assertThat(action.represcribeMultiple(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getErrorMessage()).contains("written dispensing instructions");
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dispensing");
            verify(data.constructed().getFirst(), never()).newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Prescription.class));
        }
    }

    @Test
    void shouldKeepTheWholeRenewalBatchUnstaged_whenHistoricalDoseBoundsAreReversed() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugIds", "5,6");
        var valid = new RxPrescriptionData.Prescription(5, "999998", 1);
        var reversed = new RxPrescriptionData.Prescription(6, "999998", 1);
        reversed.setTakeMin(3f);
        reversed.setTakeMax(2f);
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
            when(mock.getPrescriptionIfPresent(5)).thenReturn(valid);
            when(mock.getPrescriptionIfPresent(6)).thenReturn(reversed);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(5, valid, 6, reversed));
        })) {
            assertThat(action.represcribeMultiple(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getHeader("X-Carlos-Rx-Review")).isEqualTo("dose-range");
            verify(data.constructed().getFirst(), never()).newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Prescription.class));
        }
    }

    @Test
    @DisplayName("should report a deleted history drug without changing the patient's draft")
    void shouldReturnNotFound_whenHistoryDrugWasDeleted() throws Exception {
        request.setParameter("demographicNo", "1");
        request.setParameter("drugId", "27");
        try (var data = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class)) {
            assertThat(action.saveReRxDrugIdToStash(request, response)).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(404);
            verify(data.constructed().getFirst()).getPrescriptionIfPresent(27);
            verify(data.constructed().getFirst(), never()).newPrescription(anyString(), anyInt(), any(RxPrescriptionData.Prescription.class));
        }
    }

    @Test
    @DisplayName("should preserve the requested patient workspace when opening the prescribing view")
    void shouldPreserveNamedDraft_whenOpeningPrescribingView() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("demographicNo", "1");
        RxSessionBean expected = RxSessionBeanResolver.find(request.getSession(), 1);
        assertThat(action.viewPrescribing(request, response)).isEqualTo(PageSupport.SUCCESS);
        assertThat(RxSessionBeanResolver.resolve(request)).isSameAs(expected);
    }

    @org.junit.jupiter.params.ParameterizedTest(name = "{0}: {1} ({2}) -> {3} ({4})")
    @org.junit.jupiter.params.provider.CsvSource(nullValues = "NULL", value = {
            "represcribe2, 1/2, bottle, 1/2, bottle",
            "represcribe2, 1.0E7, units, 10000000, units",
            "represcribe2, 30.0, NULL, 30, NULL",
            "represcribe2, 2.5 mL, NULL, 2.5, mL",
            "represcribe2, 100 mL, mL, 100, mL",
            "saveReRxDrugIdToStash, 1/2, bottle, 1/2, bottle",
            "represcribeMultiple, 1/2, bottle, 1/2, bottle",
            "repcbAllLongTerm, 1/2, bottle, 1/2, bottle",
            "legacy, 30.0, NULL, 30, NULL"
    })
    @DisplayName("should normalize carried quantity without corrupting fractions or clobbering stored unitName on ReRx")
    void shouldNormalizeCarriedQuantityWithoutCorruption_whenStagingReRx(String mode, String quantity, String unitName,
                                                                         String expectedQuantity, String expectedUnit) throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), isNull())).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_rx"), eq("w"), eq(1))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(1))).thenReturn(true);
        request.setParameter("demographicNo", "1");
        request.setParameter("demoNo", "1");
        request.setParameter("drugId", "42");
        request.setParameter("drugIds", "42");
        RxPrescriptionData.Prescription source = new RxPrescriptionData.Prescription(42, "999998", 1);
        source.setBrandName("Synthetic Drug");
        source.setSpecial("Synthetic Drug\nTake 1 daily\nQty:" + quantity + (unitName == null ? "" : " " + unitName) + " Repeats:0");
        source.setQuantity(quantity);
        source.setUnitName(unitName);
        source.setRepeat(0);

        RxPrescriptionData.Prescription copy = new RxPrescriptionData.Prescription(0, "999998", 1);
        copy.setBrandName(source.getBrandName());
        copy.setSpecial(source.getSpecial());
        copy.setQuantity(source.getQuantity());
        copy.setUnitName(source.getUnitName());
        copy.setRepeat(source.getRepeat());

        io.github.carlos_emr.carlos.commn.model.Drug longTerm = new io.github.carlos_emr.carlos.commn.model.Drug();
        longTerm.setId(42);
        longTerm.setDemographicId(1);
        longTerm.setLongTerm(true);
        source.setLongTerm(true);
        var stopped = new io.github.carlos_emr.carlos.commn.model.Drug();
        stopped.setId(43);
        stopped.setDemographicId(1);
        stopped.setLongTerm(true);
        stopped.setRxStatus("Suspended");
        io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager caseManagementManager =
                mock(io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class);
        var linked = new io.github.carlos_emr.carlos.commn.model.Drug();
        linked.setId(44);
        linked.setDemographicId(2);
        linked.setLongTerm(true);
        when(caseManagementManager.getCurrentPrescriptions(1)).thenReturn(java.util.List.of(stopped, linked, longTerm));
        action = newController(RxRePrescribeController.class, caseManagementManager);

        try (var _ = org.mockito.Mockito.mockConstruction(RxPrescriptionData.class, (mock, context) -> {
                 when(mock.getPrescription(42)).thenReturn(source);
                 when(mock.getPrescriptionIfPresent(42)).thenReturn(source);
            when(mock.getRenewalSelection(org.mockito.ArgumentMatchers.anyInt(), any())).thenReturn(java.util.Map.of(42, source));
                 when(mock.newPrescription(anyString(), eq(1), eq(source))).thenReturn(copy);
                 when(mock.getCurrentATCCodesByPatient(anyInt())).thenReturn(new java.util.Vector<>());
                 when(mock.getCurrentRegionalIdentifiersCodesByPatient(anyInt())).thenReturn(new java.util.ArrayList<>());
             });
             var util = mockStatic(io.github.carlos_emr.carlos.prescript.util.RxUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS);
             var _ = mockStatic(LogAction.class)) {
            util.when(() -> io.github.carlos_emr.carlos.prescript.util.RxUtil.checkDiscontinuedBefore(any())).thenReturn(false);
            switch (mode) {
                case "represcribe2" -> assertThat(action.represcribe2(request, response)).isEqualTo("represcribe");
                case "saveReRxDrugIdToStash" -> assertThat(action.saveReRxDrugIdToStash(request, response)).isNull();
                case "represcribeMultiple" -> assertThat(action.represcribeMultiple(request, response)).isEqualTo("represcribe");
                case "repcbAllLongTerm" -> assertThat(action.repcbAllLongTerm(request, response)).isEqualTo("repcbLongTerm");
                case "legacy" -> {
                    assertThat(action.represcribe(request, response, "42")).isEqualTo("success");
                }
                default -> throw new AssertionError(mode);
            }
        }

        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(), 1);
        RxPrescriptionData.Prescription staged = bean.getStashItem(bean.getStashSize() - 1);
        if ("legacy".equals(mode)) assertThat(staged.getSpecial()).isEqualTo("Take 1 daily");
        assertThat(staged.getQuantity()).isEqualTo(expectedQuantity);
        assertThat(staged.getUnitName()).isEqualTo(expectedUnit);
    }

}
