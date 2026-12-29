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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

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
        WORKQUEUE, DETAILS, PACKET, SUMMARY, MESSAGE
    }

    private final LoggedInInfo clinician = new LoggedInInfo();
    private final EReferralRequest referral = referral(1L, REFERRAL, PATIENT);
    private MockHttpServletResponse response;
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
        SmartFeatureAvailability availability = createAndRegisterMock(SmartFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        requestDao = createAndRegisterMock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestId(REFERRAL)).thenReturn(Optional.of(referral));
        when(requestDao.findByFhirServiceRequestIdForUpdate(REFERRAL)).thenReturn(Optional.of(referral));
        when(requestDao.findForWorkqueue(any(), anyBoolean(), any(), any(), anyInt()))
                .thenReturn(List.of(referral, referral(2L, "FAKE-sr-2", 2002)));
        communicationDao = createAndRegisterMock(EReferralCommunicationDao.class);
        for (Class<?> unused : List.of(EReferralQuestionnaireResponseDao.class, EReferralMessageLogDao.class,
                DemographicDao.class, ConsultationRequestDao.class, EReferralConfigDao.class,
                PlatformTransactionManager.class)) {
            createAndRegisterMock(unused);
        }
        CaseManagementManager programs = createAndRegisterMock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        registerMock(SdcQuestionnaireService.class, new SdcQuestionnaireService());
        registerMock(EReferralPdfComposer.class, new EReferralPdfComposer());
        clinician.setLoggedInProvider(new Provider("999998"));
    }

    @ParameterizedTest
    @CsvSource({"DETAILS, read, details", "PACKET, read, pdf packet", "SUMMARY, read, pdf summary",
        "MESSAGE, add, message"})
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
    @DisplayName("should have the entry written before the PDF leaves")
    void shouldRecordAccess_beforePdfIsSent() throws Exception {
        logActionMock.when(() -> LogAction.addLogSynchronousInNewTransaction(
                        any(LoggedInInfo.class), eq("read"), any(), any(), any(), any()))
                .thenAnswer(call -> {
                    assertThat(response.getContentAsByteArray()).isEmpty();
                    assertThat(response.isCommitted()).isFalse();
                    return null;
                });

        open(Page.PACKET, REFERRAL);

        assertThat(response.getContentAsByteArray()).isNotEmpty();
        assertRecorded("read", REFERRAL, "1001", "pdf packet");
    }

    @ParameterizedTest
    @CsvSource({"DETAILS, details", "PACKET, pdf packet", "SUMMARY, pdf summary", "MESSAGE, message"})
    @DisplayName("should record who was refused because the patient's chart is closed to them")
    void shouldRecordRefusal_whenChartIsClosed(Page page, String wanted) {
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> open(page, REFERRAL)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        assertRecorded("no right", REFERRAL, "1001", wanted + ": _demographic");
        verify(communicationDao, never()).persist(any());
    }

    @Test
    @DisplayName("should record who was refused the list of a patient whose chart is closed to them")
    void shouldRecordRefusal_whenWorkqueueIsForClosedChart() {
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> run(Page.WORKQUEUE, null, "1001")).isInstanceOf(SecurityException.class);

        assertRecorded("no right", null, "1001", "workqueue: _demographic");
    }

    @ParameterizedTest
    @CsvSource({"WORKQUEUE, workqueue, _con", "DETAILS, details, _con", "PACKET, pdf packet, _con",
        "SUMMARY, pdf summary, _ereferral", "MESSAGE, message, _con"})
    @DisplayName("should record who was refused because their role does not have the right")
    void shouldRecordRefusal_whenRoleHasNoRight(Page page, String wanted, String right) {
        when(security.hasPrivilege(any(), eq("_con"), anyString(), isNull())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_ereferral"), anyString(), isNull())).thenReturn(false);
        String asked = page == Page.WORKQUEUE ? null : REFERRAL;

        assertThatThrownBy(() -> open(page, asked)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_con/_ereferral)");

        assertRecorded("no right", asked, null, wanted + ": _con/_ereferral");
    }

    @ParameterizedTest
    @CsvSource({"PACKET, pdf packet, 410", "SUMMARY, pdf summary, 410", "MESSAGE, message, 409"})
    @DisplayName("should record a refusal because the referral was revoked")
    void shouldRecordRefusal_whenReferralIsRevoked(Page page, String wanted, int status) throws Exception {
        referral.setRevoked(true);

        open(page, REFERRAL);

        assertThat(response.getStatus()).isEqualTo(status);
        assertRecorded("refused", REFERRAL, "1001", wanted + ": revoked");
    }

    @ParameterizedTest
    @CsvSource({"PACKET, pdf packet", "SUMMARY, pdf summary", "MESSAGE, message"})
    @DisplayName("should enforce patient chart access before returning revoked status")
    void shouldRefuseClosedChartBeforeRevokedStatus_onRevokedReferral(Page page, String wanted) {
        referral.setRevoked(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(false);

        assertThatThrownBy(() -> open(page, REFERRAL)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        assertRecorded("no right", REFERRAL, "1001", wanted + ": _demographic");
        verify(communicationDao, never()).persist(any());
    }

    @Test
    @DisplayName("should keep typed text that is no referral id out of the log")
    void shouldLeaveIdOut_whenItIsNone() {
        when(security.hasPrivilege(any(), eq("_con"), anyString(), isNull())).thenReturn(false);

        when(security.hasPrivilege(any(), eq("_ereferral"), anyString(), isNull())).thenReturn(false);
        assertThatThrownBy(() -> open(Page.DETAILS, "FAKE-Doe, Jane\n1980")).isInstanceOf(SecurityException.class);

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
        MockHttpServletRequest request =
                new MockHttpServletRequest(page == Page.MESSAGE ? "POST" : "GET", "/carlos/ereferral/any");
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        response = new MockHttpServletResponse();
        switch (page) {
            case WORKQUEUE -> {
                var action = newController(ViewEReferralWorkqueueController.class);
                ViewEReferralWorkqueueForm form = new ViewEReferralWorkqueueForm();
                form.setDemographicNo(patient);
                action.execute(request, response, form);
            }
            case DETAILS -> {
                var action = newController(ViewEReferralDetailController.class);
                ViewEReferralDetailForm actionForm = new ViewEReferralDetailForm();
                actionForm.setServiceRequestId(serviceRequestId);
                action.execute(request, response, actionForm);
            }
            case PACKET -> {
                var action = newController(PrintEReferralPacketController.class);
                PrintEReferralPacketForm actionForm2 = new PrintEReferralPacketForm();
                actionForm2.setServiceRequestId(serviceRequestId);
                action.execute(request, response, actionForm2);
            }
            case SUMMARY -> {
                var action = newController(EReferralPdfDownloadController.class);
                EReferralPdfDownloadForm actionForm22 = new EReferralPdfDownloadForm();
                actionForm22.setServiceRequestId(serviceRequestId);
                action.execute(request, response, actionForm22);
            }
            case MESSAGE -> {
                var action = newController(SendEReferralMessageController.class, security, mockOf(SmartFeatureAvailability.class),
                        mockOf(EReferralConfigDao.class), requestDao, communicationDao,
                        mockOf(EReferralMessageLogDao.class), Clock.systemUTC());
                SendEReferralMessageForm actionForm222 = new SendEReferralMessageForm();
                actionForm222.setServiceRequestId(serviceRequestId);
                actionForm222.setMessageText("FAKE question to the specialist");
                action.execute(request, response, actionForm222);
            }
        }
    }

    private <T> T mockOf(Class<T> type) {
        return type.cast(mockedBeans.get(type));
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
