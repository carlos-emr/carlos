/*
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
package io.github.carlos_emr.carlos.form.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.FrmLabReqPreSet;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.form.FrmLabReqRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link AnnualAndLabReqFormPageAssembler}, {@link AnnualFormPageViewModel}, and
 * {@link LabReqFormPageViewModel}.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("form")
class AnnualAndLabReqFormPageAssemblerUnitTest {

    private static final int DEMO_NO = 1001;
    private static final String PROV_NO = "999998";

    private ClinicalFormService clinicalFormService;
    private DemographicManager demographicManager;
    private FrmLabReqPreSetDao labReqPreSetDao;
    private ProviderDao providerDao;
    private ClinicDAO clinicDao;
    private ProgramDao programDao;
    private UserPropertyDAO userPropertyDao;
    private FrmRecord stubLabRecord;
    private AnnualAndLabReqFormPageAssembler assembler;
    private LoggedInInfo actor;

    @BeforeEach
    void setUp() {
        clinicalFormService = mock(ClinicalFormService.class);
        demographicManager = mock(DemographicManager.class);
        labReqPreSetDao = mock(FrmLabReqPreSetDao.class);
        providerDao = mock(ProviderDao.class);
        clinicDao = mock(ClinicDAO.class);
        programDao = mock(ProgramDao.class);
        userPropertyDao = mock(UserPropertyDAO.class);
        stubLabRecord = null;
        assembler = new AnnualAndLabReqFormPageAssembler(
                clinicalFormService,
                demographicManager,
                labReqPreSetDao,
                providerDao,
                clinicDao,
                programDao,
                userPropertyDao) {
            @Override
            FrmRecord createLabReqRecord(String formClass) {
                return stubLabRecord;
            }
        };
        actor = new LoggedInInfo();
        actor.setLoggedInProvider(new Provider(PROV_NO));
    }

    @AfterEach
    void clearProperties() {
        CarlosProperties props = CarlosProperties.getInstance();
        props.remove("clinic_code");
        props.remove("clinic_no");
        props.remove("lab_req_override");
        props.remove("lab_req_include_chartno");
        props.remove("consultation_program_letterhead_enabled");
    }

    private FormPageRequest req(String view, int formId, Map<String, String> params) {
        return new FormPageRequest(actor, view, DEMO_NO, formId, false, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    @Test
    void shouldReturnEmpty_whenRequestIsNullOrViewIsUnowned() {
        assertThat(assembler.resolve(null)).isEmpty();
        assertThat(assembler.resolve(req("formSF36", 0, Map.of()))).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "formannual, F, form/formannualfemale, formannualfemale.jsp, Annual",
            "formannual, f, form/formannualfemale, formannualfemale.jsp, Annual",
            "formannual, M, form/formannualmale, formannualmale.jsp, Annual",
            "formannual, '', form/formannualmale, formannualmale.jsp, Annual",
            "formannualV2, F, form/formannualfemaleV2, formannualfemaleV2.jsp, AnnualV2",
            "formannualV2, M, form/formannualmaleV2, formannualmaleV2.jsp, AnnualV2",
    })
    void shouldDispatchAnnualView_byPatientSex(
            String view, String sex, String expectedResolvedView, String expectedLink, String expectedFormClass) {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(DEMO_NO);
        demographic.setSex(sex);
        when(demographicManager.getDemographic(actor, DEMO_NO)).thenReturn(demographic);

        Properties loaded = new Properties();
        loaded.setProperty("demographic_no", String.valueOf(DEMO_NO));
        loaded.setProperty("pName", "FAKE, Patient");
        loaded.setProperty("headN", "checked='checked'");
        when(clinicalFormService.load(eq(actor), eq(ClinicalForms.forFormClass(expectedFormClass).orElseThrow()),
                eq(DEMO_NO), eq(7))).thenReturn(loaded);

        Optional<FormPageResolution> resolved = assembler.resolve(req(view, 7, Map.of("provNo", "123456")));

        assertThat(resolved).isPresent();
        assertThat(resolved.get().resolvedView()).isEqualTo(expectedResolvedView);
        AnnualFormPageViewModel model = (AnnualFormPageViewModel) resolved.get().pageModel();
        assertThat(model.formClass()).isEqualTo(expectedFormClass);
        assertThat(model.link()).isEqualTo(expectedLink);
        assertThat(model.demoNo()).isEqualTo(String.valueOf(DEMO_NO));
        assertThat(model.formId()).isEqualTo(7);
        assertThat(model.provNo()).isEqualTo("123456");
        assertThat(model.sessionProviderNo()).isEqualTo(PROV_NO);
        assertThat(model.checked("headN")).isEqualTo("checked");
        assertThat(model.checked("headAbN")).isEmpty();
        assertThat(model.checkMark("headN")).isEqualTo("\u2611");
        assertThat(model.checkMark("headAbN")).isEqualTo("\u2610");
    }

    @Test
    void shouldResolveAnnualMale_whenDemographicMissing() {
        when(demographicManager.getDemographic(actor, DEMO_NO)).thenReturn(null);
        when(clinicalFormService.load(eq(actor), eq(ClinicalForms.forFormClass("Annual").orElseThrow()),
                eq(DEMO_NO), eq(0))).thenReturn(new Properties());

        FormPageResolution resolved = assembler.resolve(req("formannual", 0, Map.of())).orElseThrow();

        assertThat(resolved.resolvedView()).isEqualTo("form/formannualmale");
    }

    @ParameterizedTest
    @ValueSource(strings = {"formannualfemale", "formannualfemaleV2", "formannualfemaleprint", "formannualmale", "formannualmaleV2"})
    void shouldAssembleDirectAnnualViews_withoutRedirecting(String view) {
        Properties loaded = new Properties();
        loaded.setProperty("currentConcerns", "FAKE concern");
        when(clinicalFormService.load(eq(actor), any(), eq(DEMO_NO), eq(3))).thenReturn(loaded);

        FormPageResolution resolved = assembler.resolve(req(view, 3, Map.of("provNo", "555555"))).orElseThrow();

        assertThat(resolved.resolvedView()).isNull();
        AnnualFormPageViewModel model = (AnnualFormPageViewModel) resolved.pageModel();
        assertThat(model.link()).isEqualTo(view + ".jsp");
        assertThat(model.values()).containsEntry("currentConcerns", "FAKE concern");
    }

    @Test
    void shouldAssembleLegacyLabReq_withPresetAndClinicLabel() throws Exception {
        CarlosProperties.getInstance().setProperty("clinic_no", "1022A");
        FrmLabReqRecord labRecord = mock(FrmLabReqRecord.class);
        stubLabRecord = labRecord;

        Properties base = new Properties();
        base.setProperty("patientName", "FAKE-ONLY");
        base.setProperty("birthDate", "1992/03");
        when(labRecord.getFormRecord(actor, DEMO_NO, 0)).thenReturn(base);
        when(labRecord.getFormCustRecord(base, 999998)).thenReturn(base);

        FrmLabReqPreSet presetRow = mock(FrmLabReqPreSet.class);
        when(presetRow.getPropertyName()).thenReturn("b_glucose");
        when(presetRow.getPropertyValue()).thenReturn("checked='checked'");
        when(labReqPreSetDao.findActiveByLabType("FAKEpreset")).thenReturn(List.of(presetRow));

        LabReqFormPageViewModel model = (LabReqFormPageViewModel) assembler
                .resolve(req("formlabreq", 0, Map.of("labType", "FAKEpreset", "readOnly", "true", "provNo", "111111")))
                .orElseThrow().pageModel();

        assertThat(model.formClass()).isEqualTo("LabReq");
        assertThat(model.link()).isEqualTo("formlabreq.jsp");
        assertThat(model.readOnly()).isTrue();
        assertThat(model.showFamilyPhysician()).isTrue();
        assertThat(model.familyPhysicianLabel()).isEqualTo("Physician:");
        assertThat(model.patientLastName()).isEqualTo("FAKE-ONLY");
        assertThat(model.patientFirstName()).isEmpty();
        assertThat(model.birthDateMissing()).isTrue();
        assertThat(model.checked("b_glucose")).isEqualTo("checked");
        verify(labRecord).getFormCustRecord(base, 999998);
    }

    @Test
    void shouldUseSessionDraft_forLabReq07Handoff_andPreserveFlags() throws Exception {
        CarlosProperties.getInstance().setProperty("clinic_code", "FAKE-CODE");
        CarlosProperties.getInstance().setProperty("lab_req_override", "false");
        CarlosProperties.getInstance().setProperty("lab_req_include_chartno", "true");
        FrmLabReq07Record labRecord = mock(FrmLabReq07Record.class);
        stubLabRecord = labRecord;

        Properties draft = new Properties();
        draft.setProperty("patientName", "FAKE-LAST, First");
        draft.setProperty("birthDate", "1992/03/14");
        draft.setProperty("patientChartNo", "FAKE-CH1");

        LabReqFormPageViewModel model = (LabReqFormPageViewModel) assembler
                .resolve(req("formlabreq07", 0, Map.of("fromSession", "true", "labType", "AnteNatal")), draft)
                .orElseThrow().pageModel();

        verify(labRecord, never()).getFormRecord(any(), anyInt(), anyInt());
        assertThat(model.showPhoWarning()).isTrue();
        assertThat(model.showFamilyPhysician()).isTrue();
        assertThat(model.familyPhysicianLabel()).isEqualTo("Family Physician:");
        assertThat(model.additionalInfo()).isEqualTo(" \nFAKE-CODE");
        assertThat(model.chartNoHiddenValue()).endsWith(":FAKE-CH1");
        assertThat(model.patientLastName()).isEqualTo("FAKE-LAST");
        assertThat(model.patientFirstName()).isEqualTo("First");
        assertThat(model.birthDateMissing()).isFalse();
        assertThat(model.warnings()).containsExactly("A preset cannot replace tests from a prenatal order.");
    }

    @Test
    void shouldAssembleLabReq10Letterhead_withRxOverrideAndPrograms() throws Exception {
        CarlosProperties.getInstance().setProperty("consultation_program_letterhead_enabled", "true");
        FrmLabReq10Record labRecord = mock(FrmLabReq10Record.class);
        stubLabRecord = labRecord;

        Properties loaded = new Properties();
        loaded.setProperty("patientName", "FAKE, Patient");
        loaded.setProperty("birthDate", "1990/01/02");
        loaded.setProperty("letterhead", "prog_7");
        loaded.setProperty("b_dateSigned", "2027-01-01");
        when(labRecord.getFormRecord(actor, DEMO_NO, 5)).thenReturn(loaded);
        when(labRecord.getFormCustRecord(loaded, PROV_NO)).thenReturn(loaded);

        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("100 FAKE Ave");
        clinic.setClinicCity("Toronto");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("M5V 2T6");
        when(clinicDao.getClinic()).thenReturn(clinic);

        Provider skipped = new Provider("-1");
        Provider p1 = new Provider("123");
        p1.setFirstName("Alex");
        p1.setLastName("FAKE-DOC");
        p1.setAddress("200 FAKE Rd");
        when(providerDao.getActiveProviders()).thenReturn(List.of(skipped, p1));

        UserProperty rxAddress = new UserProperty();
        rxAddress.setValue("300 FAKE Blvd");
        UserProperty rxCity = new UserProperty();
        rxCity.setValue("Ottawa");
        UserProperty rxProv = new UserProperty();
        rxProv.setValue("ON");
        UserProperty rxPostal = new UserProperty();
        rxPostal.setValue("K1A 0B1");
        when(userPropertyDao.getProp("123", "rxAddress")).thenReturn(rxAddress);
        when(userPropertyDao.getProp("123", "rxCity")).thenReturn(rxCity);
        when(userPropertyDao.getProp("123", "rxProvince")).thenReturn(rxProv);
        when(userPropertyDao.getProp("123", "rxPostal")).thenReturn(rxPostal);

        Program program = new Program();
        program.setId(7);
        program.setName("FAKE Program");
        program.setAddress("400 FAKE Way");
        when(programDao.getAllActivePrograms()).thenReturn(List.of(program));

        LabReqFormPageViewModel model = (LabReqFormPageViewModel) assembler
                .resolve(req("formlabreq10", 5, Map.of("labType", "HIV")))
                .orElseThrow().pageModel();

        assertThat(model.formClass()).isEqualTo("LabReq10");
        assertThat(model.defaultClinic().name()).isEqualTo("FAKE Clinic");
        assertThat(model.defaultDateSigned()).isEqualTo("2027-01-01");
        assertThat(model.showPhoWarning()).isTrue();
        assertThat(model.letterheadOptions()).hasSize(2);
        assertThat(model.letterheadOptions().get(0).value()).isEqualTo("123");
        assertThat(model.letterheadOptions().get(0).label()).isEqualTo("Dr. Alex FAKE-DOC");
        assertThat(model.letterheadOptions().get(0).selected()).isFalse();
        assertThat(model.letterheadOptions().get(1).value()).isEqualTo("prog_7");
        assertThat(model.letterheadOptions().get(1).selected()).isTrue();
        assertThat(model.letterhead().entries().get("prov_123").address()).isEqualTo("300 FAKE Blvd");
        assertThat(model.letterhead().entries().get("prov_123").city()).isEqualTo("Ottawa");
        assertThat(model.letterhead().entries().get("prog_7").address()).isEqualTo("400 FAKE Way");
    }
}
