/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Vector;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.ClinicalFormService;
import io.github.carlos_emr.carlos.form.ClinicalForms;
import io.github.carlos_emr.carlos.form.FrmBCINRRecord;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherPageViewModel.InrRow;
import io.github.carlos_emr.carlos.form.web.BcPerinatalOtherPageViewModel.SelectOption;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
@DisplayName("BC perinatal and other form page assembler")
class BcPerinatalOtherFormPageAssemblerUnitTest {

    private static final int PATIENT = 1001;
    private final ClinicalFormService clinicalFormService = mock(ClinicalFormService.class);
    private final PropertyDao propertyDao = mock(PropertyDao.class);
    private final LoggedInInfo user = signedInUser("999998");

    private static LoggedInInfo signedInUser(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(new Provider(providerNo));
        return info;
    }

    private FormPageRequest request(String view, int formId, boolean viewOnly, Map<String, String> params) {
        return new FormPageRequest(user, view, PATIENT, formId, viewOnly, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    private static Date dateOf(int year, int month, int day) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(year, month - 1, day);
        return cal.getTime();
    }

    private static RxPrescriptionData.Prescription medication(String brand, String custom, Date rxDate,
            float doseMin, float doseMax, String freq) {
        RxPrescriptionData.Prescription rx = new RxPrescriptionData.Prescription(1, "999998", PATIENT);
        rx.setBrandName(brand);
        rx.setCustomName(custom);
        rx.setRxDate(rxDate);
        rx.setTakeMin(doseMin);
        rx.setTakeMax(doseMax);
        rx.setFrequencyCode(freq);
        return rx;
    }

    private static Map<String, Object> vaccine(String type, Date date, String fallback) {
        Map<String, Object> row = new HashMap<>();
        row.put("type", type);
        row.put("prevention_date_asDate", date);
        row.put("prevention_date_no_time", fallback);
        return row;
    }

    private static class TestAssembler extends BcPerinatalOtherFormPageAssembler {
        FrmRecord record;
        RxPrescriptionData.Prescription[] medications = new RxPrescriptionData.Prescription[0];
        ArrayList<Map<String, Object>> preventions = new ArrayList<>();
        RuntimeException preventionFailure;
        final List<String> unreadableCallers = new ArrayList<>();
        final List<String> requestedFormClasses = new ArrayList<>();

        TestAssembler(ClinicalFormService clinicalFormService, PropertyDao propertyDao) {
            super(clinicalFormService, propertyDao);
        }

        @Override
        protected FrmRecord createRecord(String formClass) {
            requestedFormClasses.add(formClass);
            return record;
        }

        @Override
        protected RxPrescriptionData.Prescription[] readMedications(int demographicNo) {
            return medications;
        }

        @Override
        protected ArrayList<Map<String, Object>> readPreventions(LoggedInInfo user, int demographicNo) {
            if (preventionFailure != null) {
                throw preventionFailure;
            }
            return preventions;
        }

        @Override
        protected void logPreventionsUnreadable(String caller, int demographicNo) {
            unreadableCallers.add(caller);
        }
    }

    @Test
    void shouldReturnEmpty_forUnownedViews() {
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);

        assertThat(assembler.resolve(request("formannual", 7, false, Map.of()))).isEmpty();
        assertThat(assembler.resolve(null)).isEmpty();
        verifyNoInteractions(clinicalFormService, propertyDao);
    }

    @Test
    void shouldDispatchNewBchpToPage1_withSingleLoad() {
        Properties props = new Properties();
        props.setProperty("demographic_no", Integer.toString(PATIENT));
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchp").orElseThrow(), PATIENT, 0))
                .thenReturn(props);
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);

        FormPageResolution resolution = assembler.resolve(request("formbchp", 0, false, Map.of("historyet", "h1")))
                .orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbchppg1");
        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) resolution.pageModel();
        assertThat(model.formClass()).isEqualTo("BCHP");
        assertThat(model.link()).isEqualTo("formbchppg1.jsp");
        assertThat(model.historyet()).isEqualTo("h1");
        assertThat(model.values().get("c_lastVisited")).isEqualTo("pg1");
        assertThat(model.styleSheet()).isEqualTo("bcHpStyle.css");
        verify(clinicalFormService, times(1)).load(any(), any(), anyInt(), anyInt());
    }

    @Test
    void shouldDispatchSavedBchpToLastVisitedPage2_withoutDoubleLoad() {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", "pg2");
        props.setProperty("pg2_medName1", "FAKE-SAVED-MED");
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchp").orElseThrow(), PATIENT, 9))
                .thenReturn(props);
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);

        FormPageResolution resolution = assembler.resolve(request("formbchp", 9, true, Map.of("provNo", "123")))
                .orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbchppg2");
        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) resolution.pageModel();
        assertThat(model.link()).isEqualTo("formbchppg2.jsp");
        assertThat(model.viewOnly()).isTrue();
        assertThat(model.styleSheet()).isEqualTo("bcHpStyleView.css");
        assertThat(model.provNoParam()).isEqualTo("123");
        assertThat(model.providerNo()).isEqualTo("999998");
        assertThat(model.values().get("pg2_medName1")).isEqualTo("FAKE-SAVED-MED");
        verify(clinicalFormService, times(1)).load(any(), any(), anyInt(), anyInt());
    }

    @Test
    void shouldFallbackBchpDispatchToPage1_whenLastVisitedIsInvalid() {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", "../secret");
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchp").orElseThrow(), PATIENT, 5))
                .thenReturn(props);
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);

        FormPageResolution resolution = assembler.resolve(request("formbchp", 5, false, Map.of())).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbchppg1");
        verify(clinicalFormService, times(1)).load(any(), any(), anyInt(), anyInt());
    }

    @Test
    void shouldAutoFillBchpPage1MedicationsAndPreventions_usingCurrentAliases() {
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchppg1").orElseThrow(), PATIENT, 0))
                .thenReturn(new Properties());
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.medications = new RxPrescriptionData.Prescription[] {
                medication("null", "FAKE-CUSTOM", dateOf(2026, 2, 10), 1, 1, "OD")
        };
        assembler.preventions = new ArrayList<>(List.of(
                vaccine("Flu", dateOf(2026, 10, 1), ""),
                vaccine("HepA", dateOf(2025, 5, 2), ""),
                vaccine("HepB", null, "2024-06-03"),
                vaccine("MMR", dateOf(2020, 4, 5), ""),
                vaccine("MMR", dateOf(2021, 4, 5), "")));

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbchppg1", 0, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.preventionsUnreadable()).isFalse();
        assertThat(model.values())
                .containsEntry("pg1_medName1", "FAKE-CUSTOM")
                .containsEntry("pg1_date1", "10/02/2026")
                .containsEntry("pg1_fluDate1", "01/10/2026")
                .containsEntry("pg1_hepaDate1", "02/05/2025")
                .containsEntry("pg1_hepbDate1", "2024-06-03")
                .containsEntry("pg1_otherVac", "MMR")
                .containsEntry("pg1_otherDate1", "05/04/2020")
                .containsEntry("pg1_otherDate2", "05/04/2021");
    }

    @Test
    void shouldFlagPreventionsUnreadable_whenBchpPrefillThrows() {
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchppg1").orElseThrow(), PATIENT, 0))
                .thenReturn(new Properties());
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.preventionFailure = new PreventionSourceUnavailableException(new RuntimeException("boom"));

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbchppg1", 0, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.preventionsUnreadable()).isTrue();
        assertThat(assembler.unreadableCallers).containsExactly("BC health passport form page 1");
    }

    @Test
    void shouldAutoFillBchpPage2OverflowMedsAndSkipRetiredPage1OtherVaccine() {
        Properties props = new Properties();
        props.setProperty("pg1_otherVac", "MMRV");
        when(clinicalFormService.load(user, ClinicalForms.forView("formbchppg2").orElseThrow(), PATIENT, 0))
                .thenReturn(props);
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        RxPrescriptionData.Prescription[] meds = new RxPrescriptionData.Prescription[16];
        for (int i = 0; i < meds.length; i++) {
            meds[i] = medication("FAKE-MED-" + i, "", dateOf(2026, 1, 15), 1, 1, "OD");
        }
        assembler.medications = meds;
        assembler.preventions = new ArrayList<>(List.of(
                vaccine("MMR-Var", dateOf(2020, 1, 1), ""),
                vaccine("HPV", dateOf(2021, 2, 2), "")));

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbchppg2", 0, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.values())
                .containsEntry("pg2_medName1", "FAKE-MED-14")
                .containsEntry("pg2_medName2", "FAKE-MED-15")
                .containsEntry("pg2_otherVac1", "HPV")
                .containsEntry("pg2_other1Date1", "02/02/2021");
    }

    @Test
    void shouldAssembleChecklistWithSpecialDropdownsAndSyncFlag() {
        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-OLD");
        props.setProperty("c_surname_cur", "FAKE-NEW");
        props.setProperty("status3rd26", "high");
        props.setProperty("status3rd2a0", "im");
        props.setProperty("status3rd30", "yes");
        when(clinicalFormService.load(user, ClinicalForms.forView("formbcclientchartchecklist").orElseThrow(), PATIENT, 4))
                .thenReturn(props);
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbcclientchartchecklist", 4, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.formClass()).isEqualTo("BCClientChartChecklist");
        assertThat(model.syncAvailable()).isTrue();
        assertThat(model.projectHome()).isEqualTo("carlos");
        assertThat(model.statusOptions().get("status3rd26"))
                .extracting(SelectOption::label)
                .containsExactly("", "Low", "Medium", "High", "Unknown");
        assertThat(model.statusOptions().get("status3rd26"))
                .filteredOn(SelectOption::selected)
                .extracting(SelectOption::label)
                .containsExactly("High");
        assertThat(model.statusOptions().get("status3rd2a0"))
                .filteredOn(SelectOption::selected)
                .extracting(SelectOption::label)
                .containsExactly("IM");
        assertThat(model.statusOptions().get("status3rd30"))
                .filteredOn(SelectOption::selected)
                .extracting(SelectOption::label)
                .containsExactly("Yes");
    }

    @Test
    void shouldAssembleBirthSummary2003And2008_withResourceUrlAndSyncValues() throws SQLException {
        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-OLD");
        props.setProperty("c_surname_cur", "FAKE-NEW");
        props.setProperty("c_phone", "555-0100");
        props.setProperty("c_phone_cur", "555-0100");
        props.setProperty("singleton", "checked='checked'");
        FrmRecord fakeRecord = mock(FrmRecord.class);
        when(fakeRecord.getFormRecord(user, PATIENT, 7)).thenReturn(props);

        Property resourceProp = new Property();
        resourceProp.setValue("https://resources.example.invalid/");
        when(propertyDao.findByName("resource")).thenReturn(List.of(resourceProp));

        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.record = fakeRecord;

        BcPerinatalOtherPageViewModel model2003 = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbcbirthsummo", 7, false, Map.of()))
                .orElseThrow()
                .pageModel();
        BcPerinatalOtherPageViewModel model2008 = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbcbirthsummo2008", 7, true, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(assembler.requestedFormClasses).containsExactly("BCBrithSumMo", "BCBirthSumMo2008");
        assertThat(model2003.formClass()).isEqualTo("BCBrithSumMo");
        assertThat(model2003.resourceUrl()).isEqualTo("https://resources.example.invalid/ob/riskinfo/");
        assertThat(model2003.syncAvailable()).isTrue();
        assertThat(model2003.checked("singleton")).isEqualTo("checked");
        assertThat(model2003.syncValues()).containsEntry("c_surname", "FAKE-NEW").containsEntry("c_phone", "555-0100");
        assertThat(model2008.formClass()).isEqualTo("BCBirthSumMo2008");
        assertThat(model2008.viewOnly()).isTrue();
        assertThat(model2008.calendars()).anySatisfy(cal -> {
            assertThat(cal.inputField()).isEqualTo("delDecisionDate");
            assertThat(cal.showsTime()).isTrue();
        });
    }

    @Test
    void shouldUseDefaultResourceUrl_whenPropertyMissing() throws SQLException {
        FrmRecord fakeRecord = mock(FrmRecord.class);
        when(fakeRecord.getFormRecord(user, PATIENT, 0)).thenReturn(new Properties());
        when(propertyDao.findByName("resource")).thenReturn(List.of());
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.record = fakeRecord;

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbcbirthsummo", 0, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.resourceUrl()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/ob/riskinfo/");
    }

    @Test
    void shouldAssembleInrRows_andHighlightNewLabResultsAfterCutoff() throws SQLException {
        Properties props = new Properties();
        props.setProperty("date1", "01/05/2026");
        props.setProperty("inr1", "2.4");
        props.setProperty("notified1", "checked='checked'");
        props.setProperty("c_phone1", "555-0101 ");
        props.setProperty("c_phone1_cur", " 555-0101");
        props.setProperty("c_phone2", "555-0102");
        props.setProperty("c_phone2_cur", "555-0102");
        props.setProperty("c_surname", "FAKE");
        props.setProperty("c_surname_cur", "FAKE");

        FrmBCINRRecord inrRecord = mock(FrmBCINRRecord.class);
        when(inrRecord.getFormRecord(user, PATIENT, 12)).thenReturn(props);
        when(inrRecord.getLastLabDate(PATIENT, 12)).thenReturn("01/05/2026");
        when(inrRecord.getINRLabData(PATIENT)).thenReturn(new Vector<>(List.of(
                "30/04/2026", "1.9",
                "01/05/2026", "2.4",
                "10/05/2026", "3.2")));

        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.record = inrRecord;

        BcPerinatalOtherPageViewModel model = (BcPerinatalOtherPageViewModel) assembler
                .resolve(request("formbcinr", 12, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.formClass()).isEqualTo("BCINR");
        assertThat(model.lastLabDate()).isEqualTo("01/05/2026");
        assertThat(model.syncAvailable()).isFalse();
        assertThat(model.inrRows()).hasSize(20);
        InrRow row1 = model.inrRows().get(0);
        InrRow row2 = model.inrRows().get(1);
        assertThat(row1.highlighted()).isFalse();
        assertThat(row1.labDate()).isEqualTo("01/05/2026");
        assertThat(row1.notifiedChecked()).isTrue();
        assertThat(row2.highlighted()).isTrue();
        assertThat(row2.labDate()).isEqualTo("10/05/2026");
        assertThat(row2.inr()).isEqualTo("3.2");
    }

    @Test
    void shouldWrapSqlException_withoutExposingDetailsInMessage() throws SQLException {
        FrmRecord fakeRecord = mock(FrmRecord.class);
        when(fakeRecord.getFormRecord(user, PATIENT, 12)).thenThrow(new SQLException("FAKE-SENSITIVE-TOKEN"));
        TestAssembler assembler = new TestAssembler(clinicalFormService, propertyDao);
        assembler.record = fakeRecord;

        assertThatThrownBy(() -> assembler.resolve(request("formbcbirthsummo", 12, false, Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to load legacy form record");
    }
}
