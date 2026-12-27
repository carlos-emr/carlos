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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("FrmConsultantRecord Tests")
@Tag("unit")
@Tag("form")
class FrmConsultantRecordUnitTest extends CarlosUnitTestBase {

    private static final int TEST_DEMOGRAPHIC_NO = 123;

    private DemographicDao demographicDao;
    private ProviderDataDao providerDataDao;
    private ProfessionalSpecialistDao specialistDao;
    private ClinicalFormService service;

    @BeforeEach
    void setUpBeans() {
        registerMock(DemographicManager.class, mock(DemographicManager.class));
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));
        demographicDao = mock(DemographicDao.class);
        providerDataDao = mock(ProviderDataDao.class);
        specialistDao = mock(ProfessionalSpecialistDao.class);
        service = new ClinicalFormService(
                mock(ClinicalFormDao.class), mock(DemographicManager.class), mock(SecurityInfoManager.class),
                mock(ClinicDAO.class), providerDataDao, specialistDao, demographicDao,
                mock(ProgramDao.class), mock(AdmissionDao.class), mock(AllergyDao.class),
                mock(CaseManagementIssueDAO.class), mock(DrugDao.class));
        registerMock(ClinicalFormService.class, service);
    }

    @Nested
    @DisplayName("getInitRefDoc")
    class GetInitRefDoc {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {
                "<rdohip>123456",
                "<family_doc>Dr Smith</family_doc>",
                "</rdohip><rdohip>123456</rdohip>"
        })
        @DisplayName("should leave refdocno unset when family doctor is invalid")
        void shouldLeaveRefdocnoUnset_whenFamilyDoctorIsInvalid(String familyDoctor) throws Exception {
            Properties props = invokeGetInitRefDocWithFamilyDoctor(familyDoctor);

            assertThat(props).doesNotContainKey("refdocno");
        }

        @Test
        @DisplayName("should set refdocno when rdohip tag is present")
        void shouldSetRefdocno_whenRdohipTagIsPresent() throws Exception {
            Properties props = invokeGetInitRefDocWithFamilyDoctor("<rdohip>123456</rdohip>");

            assertThat(props).containsEntry("refdocno", "123456");
        }

        private Properties invokeGetInitRefDocWithFamilyDoctor(String familyDoctor) throws Exception {
            Demographic demo = new Demographic();
            demo.setDemographicNo(TEST_DEMOGRAPHIC_NO);
            demo.setFamilyDoctor(familyDoctor);
            when(demographicDao.getDemographicById(TEST_DEMOGRAPHIC_NO)).thenReturn(demo);

            return new FrmConsultantRecord().getInitRefDoc(new Properties(), TEST_DEMOGRAPHIC_NO);
        }
    }

    @Test
    @DisplayName("should format provider display name via JPA provider lookup")
    void shouldFormatProviderName_whenProviderExists() throws Exception {
        ProviderData provider = new ProviderData();
        provider.setFirstName("FAKE-First");
        provider.setLastName("FAKE-Last");
        when(providerDataDao.findByProviderNo("999998")).thenReturn(provider);

        assertThat(new FrmConsultantRecord().getProvName(999998)).isEqualTo("Dr. FAKE-First FAKE-Last");
        assertThat(new FrmConsultantRecord().getProvName(111111)).isEmpty();
    }

    @Test
    @DisplayName("should populate specialist fields via JPA specialist lookup")
    void shouldPopulateSpecialistFields_whenReferralNumberMatches() {
        ProfessionalSpecialist specialist = new ProfessionalSpecialist();
        specialist.setFirstName("FAKE-SpecFirst");
        specialist.setLastName("FAKE-SpecLast");
        specialist.setStreetAddress("123 Main St");
        specialist.setPhoneNumber("555-0100");
        specialist.setFaxNumber("555-0101");
        when(specialistDao.getByReferralNo("123456")).thenReturn(specialist);

        Properties props = new FrmConsultantRecord().getDocInfo(new Properties(), "123456");
        assertThat(props)
                .containsEntry("t_name", "Dr. FAKE-SpecFirst FAKE-SpecLast")
                .containsEntry("t_address", "123 Main St")
                .containsEntry("t_phone", "555-0100")
                .containsEntry("t_fax", "555-0101");
    }
}
