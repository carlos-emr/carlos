/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.ClinicalFormDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.clinical.FormBCHP;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.Date;
import java.util.Properties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("unit")
class FrmBCHPRecordPhoneUnitTest {
    @Test
    void shouldPrefillNewAndCurrentChartPhones_inTheBCHPassport() throws Exception {
        ClinicalFormDao formDao = mock(ClinicalFormDao.class);
        DemographicManager demographics = mock(DemographicManager.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);

        Demographic current = new Demographic();
        current.setDemographicNo(42);
        current.setLastName("FAKE");
        current.setFirstName("Patient");
        current.setPhone("+14165550100;ext=22");
        current.setPhone2("+14165550101");
        when(demographics.getDemographic(any(), eq(42))).thenReturn(current);

        ClinicalFormService service = new ClinicalFormService(
                formDao, demographics, security,
                mock(ClinicDAO.class), mock(ProviderDataDao.class), mock(ProfessionalSpecialistDao.class),
                mock(DemographicDao.class), mock(ProgramDao.class), mock(AdmissionDao.class),
                mock(AllergyDao.class), mock(CaseManagementIssueDAO.class), mock(DrugDao.class));

        ClinicalForm record;
        try (var ignored = mockStatic(SpringUtils.class)) {
            record = new ClinicalForm(ClinicalForms.BCHP, service);
        }

        LoggedInInfo actor = mock(LoggedInInfo.class);
        String display = "416-555-0100 ext. 22  416-555-0101";
        assertThat(record.getFormRecord(actor, 42, 0)).containsEntry("pg1_phone", display);

        Properties savedProps = new Properties();
        savedProps.setProperty("pg1_phone", "previous form text");
        FormBCHP saved = ClinicalFormValues.fromProperties(ClinicalForms.BCHP, savedProps);
        saved.bindHeader(42, 999998, null, new Date());
        when(formDao.findForPatient(FormBCHP.class, 42, 1)).thenReturn(saved);

        assertThat(record.getFormRecord(actor, 42, 1))
                .containsEntry("pg1_phone", "previous form text")
                .containsEntry("pg1_phone_cur", display);
    }
}
