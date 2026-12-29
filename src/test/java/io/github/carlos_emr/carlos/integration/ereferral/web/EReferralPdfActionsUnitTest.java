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
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDao;
import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The two addresses that give an eReferral as a PDF: what the PDF holds.
 *
 * @since 2026-12-24
 */
@DisplayName("eReferral PDF actions")
@Tag("ereferral")
class EReferralPdfActionsUnitTest extends CarlosUnitTestBase {

    private static final String REFERRAL = "FAKE-sr-1";
    private static final int PATIENT = 1001;

    enum Pdf {
        PACKET, SUMMARY
    }

    private SecurityInfoManager security;
    private final EReferralRequest referral = new EReferralRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @BeforeEach
    void setUpReferral() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        CaseManagementManager programs = createAndRegisterMock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        SmartFeatureAvailability availability = createAndRegisterMock(SmartFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        referral.setId(1L);
        referral.setFhirServiceRequestId(REFERRAL);
        referral.setDemographicNo(PATIENT);
        referral.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        referral.setStatus("active");
        referral.setCreatedAt(LocalDateTime.of(2027, 1, 4, 9, 30));
        EReferralRequestDao requestDao = createAndRegisterMock(EReferralRequestDao.class);
        when(requestDao.findByFhirServiceRequestId(REFERRAL)).thenReturn(Optional.of(referral));
        createAndRegisterMock(EReferralQuestionnaireResponseDao.class);
        createAndRegisterMock(EReferralCommunicationDao.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(ConsultationRequestDao.class);
        registerMock(SdcQuestionnaireService.class, new SdcQuestionnaireService());
        registerMock(EReferralPdfComposer.class, new EReferralPdfComposer());

        LoggedInInfo clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/ereferral/printPacket");
        request.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        PageRequests.clear();
        PageRequests.request(request);
        PageRequests.response(response);
    }

    @AfterEach
    void clearActionContext() {
        PageRequests.clear();
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("should list no documents that wait for Ocean, which can belong to another referral")
    void shouldListNoOceanDocuments_whenPatientHasSomeWaiting(Pdf pdf) throws Exception {
        EReferAttachment ofAnotherReferral = new EReferAttachment(PATIENT);
        ofAnotherReferral.setAttachments(List.of(new EReferAttachmentData(ofAnotherReferral, 54321, "D")));
        EReferAttachmentDao batchDao = mock(EReferAttachmentDao.class);
        when(batchDao.getRecentByDemographic(any(), any())).thenReturn(ofAnotherReferral);
        registerMock(EReferAttachmentDao.class, batchDao);

        open(pdf, REFERRAL);

        assertThat(text()).contains(REFERRAL).doesNotContain("54321", "Attachment");
    }

    @ParameterizedTest
    @EnumSource
    @DisplayName("should catch malformed QuestionnaireResponse parser exceptions without leaking form PHI into logs")
    void shouldHandleMalformedQuestionnaireResponseSafely_withoutLeakingPhiToLogs(Pdf pdf) throws Exception {
        io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse badForm =
                new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse();
        badForm.setId(99L);
        badForm.setResponseJson("{not valid json FAKE-SENSITIVE-PATIENT-NOTE}");
        EReferralQuestionnaireResponseDao qrDao = mock(EReferralQuestionnaireResponseDao.class);
        when(qrDao.findByEReferralRequestId(1L)).thenReturn(List.of(badForm));
        registerMock(EReferralQuestionnaireResponseDao.class, qrDao);

        Class<?> loggerClass = pdf == Pdf.PACKET
                ? PrintEReferralPacketController.class : EReferralPdfDownloadController.class;
        try (io.github.carlos_emr.carlos.test.logging.LogCapture log =
                     io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(loggerClass)) {
            open(pdf, REFERRAL);

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsByteArray()).as("no incomplete PDF").isEmpty();
            assertThat(log.messages()).isNotEmpty();
            assertThat(log.messages()).noneMatch(msg -> msg.contains("FAKE-SENSITIVE-PATIENT-NOTE"));
        }
    }

    private void open(Pdf pdf, String serviceRequestId) throws Exception {
        if (pdf == Pdf.PACKET) {
            var action = newController(PrintEReferralPacketController.class);
            action.setServiceRequestId(serviceRequestId);
            assertThat(action.execute()).isEqualTo("none");
        } else {
            var action = newController(EReferralPdfDownloadController.class);
            action.setServiceRequestId(serviceRequestId);
            assertThat(action.execute()).isEqualTo("none");
        }
    }

    private String text() throws Exception {
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        StringBuilder text = new StringBuilder();
        try (PdfReader reader = new PdfReader(response.getContentAsByteArray())) {
            for (int page = 1; page <= reader.getNumberOfPages(); page++) {
                text.append(new PdfTextExtractor(reader).getTextFromPage(page)).append(' ');
            }
        }
        return text.toString().replaceAll("\\s+", " ");
    }
}
