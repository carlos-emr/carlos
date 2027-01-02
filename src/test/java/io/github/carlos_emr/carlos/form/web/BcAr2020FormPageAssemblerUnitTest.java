/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.BCAR2020FormSaveService;
import io.github.carlos_emr.carlos.form.FrmBCAR2020Controller;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.form.web.BcAr2020PageViewModel.PrenatalVisitRow;
import io.github.carlos_emr.carlos.form.web.MeasurementModalPageViewModel.MeasurementModalSettings;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
@DisplayName("BC-AR 2020 and measurement modal page models")
class BcAr2020FormPageAssemblerUnitTest {

    private static final int PATIENT = 42;
    private static final int FORM_ID = 7;
    private static final String PROVIDER = "999998";
    private static final String HOSPITAL_SETTING = "BCAR_hospital";

    private final FormBCAR2020Dao formDao = mock(FormBCAR2020Dao.class);
    private final FormBCAR2020DataDao dataDao = mock(FormBCAR2020DataDao.class);
    private final FormBCAR2020TextDao textDao = mock(FormBCAR2020TextDao.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final DemographicExtDao demographicExtDao = mock(DemographicExtDao.class);
    private final UserPropertyDAO userPropertyDao = mock(UserPropertyDAO.class);

    private final BcAr2020FormPageAssembler assembler = new BcAr2020FormPageAssembler(
            formDao, dataDao, textDao, demographicManager, demographicExtDao, userPropertyDao);

    private final LoggedInInfo user = signedInUser();

    private static LoggedInInfo signedInUser() {
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = new Provider(PROVIDER);
        provider.setLastName("FAKE-DOC");
        provider.setFirstName("FAKE");
        info.setLoggedInProvider(provider);
        return info;
    }

    private static Demographic fakePatient() {
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        demographic.setLastName("FAKE-PATIENT");
        demographic.setFirstName("FAKE-FIRST");
        demographic.setHin("9999999999");
        demographic.setHcType("BC");
        demographic.setDateOfBirth("5");
        demographic.setMonthOfBirth("3");
        demographic.setYearOfBirth("1990");
        demographic.setAddress("123 FAKE ST");
        demographic.setCity("FAKE CITY");
        demographic.setProvince("BC");
        demographic.setPostal("V1V 1V1");
        demographic.setPhone("555-0100");
        demographic.setPhone2("555-0101");
        demographic.setPrefName("FAKE-PREF");
        demographic.setPronoun("they/them");
        demographic.setFamilyPhysician("<rd>FAKE-RD</rd><fd>FAKE-FD</fd>");
        Provider p = new Provider(PROVIDER);
        p.setLastName("FAKE-PCP");
        p.setFirstName("FAKE");
        demographic.setProvider(p);
        return demographic;
    }

    private FormPageRequest requestFor(String view, int formId, Map<String, String> params) {
        return new FormPageRequest(user, view, PATIENT, formId, false, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    @Test
    void shouldReturnEmpty_whenViewIsUnknown() {
        assertThat(assembler.resolve(requestFor("formannual", 0, Map.of()))).isEmpty();
        verifyNoInteractions(formDao, dataDao, textDao, demographicManager, demographicExtDao, userPropertyDao);
    }

    @Test
    void shouldPopulateChartDefaults_whenOpeningNewPage1() {
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());
        when(demographicExtDao.getValueForDemoKey(PATIENT, "demo_cell")).thenReturn("555-0199");

        BcAr2020PageViewModel page = (BcAr2020PageViewModel) assembler
                .resolve(requestFor("formBCAR2020pg1", 0, Map.of("warning", "history", "provider_no", "100001")))
                .orElseThrow()
                .pageModel();

        assertThat(page.pageNo()).isEqualTo(1);
        assertThat(page.historyWarning()).isTrue();
        assertThat(page.provNo()).isEqualTo(PROVIDER);
        assertThat(page.providerNo()).isEqualTo("100001");
        assertThat(page.values())
                .containsEntry("t_patientSurname", "FAKE-PATIENT")
                .containsEntry("t_patientGivenName", "FAKE-FIRST")
                .containsEntry("t_patientDOB", "05/03/1990")
                .containsEntry("t_patientPreferredName", "FAKE-PREF / they/them")
                .containsEntry("t_familyPhysician", "FAKE-FD")
                .containsEntry("t_patientPhoneCell", "555-0199")
                .containsEntry("t_hinType", "PHN")
                .containsKey("pg1_formDate");
        assertThat(page.settings()).containsEntry("pageNo", 1).containsEntry("historyWarning", true);
        assertThat(page.measurementModal()).isNotNull();
        assertThat(page.measurementModal().measurementByTypeUrl()).isEqualTo("/carlos/encounter/MeasurementDataByType");
        assertThat(page.visitRows()).isEmpty();
    }

    @Test
    void shouldRefuseStoredForm_whenFormBelongsToAnotherPatient() {
        FormBCAR2020 other = new FormBCAR2020();
        other.setDemographicNo(999);
        when(formDao.find(FORM_ID)).thenReturn(other);

        assertThatThrownBy(() -> assembler.resolve(requestFor("formBCAR2020pg1", FORM_ID, Map.of())))
                .isInstanceOf(SecurityException.class);
        verifyNoInteractions(dataDao, textDao, demographicManager);
    }

    @Test
    void shouldLoadStoredFieldsAndSyncDemographics_whenOpeningSavedPage1() {
        FormBCAR2020 form = new FormBCAR2020();
        form.setDemographicNo(PATIENT);
        when(formDao.find(FORM_ID)).thenReturn(form);
        when(dataDao.findFieldsForPage(FORM_ID, 1)).thenReturn(List.of(
                new FormBCAR2020Data(FORM_ID, PROVIDER, 1, "c_allergiesNone", "X"),
                new FormBCAR2020Data(FORM_ID, PROVIDER, 1, "c_t1FolicAcid", "\"><script>"),
                new FormBCAR2020Data(FORM_ID, PROVIDER, 1, "t_patientSurname", "STALE-NAME")));
        when(textDao.findFieldsForPage(FORM_ID, 1)).thenReturn(List.of(
                new FormBCAR2020Text(FORM_ID, PROVIDER, 1, "t_comments", "FAKE NOTE")));
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());

        BcAr2020PageViewModel page = (BcAr2020PageViewModel) assembler
                .resolve(requestFor("formBCAR2020pg1", FORM_ID, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(page.checked("c_allergiesNone")).isEqualTo("checked");
        assertThat(page.checked("c_t1FolicAcid")).isEmpty();
        assertThat(page.checked("c_missing")).isEmpty();
        assertThat(page.values())
                .containsEntry("t_comments", "FAKE NOTE")
                .containsEntry("t_patientSurname", "FAKE-PATIENT");
    }

    @Test
    void shouldResolveReferralHospitalAndVisitRows_forPage2() {
        FormBCAR2020 form = new FormBCAR2020();
        form.setDemographicNo(PATIENT);
        when(formDao.find(FORM_ID)).thenReturn(form);
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());
        when(textDao.findFieldsForPage(FORM_ID, 2)).thenReturn(List.of());

        String previous = CarlosProperties.getInstance().getProperty(HOSPITAL_SETTING);
        try {
            CarlosProperties.getInstance().setProperty(HOSPITAL_SETTING, "FAKE Setting Hospital");

            when(dataDao.findFieldsForPage(FORM_ID, 2)).thenReturn(List.of(
                    new FormBCAR2020Data(FORM_ID, PROVIDER, 2, "d_prenatalVisitDate1", "01/02/2026"),
                    new FormBCAR2020Data(FORM_ID, PROVIDER, 2, "t_prenatalVisitComments14", "FAKE VISIT 14")));
            BcAr2020PageViewModel fromSetting = (BcAr2020PageViewModel) assembler
                    .resolve(requestFor("formBCAR2020pg2", FORM_ID, Map.of()))
                    .orElseThrow()
                    .pageModel();
            assertThat(fromSetting.referralHospital()).isEqualTo("FAKE Setting Hospital");
            assertThat(fromSetting.visitRows()).hasSize(14);
            assertThat(fromSetting.visitRows().getFirst()).extracting(PrenatalVisitRow::number, PrenatalVisitRow::date)
                    .containsExactly(1, "01/02/2026");
            assertThat(fromSetting.visitRows().getLast()).extracting(PrenatalVisitRow::number, PrenatalVisitRow::comments)
                    .containsExactly(14, "FAKE VISIT 14");

            when(dataDao.findFieldsForPage(FORM_ID, 2)).thenReturn(List.of(
                    new FormBCAR2020Data(FORM_ID, PROVIDER, 2, "t_plannedBirthReferralHospital", "null")));
            BcAr2020PageViewModel literalNull = (BcAr2020PageViewModel) assembler
                    .resolve(requestFor("formBCAR2020pg2", FORM_ID, Map.of()))
                    .orElseThrow()
                    .pageModel();
            assertThat(literalNull.referralHospital()).isEmpty();
        } finally {
            if (previous == null) {
                CarlosProperties.getInstance().remove(HOSPITAL_SETTING);
            } else {
                CarlosProperties.getInstance().setProperty(HOSPITAL_SETTING, previous);
            }
        }
    }

    @Test
    void shouldBuildVisitRows15Through42_forPage3() {
        FormBCAR2020 form = new FormBCAR2020();
        form.setDemographicNo(PATIENT);
        when(formDao.find(FORM_ID)).thenReturn(form);
        when(dataDao.findFieldsForPage(FORM_ID, 3)).thenReturn(List.of(
                new FormBCAR2020Data(FORM_ID, PROVIDER, 3, "t_prenatalVisitInitials15", "FA"),
                new FormBCAR2020Data(FORM_ID, PROVIDER, 3, "t_prenatalVisitWt42", "65")));
        when(textDao.findFieldsForPage(FORM_ID, 3)).thenReturn(List.of());
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());

        BcAr2020PageViewModel page = (BcAr2020PageViewModel) assembler
                .resolve(requestFor("formBCAR2020pg3", FORM_ID, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(page.pageNo()).isEqualTo(3);
        assertThat(page.visitRows()).hasSize(28);
        assertThat(page.visitRows().getFirst()).extracting(PrenatalVisitRow::number, PrenatalVisitRow::initials)
                .containsExactly(15, "FA");
        assertThat(page.visitRows().getLast()).extracting(PrenatalVisitRow::number, PrenatalVisitRow::wt)
                .containsExactly(42, "65");
    }

    @ParameterizedTest
    @CsvSource({"formBCAR2020pg4,4", "formBCAR2020pg5,5"})
    void shouldResolveReferencePages_withoutVisitRows(String view, int expectedPage) {
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());

        BcAr2020PageViewModel page = (BcAr2020PageViewModel) assembler
                .resolve(requestFor(view, 0, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(page.pageNo()).isEqualTo(expectedPage);
        assertThat(page.visitRows()).isEmpty();
        assertThat(page.measurementModal()).isNull();
    }

    @Test
    void shouldResolvePastePreferenceAndAddresses_forAttachments() {
        when(demographicManager.getDemographic(user, PATIENT)).thenReturn(fakePatient());
        UserProperty multi = new UserProperty();
        multi.setValue("multi");
        when(userPropertyDao.getProp(PROVIDER, UserProperty.CONSULTATION_REQ_PASTE_FMT)).thenReturn(multi);

        BcAr2020PageViewModel page = (BcAr2020PageViewModel) assembler
                .resolve(requestFor("formBCAR2020Attachments", 0, Map.of("provider_no", "100001")))
                .orElseThrow()
                .pageModel();

        assertThat(page.pageNo()).isEqualTo(6);
        assertThat(page.providerNo()).isEqualTo(PROVIDER);
        assertThat(page.clinicalSingleLine()).isFalse();
        assertThat(page.settings()).containsKey("clinicalDataAddresses");
        @SuppressWarnings("unchecked")
        Map<String, String> addresses = (Map<String, String>) page.settings().get("clinicalDataAddresses");
        assertThat(addresses).containsEntry("Allergies", "/carlos/oscarConsultationRequest/consultationClinicalDataAllergies");
    }

    @Test
    void shouldResolveMeasurementModalSettings_whenOpeningModalView() {
        MeasurementModalPageViewModel modal = (MeasurementModalPageViewModel) assembler
                .resolve(requestFor("demographicMeasurementModal", 0, Map.of()))
                .orElseThrow()
                .pageModel();

        MeasurementModalSettings settings = modal.measurementModal();
        assertThat(settings.measurementByTypeUrl()).isEqualTo("/carlos/encounter/MeasurementDataByType");
        assertThat(settings.measurementSaveUrl()).isEqualTo("/carlos/encounter/MeasurementDataSave");
        assertThat(settings.labels()).containsKeys("currentValue", "observationDate", "savedSuccessfully", "saveFailed", "okay", "save");
        verifyNoInteractions(formDao, dataDao, textDao, demographicManager, demographicExtDao, userPropertyDao);
    }

    @Test
    void shouldPopulatePageModel_whenControllerOpensPage1() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(user), eq("_form"), eq("r"), eq(String.valueOf(PATIENT)))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, PATIENT)).thenReturn(true);
        when(demographicManager.getDemographic(any(), eq(PATIENT))).thenReturn(fakePatient());

        FrmBCAR2020Controller controller = new FrmBCAR2020Controller(
                formDao, mock(BCAR2020FormSaveService.class), security, assembler);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/form/BCAR2020");
        request.setContextPath("/carlos");
        request.setParameter("demographic_no", String.valueOf(PATIENT));
        ConcurrentModel model = new ConcurrentModel();

        String view = controller.openPage(user, model, request);

        assertThat(view).isEqualTo("form/formBCAR2020pg1");
        assertThat(model.getAttribute("page")).isInstanceOf(BcAr2020PageViewModel.class);
        BcAr2020PageViewModel page = (BcAr2020PageViewModel) model.getAttribute("page");
        assertThat(page.demographicNo()).isEqualTo(PATIENT);
        assertThat(page.formId()).isZero();
    }
}
