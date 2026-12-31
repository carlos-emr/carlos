/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmBCARRecord;
import io.github.carlos_emr.carlos.form.FrmLabReq07Record;
import io.github.carlos_emr.carlos.form.FrmLabReq10Record;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Collections;
import java.util.List;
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
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final ClinicSettings settings = new ClinicSettings();
    private final PregnancyFormService service = new PregnancyFormService(security, mock(AllergyDao.class), drugs,
            mock(MeasurementDao.class), mock(EFormDao.class), mock(EFormGroupDao.class));

    @BeforeEach
    void signIn() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        LoggedInInfo user = new LoggedInInfo();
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
    void shouldOpenTheRequisitionOf2007_withTheTestsThatWereTicked() throws Exception {
        settings.set("onare_labreqver", null);
        ask(Map.of("demographicNo", "42", "hb", "checked", "antibody", "checked", "glucose", "checked", "urine", "no"));
        try (var requisitions = mockConstruction(FrmLabReq07Record.class, (form, context) -> {
            when(form.getFormRecord(any(), anyInt(), anyInt())).thenReturn(new Properties());
            when(form.getFormCustRecord(any(), any(), anyString())).thenReturn(started());
        })) {
            service.createGCTLabReq(request);
        }

        assertThat((Properties) request.getSession().getAttribute("labReq0742")).containsOnly(
                Map.entry("started", "FAKE"), Map.entry("h_cbc", "checked=\"checked\""),
                Map.entry("i_repeatPrenatalAntibodies", "checked=\"checked\""),
                Map.entry("o_otherTests1", "1 Hr 50gm GLUCOSE Screen"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10", ""})
    void shouldOpenTheRequisitionOf2010_whenTheClinicUsesIt(String version) throws Exception {
        settings.set("onare_labreqver", version);
        ask(Map.of("demographicNo", "42", "penicillin", "checked"));
        try (var requisitions = mockConstruction(FrmLabReq10Record.class, (form, context) -> {
            when(form.getFormRecord(any(), anyInt(), anyInt())).thenReturn(new Properties());
            when(form.getFormCustRecord(any(), anyString())).thenReturn(started());
        })) {
            service.createGBSLabReq(request);
        }

        assertThat((Properties) request.getSession().getAttribute("labReq1042")).containsOnly(Map.entry("started", "FAKE"),
                Map.entry("o_otherTests1", "Vaginal Anal GBS w/ sensitivities"),
                Map.entry("o_otherTests2", "pt allergic to penicillin"));
    }

    @Test
    void shouldOpenNoRequisition_withoutAPatient() throws Exception {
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

    /** A box that is no longer ticked is not sent. */
    @Test
    void shouldReplaceTheShownPageOnly_whenAPageOfTheFormIsSaved() throws Exception {
        ask(Map.of("form_class", "BCAR", "demographic_no", "42", "formId", "7", "c_lastVisited", "2", "2_kept", "new"));
        Properties stored = new Properties();
        stored.putAll(Map.of("1_other", "old", "2_kept", "old", "2_unticked", "on"));
        Properties[] saved = new Properties[1];
        try (var forms = mockConstruction(FrmBCARRecord.class, (form, context) -> {
            when(form.getFormRecord(any(), anyInt(), anyInt())).thenReturn(stored);
            when(form.saveFormRecord(any(Properties.class))).thenAnswer(call -> {
                saved[0] = call.getArgument(0);
                return 8;
            });
        })) {
            service.saveFormAjax(request, response);
        }

        assertThat(saved[0]).contains(Map.entry("1_other", "old"), Map.entry("2_kept", "new"), Map.entry("provider_no", "999998"))
                .doesNotContainKey("2_unticked");
        assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("value").asText()).isEqualTo("8");
    }

    private void ask(Map<String, String> parameters) {
        parameters.forEach(request::setParameter);
    }

    private static Properties started() {
        Properties fields = new Properties();
        fields.setProperty("started", "FAKE");
        return fields;
    }

    private static Drug drug(String brand, String custom, String special) {
        Drug drug = mock(Drug.class);
        when(drug.getBrandName()).thenReturn(brand);
        when(drug.getCustomName()).thenReturn(custom);
        when(drug.getSpecial()).thenReturn(special);
        return drug;
    }
}
