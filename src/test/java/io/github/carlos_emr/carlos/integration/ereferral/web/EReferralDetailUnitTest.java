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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.IntegrationPages;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;


/**
 * Whose referral the details page says it is.
 *
 * @since 2026-12-24
 */
@DisplayName("eReferral details action")
@Tag("unit")
@Tag("ereferral")
class EReferralDetailUnitTest {

    private static final int PATIENT = 1001;

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final EReferralRequestDao requestDao = mock(EReferralRequestDao.class);
    private final DemographicDao demographicDao = mock(DemographicDao.class);
    private final EReferralConfigDao configDao = mock(EReferralConfigDao.class);
    private final EReferralRequest referral = new EReferralRequest();
    private IntegrationPages pages;

    @BeforeEach
    void openDetails() {
        referral.setId(1L);
        referral.setFhirServiceRequestId("FAKE-sr-1");
        referral.setDemographicNo(PATIENT);
        when(requestDao.findByFhirServiceRequestId("FAKE-sr-1")).thenReturn(Optional.of(referral));
        when(security.hasPrivilege(any(), eq("_con"), any(), eq((String) null))).thenReturn(true);
        CaseManagementManager programs = mock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(anyString(), anyString())).thenReturn(true);
        pages = IntegrationPages.of(EReferralController.class, security, requestDao,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                mock(EReferralMessageLogDao.class), demographicDao, configDao, new SdcQuestionnaireService(), programs);
    }

    @Test
    @DisplayName("should name the patient, also after the referral was revoked")
    void shouldNamePatient_whenReferralIsRevoked() throws Exception {
        referral.setRevoked(true);
        allowChart(true);
        Demographic patient = new Demographic();
        patient.setLastName("FAKE-DOE");
        patient.setFirstName("JANE");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("03");
        patient.setChartNo("FAKE-77");
        when(demographicDao.getDemographicById(PATIENT)).thenReturn(patient);

        open();

        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");

        assertThat(pages.attribute("ereferralPatient"))
                .isEqualTo(new EReferralPatientDto("FAKE-DOE, JANE", "1980-02-03", "FAKE-77"));
    }

    @Test
    @DisplayName("should open without a name when the patient record is missing")
    void shouldOpenWithoutName_whenPatientRecordIsMissing() throws Exception {
        allowChart(true);

        open();

        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");

        assertThat(pages.attribute("ereferralPatient")).isNull();
    }

    @Test
    @DisplayName("should read no name when the clinician may not open the chart")
    void shouldReadNoName_whenChartIsRefused() throws Exception {
        allowChart(false);

        open();

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_demographic)");
        verifyNoInteractions(demographicDao);
    }

    @ParameterizedTest(name = "messaging on: {0}, address: {1}")
    @CsvSource({"true, https://partner.example.test/fhir, true", "false, https://partner.example.test/fhir, false",
            "true, , false"})
    @DisplayName("should tell the page whether a message typed on it can leave CARLOS")
    void shouldTellWhetherMessagesAreDelivered_bySettings(boolean messagingOn, String address, boolean delivered)
            throws Exception {
        allowChart(true);
        EReferralConfig settings = new EReferralConfig();
        settings.setEnabled(true);
        settings.setDirectMessagingEnabled(messagingOn);
        settings.setPccgEndpointUrl(address);
        when(configDao.findSingleton()).thenReturn(Optional.of(settings));

        open();

        assertThat(pages.page()).isEqualTo("integration/ereferral/detail");

        assertThat(pages.attribute("ereferralMessagesDelivered")).isEqualTo(delivered);
    }

    @Test
    @DisplayName("should refuse details when patient-scoped _con privilege is denied")
    void shouldRefuseDetail_whenPatientScopedConsultationPrivilegeDenied() throws Exception {
        allowChart(true);
        when(security.hasPrivilege(any(), eq("_con"), eq("r"), eq(String.valueOf(PATIENT)))).thenReturn(false);

        open();

        assertThat(pages.refusal()).isEqualTo("missing required sec object (_con/_ereferral)");
        verifyNoInteractions(demographicDao);
    }

    private void allowChart(boolean allowed) {
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(String.valueOf(PATIENT))))
                .thenReturn(allowed);
        when(security.hasPrivilege(any(), eq("_con"), any(), eq(String.valueOf(PATIENT))))
                .thenReturn(allowed);
        when(security.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(allowed);
    }

    private void open() throws Exception {
        pages.get("/ereferral/viewDetail", "serviceRequestId", "FAKE-sr-1");
    }
}
