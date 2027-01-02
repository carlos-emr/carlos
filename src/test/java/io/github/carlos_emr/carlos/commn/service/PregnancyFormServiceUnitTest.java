/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@Tag("unit")
@Tag("form")
class PregnancyFormServiceUnitTest extends CarlosUnitTestBase {

    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DrugDao drugs = mock(DrugDao.class);
    private final DemographicManager demographics = mock(DemographicManager.class);
    private final ClinicDAO clinics = mock(ClinicDAO.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ClinicSettings settings = new ClinicSettings();
    private LoggedInInfo user;
    private final PregnancyFormService service = new PregnancyFormService(security, mock(AllergyDao.class), drugs,
            mock(MeasurementDao.class), mock(EFormDao.class), mock(EFormGroupDao.class),
            demographics, clinics, providers);

    @BeforeEach
    void signIn() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        request.getSession().setAttribute("user", "999998");
        when(security.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
    }

    @AfterEach
    void restoreSettings() {
        settings.close();
    }

    @Test
    void shouldOpenTheRequisitionOf2007_withTheTestsThatWereTicked() {
        settings.set("onare_labreqver", null);
        stubPatientAndClinic();
        Provider mrp = provider("999998", "FAKE", "Mrp", "123456", "<xml_p_specialty_code>07</xml_p_specialty_code>");
        when(providers.getProvider("999998")).thenReturn(mrp);
        ask(Map.of("demographicNo", "42", "hb", "checked", "antibody", "checked", "glucose", "checked", "urine", "no"));

        service.createGCTLabReq(request);

        Properties form = (Properties) request.getSession().getAttribute("labReq0742");
        assertThat(form).containsEntry("demographic_no", "42")
                .containsEntry("patientName", "FAKE, Patient")
                .containsEntry("healthNumber", "1234567890")
                .containsEntry("version", "AB")
                .containsEntry("hcType", "ON")
                .containsEntry("birthDate", "1990/05/12")
                .containsEntry("sex", "F")
                .containsEntry("clinicName", "FAKE Clinic")
                .containsEntry("clinicPC", "A1A 1A1")
                .containsEntry("reqProvName", "FAKE, Mrp")
                .containsEntry("provName", "FAKE, Mrp")
                .containsEntry("practitionerNo", "0000-123456-07")
                .containsEntry("h_cbc", "checked=\"checked\"")
                .containsEntry("i_repeatPrenatalAntibodies", "checked=\"checked\"")
                .containsEntry("o_otherTests1", "1 Hr 50gm GLUCOSE Screen")
                .doesNotContainKey("female")
                .doesNotContainKey("m_urine");
        assertThat(form.getProperty("formCreated")).matches("\\d{4}/\\d{2}/\\d{2}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"10", ""})
    void shouldOpenTheRequisitionOf2010_whenTheClinicUsesIt(String version) {
        settings.set("onare_labreqver", version);
        Demographic patient = stubPatientAndClinic();
        patient.setProviderNo("888888");
        Provider ordering = provider("999998", "FAKE", "Ordering", "", "<xml_p_specialty_code>09");
        Provider mrp = provider("888888", "FAKE", "Mrp", "654321", "<xml_p_specialty_code>05</xml_p_specialty_code>");
        when(providers.getProvider("999998")).thenReturn(ordering);
        when(providers.getProvider("888888")).thenReturn(mrp);
        ask(Map.of("demographicNo", "42", "penicillin", "checked"));

        service.createGBSLabReq(request);

        Properties form = (Properties) request.getSession().getAttribute("labReq1042");
        assertThat(form).containsEntry("female", "on")
                .containsEntry("sex", "F")
                .containsEntry("provName", "MRP: FAKE, Mrp")
                .containsEntry("reqProvName", "FAKE, Mrp")
                .containsEntry("practitionerNo", "0000-654321-05")
                .containsEntry("clinicName", "FAKE Clinic")
                .containsEntry("o_otherTests1", "Vaginal Anal GBS w/ sensitivities")
                .containsEntry("o_otherTests2", "pt allergic to penicillin");
    }

    @Test
    void shouldHandleMissingClinicAndProviderAndMalformedSpecialtyCode_withoutFailing() {
        settings.set("onare_labreqver", "10");
        settings.set("demo_uhip_status", "UHIP");
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        patient.setRosterStatus(null);
        patient.setChartNo("FAKE-CH");
        patient.setProviderNo("888888");
        when(demographics.getDemographic(user, 42)).thenReturn(patient);
        when(clinics.getClinic()).thenReturn(null);
        when(providers.getProvider("999998")).thenReturn(null);
        when(providers.getProvider("888888")).thenReturn(null);
        ask(Map.of("demographicNo", "42", "glucose", "checked"));

        service.createGTTLabReq(request);

        Properties form = (Properties) request.getSession().getAttribute("labReq1042");
        assertThat(form).containsEntry("demographic_no", "42")
                .containsEntry("o_otherTests1", "2 Hr 75gm GLUCOSE Screen")
                .doesNotContainKey("clinicName")
                .doesNotContainKey("practitionerNo");

        patient.setRosterStatus("UHIP");
        Provider mrp = provider("888888", "FAKE", "Mrp", "222333", "<xml_p_specialty_code>09");
        when(providers.getProvider("888888")).thenReturn(mrp);

        service.createGTTLabReq(request);

        Properties uhipForm = (Properties) request.getSession().getAttribute("labReq1042");
        assertThat(uhipForm).containsEntry("healthNumber",
                        LocaleUtils.getMessage(Locale.getDefault(), "encounter.form.uhipLbl") + "FAKE-CH")
                .containsEntry("version", "")
                .containsEntry("practitionerNo", "0000-222333-00");
    }

    @Test
    void shouldApplyOverridesAndAvoidEmptyPractitionerSegments_for2007And2010() {
        settings.set("onare_labreqver", "07");
        settings.set("lab_req_provider", "FAKE Override");
        settings.set("lab_req_billing_no", null);
        stubPatientAndClinic();
        Provider ordering = provider("999998", "FAKE", "NoOhip", "", "");
        when(providers.getProvider("999998")).thenReturn(ordering);
        ask(Map.of("demographicNo", "42"));

        service.createGTTLabReq(request);

        assertThat((Properties) request.getSession().getAttribute("labReq0742"))
                .containsEntry("reqProvName", "FAKE Override")
                .containsEntry("practitionerNo", "");

        settings.set("onare_labreqver", "10");
        settings.set("lab_req_billing_no", "0000-999999-00");

        service.createGTTLabReq(request);

        assertThat((Properties) request.getSession().getAttribute("labReq1042"))
                .containsEntry("reqProvName", "FAKE Override")
                .containsEntry("practitionerNo", "0000-999999-00");
    }

    @Test
    void shouldOpenNoRequisition_withoutAPatient() {
        ask(Map.of("demographicNo", "42 or more", "glucose", "checked"));

        service.createGTTLabReq(request);

        assertThat(Collections.list(request.getSession().getAttributeNames())).noneMatch(name -> name.startsWith("labReq"));
    }

    @Test
    void shouldNameTheMedications_thatThePatientTakes() throws Exception {
        ask(Map.of("demographicNo", "42"));
        Drug ended = drug("FAKE ended", null, null);
        when(ended.isDiscontinued()).thenReturn(true);
        List<Drug> all = List.of(drug("FAKE brand", "FAKE unused", null), ended, drug("", "FAKE custom", null),
                drug(null, null, "FAKE special"));
        when(drugs.findByDemographicId(42, false)).thenReturn(all);

        service.getMeds(request, response);

        assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("value").asText())
                .isEqualTo("FAKE brand,FAKE custom,FAKE special");
    }

    private Demographic stubPatientAndClinic() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(42);
        patient.setLastName("FAKE");
        patient.setFirstName("Patient");
        patient.setHin("1234567890");
        patient.setVer("AB");
        patient.setHcType("ON");
        patient.setYearOfBirth("1990");
        patient.setMonthOfBirth("05");
        patient.setDateOfBirth("12");
        patient.setPhone("555-0100");
        patient.setAddress("123 FAKE St");
        patient.setCity("FAKE City");
        patient.setPostal("M5V 1A1");
        patient.setProvince("ON");
        patient.setSex("F");
        patient.setProviderNo("999998");
        patient.setChartNo("FAKE-CH");
        when(demographics.getDemographic(user, 42)).thenReturn(patient);

        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicProvince("ON");
        clinic.setClinicAddress("456 FAKE Ave");
        clinic.setClinicCity("FAKE City");
        clinic.setClinicPostal("A1A 1A1");
        when(clinics.getClinic()).thenReturn(clinic);
        return patient;
    }

    private static Provider provider(String providerNo, String lastName, String firstName,
                                     String ohipNo, String comments) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName(firstName);
        provider.setOhipNo(ohipNo);
        provider.setComments(comments);
        return provider;
    }

    private void ask(Map<String, String> parameters) {
        parameters.forEach(request::setParameter);
    }

    private static Drug drug(String brand, String custom, String special) {
        Drug drug = mock(Drug.class);
        when(drug.getBrandName()).thenReturn(brand);
        when(drug.getCustomName()).thenReturn(custom);
        when(drug.getSpecial()).thenReturn(special);
        return drug;
    }
}
