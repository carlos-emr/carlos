/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.form;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The referral hospital on page 2 of the BC-AR 2020, saved with the real save service and read back with the real
 * record: what is stored is shown, so the next save of the page keeps it, and the clinic's own hospital
 * ({@code BCAR_hospital}) is offered only until page 2 is saved for the first time.
 */
@DisplayName("BC-AR 2020 referral hospital")
@Tag("unit")
@Tag("form")
class FrmBCAR2020ReferralHospitalUnitTest extends CarlosUnitTestBase {
    private static final int PATIENT = 42;
    private static final String FIELD = "t_plannedBirthReferralHospital";
    private static final String CLINIC_HOSPITAL = "FAKE Clinic Default Hospital";

    private final List<FormBCAR2020> forms = new ArrayList<>();
    private final List<FormBCAR2020Data> rows = new ArrayList<>();
    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private BCAR2020FormSaveService service;

    @BeforeEach
    void storeInMemory() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(PATIENT);
        patient.setLastName("FAKE-Surname");
        patient.setFirstName("FAKE-Given");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("03");
        patient.setDateOfBirth("04");
        DemographicManager demographicManager = mock(DemographicManager.class);
        when(demographicManager.getDemographic(any(), eq(PATIENT))).thenReturn(patient);
        registerMock(DemographicManager.class, demographicManager);
        registerMock(DemographicExtDao.class, mock(DemographicExtDao.class));

        FormBCAR2020Dao formDao = mock(FormBCAR2020Dao.class);
        doAnswer(call -> {
            FormBCAR2020 form = call.getArgument(0);
            forms.add(form);
            ReflectionTestUtils.setField(form, "formId", forms.size());
            return null;
        }).when(formDao).persist(any());
        when(formDao.find(anyInt())).thenAnswer(call -> forms.get((Integer) call.getArgument(0) - 1));
        registerMock(FormBCAR2020Dao.class, formDao);
        FormBCAR2020DataDao dataDao = mock(FormBCAR2020DataDao.class);
        when(dataDao.findFields(anyInt())).thenAnswer(call -> stored(call.getArgument(0)));
        when(dataDao.findFieldsForPage(anyInt(), anyInt())).thenAnswer(call -> stored(call.getArgument(0)).stream()
                .filter(row -> row.getPageNo() == 0 || row.getPageNo().equals(call.getArgument(1))).toList());
        doAnswer(call -> rows.addAll(call.getArgument(0))).when(dataDao).batchPersistAtomically(anyList(), anyInt());
        registerMock(FormBCAR2020DataDao.class, dataDao);
        FormBCAR2020TextDao textDao = mock(FormBCAR2020TextDao.class);
        registerMock(FormBCAR2020TextDao.class, textDao);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(eq(actor), anyString(), eq("w"), eq(PATIENT))).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        service = new BCAR2020FormSaveService(formDao, dataDao, textDao, security);
    }

    @Test
    void shouldKeepTheStoredHospital_whenThePageIsSavedAgain() throws Exception {
        int first = save(0, 2, Map.of(FIELD, "FAKE Hospital \"A\""));
        assertThat(shown(first, CLINIC_HOSPITAL)).isEqualTo("FAKE Hospital \"A\"");

        int second = save(first, 2, Map.of(FIELD, shown(first, CLINIC_HOSPITAL), "t_plannedBirthAt20Wks", "FAKE Home"));

        assertThat(shown(second, CLINIC_HOSPITAL)).isEqualTo("FAKE Hospital \"A\"");
        assertThat(stored(second)).filteredOn(row -> row.getField().equals(FIELD)).singleElement()
                .satisfies(row -> assertThat(row.getValue()).isEqualTo("FAKE Hospital \"A\""));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void shouldLeaveANewFormEmpty_whenTheClinicSetNoHospital(String clinicHospital) throws Exception {
        assertThat(shown(0, clinicHospital)).isEmpty();
    }

    @Test
    void shouldOfferTheClinicHospital_whilePage2WasNeverSaved() throws Exception {
        assertThat(shown(0, CLINIC_HOSPITAL)).isEqualTo(CLINIC_HOSPITAL);

        // The usual way in: page 1 is saved first, which gives the form its number before page 2 is opened.
        int form = save(0, 1, Map.of("t_patientSurname", "FAKE-Surname", "s_diabetes", "UN"));

        assertThat(shown(form, CLINIC_HOSPITAL)).isEqualTo(CLINIC_HOSPITAL);
    }

    @Test
    void shouldStayEmpty_whenTheClinicianRemovedTheHospital() throws Exception {
        int form = save(0, 2, Map.of(FIELD, "", "s_investigationsABO", "UN"));

        assertThat(shown(form, CLINIC_HOSPITAL)).isEmpty();
    }

    /** Earlier versions of page 2 stored a missing setting as the word "null". */
    @Test
    void shouldNotShowTheWordNull_forAFormThatStoredIt() throws Exception {
        int form = save(0, 2, Map.of(FIELD, "null"));

        assertThat(shown(form, CLINIC_HOSPITAL)).isEmpty();
        // The print reads the same properties and does not go through the page.
        assertThat(new FrmBCAR2020Record().getFormRecord(actor, PATIENT, form, 2).getProperty(FIELD)).isEmpty();
    }

    @Test
    void shouldPrintNoHospital_whenOnlyTheClinicSettingHasOne() throws Exception {
        int form = save(0, 1, Map.of("t_patientSurname", "FAKE-Surname"));

        assertThat(new FrmBCAR2020Record().getFormRecord(actor, PATIENT, form, 2).getProperty(FIELD, "")).isEmpty();
    }

    @Test
    void shouldFillTheBox_fromTheRecordAndEncoded() throws Exception {
        String page = Files.readString(Path.of(System.getProperty("basedir", "."),
                "src/main/webapp/WEB-INF/jsp/form/formBCAR2020pg2.jsp"));
        String box = page.substring(page.indexOf("name=\"" + FIELD + "\""));

        assertThat(box.substring(0, box.indexOf("</td>"))).contains("value=\"<carlos:encode value='<%= "
                + "rec.referralHospital(props, CarlosProperties.getInstance().getProperty(\"BCAR_hospital\")) %>' "
                + "context=\"htmlAttribute\"/>\"");
    }

    private String shown(int formId, String clinicHospital) throws Exception {
        FrmBCAR2020Record record = new FrmBCAR2020Record();
        Properties props = record.getFormRecord(actor, PATIENT, formId, 2);
        return record.referralHospital(props, clinicHospital);
    }

    private int save(int formId, int page, Map<String, String> values) {
        return service.saveVersion(actor, formId, PATIENT, page, new HashMap<>(values)).getId();
    }

    private List<FormBCAR2020Data> stored(int formId) {
        return rows.stream().filter(row -> row.getFormId() == formId).toList();
    }
}
