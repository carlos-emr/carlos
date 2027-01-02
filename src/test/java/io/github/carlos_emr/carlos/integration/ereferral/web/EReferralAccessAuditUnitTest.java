/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralWorkflowService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;


/**
 * What the clinic's log says about who opened, printed or answered an eReferral, and who was refused.
 *
 * @since 2026-12-25
 */
@DisplayName("eReferral access audit")
@Tag("unit")
@Tag("ereferral")
class EReferralAccessAuditUnitTest extends CarlosUnitTestBase {

    private static final String REFERRAL = "FAKE-sr-1";
    private static final int PATIENT = 1001;

    enum Page {
        WORKQUEUE, DETAILS, PACKET, MESSAGE, REVOCATION, CONVERSION, CORRECTION, DECISION
    }

    private final LoggedInInfo clinician = new LoggedInInfo();
    private final EReferralRequest referral = referral(1L, REFERRAL, PATIENT);
    private IntegrationPages shown;
    private SecurityInfoManager security;
    private EReferralRequestDao requestDao;
    private EReferralCommunicationDao communicationDao;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        SecurityInfoManager.PrivilegeSnapshot everyChart = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(everyChart.hasPrivilegeOrThrow(any(), any(), any())).thenReturn(true);
        when(everyChart.isAllowedAccessToPatientRecord(any())).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenReturn(everyChart);
        requestDao = createAndRegisterMock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestId(REFERRAL)).thenReturn(Optional.of(referral));
        when(requestDao.findByFhirServiceRequestIdForUpdate(REFERRAL)).thenReturn(Optional.of(referral));
        when(requestDao.findForWorkqueue(any(), anyBoolean(), any(), any(), anyInt()))
                .thenReturn(List.of(referral, referral(2L, "FAKE-sr-2", 2002)));
        communicationDao = createAndRegisterMock(EReferralCommunicationDao.class);
        for (Class<?> unused : List.of(EReferralQuestionnaireResponseDao.class, EReferralMessageLogDao.class,
                DemographicDao.class, ConsultationRequestDao.class, EReferralConfigDao.class,
                EReferralRevocationService.class, EReferralWorkflowService.class,
                EReferralDirectMessagingService.class)) {
            createAndRegisterMock(unused);
        }
        CaseManagementManager programs = createAndRegisterMock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        registerMock(SdcQuestionnaireService.class, new SdcQuestionnaireService());
        registerMock(EReferralPdfComposer.class, new EReferralPdfComposer());
        clinician.setLoggedInProvider(new Provider("999998"));
    }

    @ParameterizedTest
    @CsvSource({"DETAILS, read, details", "PACKET, read, pdf packet", "MESSAGE, add, message"})
    @DisplayName("should say who opened, printed or answered which referral of which patient")
    void shouldRecordAccess_whenReferralIsOpened(Page page, String action, String done) throws Exception {
        open(page, REFERRAL);

        assertRecorded(action, REFERRAL, "1001", done);
    }

    @Test
    @DisplayName("should write one entry for the list, with every referral and patient that it shows")
    void shouldRecordShownReferrals_whenWorkqueueIsOpened() throws Exception {
        open(Page.WORKQUEUE, null);

        // One entry per patient would push out the patients the clinician really worked with last.
        assertRecorded("read", null, null, "workqueue: FAKE-sr-1 (patient 1001), FAKE-sr-2 (patient 2002)");
    }

    @Test
    @DisplayName("should send no PDF when its entry could not be written")
    void shouldSendNoPdf_whenAccessCannotBeRecorded() throws Exception {
        open(Page.PACKET, REFERRAL);
        assertThat(shown.response().getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        assertThat(shown.response().getContentAsByteArray()).isNotEmpty();

        logActionMock.when(() -> LogAction.addLogSynchronousInNewTransaction(
                        any(LoggedInInfo.class), eq("read"), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("FAKE no log"));
        open(Page.PACKET, REFERRAL);

        assertThat(shown.response().getStatus()).isEqualTo(500);
        assertThat(shown.response().getHeader("Content-Disposition")).isNull();
        assertThat(shown.response().getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"DETAILS, details", "PACKET, pdf packet", "MESSAGE, message", "REVOCATION, revocation",
        "CONVERSION, conversion to a referral", "CORRECTION, correction", "DECISION, correction"})
    @DisplayName("should record who was refused because the patient's chart is closed to them")
    void shouldRecordRefusal_whenChartIsClosed(Page page, String wanted) throws Exception {
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        open(page, REFERRAL);

        assertThat(shown.refusal()).isEqualTo("missing required sec object (_demographic)");

        assertRecorded("no right", REFERRAL, "1001", wanted + ": _demographic");
        verify(communicationDao, never()).persist(any());
    }

    @Test
    @DisplayName("should record who was refused the list of a patient whose chart is closed to them")
    void shouldRecordRefusal_whenWorkqueueIsForClosedChart() throws Exception {
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        run(Page.WORKQUEUE, null, "1001");

        assertThat(shown.refusal()).isEqualTo("missing required sec object (_demographic)");

        assertRecorded("no right", null, "1001", "workqueue: _demographic");
    }

    @ParameterizedTest
    @CsvSource({"WORKQUEUE, workqueue, _con", "DETAILS, details, _con", "PACKET, pdf packet, _con",
        "MESSAGE, message, _con"})
    @DisplayName("should record who was refused because their role does not have the right")
    void shouldRecordRefusal_whenRoleHasNoRight(Page page, String wanted, String right) throws Exception {
        when(security.hasPrivilege(any(), eq("_con"), anyString(), isNull())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_ereferral"), anyString(), isNull())).thenReturn(false);
        String asked = page == Page.WORKQUEUE ? null : REFERRAL;

        open(page, asked);

        assertThat(shown.refusal()).isEqualTo("missing required sec object (_con/_ereferral)");

        assertRecorded("no right", asked, null, wanted + ": _con/_ereferral");
    }

    @ParameterizedTest
    @CsvSource({"PACKET, pdf packet, 410", "MESSAGE, message, 409"})
    @DisplayName("should record a refusal because the referral was revoked")
    void shouldRecordRefusal_whenReferralIsRevoked(Page page, String wanted, int status) throws Exception {
        referral.setRevoked(true);

        open(page, REFERRAL);

        assertThat(shown.response().getStatus()).isEqualTo(status);
        assertRecorded("refused", REFERRAL, "1001", wanted + ": revoked");
    }

    @ParameterizedTest
    @CsvSource({"PACKET, pdf packet", "MESSAGE, message"})
    @DisplayName("should enforce patient chart access before returning revoked status")
    void shouldRefuseClosedChartBeforeRevokedStatus_onRevokedReferral(Page page, String wanted) throws Exception {
        referral.setRevoked(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        open(page, REFERRAL);

        assertThat(shown.refusal()).isEqualTo("missing required sec object (_demographic)");

        assertRecorded("no right", REFERRAL, "1001", wanted + ": _demographic");
        verify(communicationDao, never()).persist(any());
    }

    @Test
    @DisplayName("should keep typed text that is no referral id out of the log")
    void shouldLeaveIdOut_whenItIsNone() throws Exception {
        when(security.hasPrivilege(any(), eq("_con"), anyString(), isNull())).thenReturn(false);

        when(security.hasPrivilege(any(), eq("_ereferral"), anyString(), isNull())).thenReturn(false);
        open(Page.DETAILS, "FAKE-Doe, Jane\n1980");

        assertThat(shown.response().getStatus()).isEqualTo(403);

        assertRecorded("no right", null, null, "details: _con/_ereferral");
    }

    @Test
    @DisplayName("should shorten an id to what the log can hold, so that the entry is not lost")
    void shouldShortenId_whenItIsLongerThanTheLogHolds() throws Exception {
        String longId = "FAKE-" + "1234567890".repeat(12);
        when(requestDao.findByFhirServiceRequestId(longId)).thenReturn(Optional.of(referral(3L, longId, PATIENT)));

        open(Page.DETAILS, longId);

        assertRecorded("read", longId.substring(0, 80), "1001", "details");
    }

    /** Exactly one entry, and this one. */
    private void assertRecorded(String action, String referralId, String patient, String data) {
        logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(
                clinician, action, "ereferral", referralId, patient, data));
        logActionMock.verify(() -> LogAction.addLogSynchronousInNewTransaction(
                any(LoggedInInfo.class), any(), any(), any(), any(), any()), times(1));
    }

    private void open(Page page, String serviceRequestId) throws Exception {
        run(page, serviceRequestId, null);
    }

    private void run(Page page, String serviceRequestId, String patient) throws Exception {
        String id = "serviceRequestId";
        switch (page) {
            case WORKQUEUE -> on(EReferralWorkqueueController.class)
                    .get("/ereferral/viewWorkqueue", "demographicNo", patient);
            case DETAILS -> on(EReferralController.class).get("/ereferral/viewDetail", id, serviceRequestId);
            case PACKET -> on(EReferralController.class).get("/ereferral/printPacket", id, serviceRequestId);
            case MESSAGE -> change().post("/ereferral/sendMessage", id, serviceRequestId,
                    "messageText", "FAKE question to the specialist");
            case REVOCATION -> change().post("/ereferral/revokeRequest", id, serviceRequestId);
            case CONVERSION -> change().post("/ereferral/convertToReferral", id, serviceRequestId);
            case CORRECTION -> change().post("/ereferral/reconcileCorrection", id, serviceRequestId);
            case DECISION -> change().post("/ereferral/decideOnCorrection", id, serviceRequestId,
                    "decision", "keep", "correctionReceived", "2027-01-04T09:30");
        }
    }

    private IntegrationPages on(Class<?> controller, Object... collaborators) {
        shown = IntegrationPages.of(controller, security, collaborators).as(clinician);
        return shown;
    }

    private IntegrationPages change() {
        return on(EReferralWorkflowController.class, Clock.systemUTC());
    }

    private static EReferralRequest referral(Long id, String fhirId, int patient) {
        EReferralRequest referral = new EReferralRequest();
        referral.setId(id);
        referral.setFhirServiceRequestId(fhirId);
        referral.setDemographicNo(patient);
        referral.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        referral.setStatus("active");
        referral.setCreatedAt(LocalDateTime.of(2027, 1, 4, 9, 30));
        referral.setLastUpdateDate(LocalDateTime.of(2027, 1, 4, 9, 30));
        return referral;
    }
}
