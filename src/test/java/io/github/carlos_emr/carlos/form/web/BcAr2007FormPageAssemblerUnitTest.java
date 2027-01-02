/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
@DisplayName("BC-AR 2007 form page view-model assembler")
class BcAr2007FormPageAssemblerUnitTest {

    private final PropertyDao propertyDao = mock(PropertyDao.class);
    private final FrmRecord record = mock(FrmRecord.class);
    private final BcAr2007FormPageAssembler assembler = new BcAr2007FormPageAssembler(propertyDao) {
        @Override
        protected FrmRecord createRecord() {
            return record;
        }
    };

    private static LoggedInInfo user(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        info.setLoggedInProvider(new Provider(providerNo));
        return info;
    }

    private static FormPageRequest request(String view, int demoNo, int formId, boolean viewOnly, Map<String, String> params) {
        return new FormPageRequest(user("999998"), view, demoNo, formId, viewOnly, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    @AfterEach
    void clearHospitalProperty() {
        CarlosProperties.getInstance().remove("BCAR_hospital");
    }

    @Test
    void shouldReturnEmpty_forUnrelatedView() {
        assertThat(assembler.resolve(request("formbcar2012pg1", 10, 1, false, Map.of()))).isEmpty();
        verifyNoInteractions(record, propertyDao);
    }

    @Test
    void shouldDispatchNewForm_toPage1() throws Exception {
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(new Properties());
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assembler.resolve(request("formbcar2007", 42, 0, false, Map.of())).orElseThrow();
        BcAr2007PageViewModel model = (BcAr2007PageViewModel) resolution.pageModel();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2007pg1");
        assertThat(model.pageKey()).isEqualTo("pg1");
        assertThat(model.link()).isEqualTo("formbcar2007pg1.jsp");
        assertThat(model.val("c_lastVisited")).isEqualTo("pg1");
        assertThat(model.resource()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/ob/riskinfo/");
        assertThat(model.projectHome()).isEqualTo("carlos");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pg1", "pg2", "pg3"})
    void shouldDispatchExistingForm_toLastVisitedPage(String lastVisited) throws Exception {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", lastVisited);
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(props);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assembler.resolve(request("formbcar2007", 42, 7, false, Map.of("historyet", "1"))).orElseThrow();
        BcAr2007PageViewModel model = (BcAr2007PageViewModel) resolution.pageModel();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2007" + lastVisited);
        assertThat(model.pageKey()).isEqualTo(lastVisited);
        assertThat(model.historyet()).isEqualTo("1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "pg4", "../secret", "pg0"})
    void shouldFallbackToPage1_whenLastVisitedInvalid(String lastVisited) throws Exception {
        Properties props = new Properties();
        props.setProperty("c_lastVisited", lastVisited);
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(props);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        FormPageResolution resolution = assembler.resolve(request("formbcar2007", 42, 7, false, Map.of())).orElseThrow();
        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2007pg1");
    }

    @Test
    void shouldPopulatePage1SyncHospitalAndSelectionHelpers() throws Exception {
        CarlosProperties.getInstance().setProperty("BCAR_hospital", "FAKE General");
        Property resProp = new Property();
        resProp.setValue("https://example.invalid/res/");
        when(propertyDao.findByName("resource")).thenReturn(List.of(resProp));

        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-OLD");
        props.setProperty("c_surname_cur", "FAKE-NEW");
        props.setProperty("pg1_eddByUsPerf", "checked='checked'");
        props.setProperty("pg1_obHistSex1", "f");
        props.setProperty("pg3_date1", "01/02/2027");
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(props);

        FormPageResolution resolution = assembler.resolve(
                request("formbcar2007pg1", 101, 5, true, Map.of("provNo", "999998"))).orElseThrow();
        BcAr2007PageViewModel model = (BcAr2007PageViewModel) resolution.pageModel();

        assertThat(resolution.resolvedView()).isNull();
        assertThat(model.syncRequired()).isTrue();
        assertThat(model.viewOnly()).isTrue();
        assertThat(model.stylesheetName()).isEqualTo("bcArStyleView.css");
        assertThat(model.defaultHospital()).isEqualTo("FAKE General");
        assertThat(model.resource()).isEqualTo("https://example.invalid/res/ob/riskinfo/");
        assertThat(model.hasPg3Date1()).isTrue();
        assertThat(model.checked("pg1_eddByUsPerf")).isEqualTo("checked");
        assertThat(model.selectedIgnoreCase("pg1_obHistSex1", "F")).isEqualTo("selected");
        assertThat(model.selected("pg1_obHistSex1", "F")).isEmpty();
        assertThat(model.motherName()).isEqualTo("FAKE-OLD, ");
        assertThat(model.syncValues()).containsEntry("c_surname_cur", "FAKE-NEW");
        assertThat(model.paramProvNo()).isEqualTo("999998");
        assertThat(model.provNo()).isEqualTo("999998");
    }

    @Test
    void shouldPopulatePage2DefaultsGestationStartAndEpdsScores() throws Exception {
        Properties props = new Properties();
        props.setProperty("pg1_ageAtEDD", "31");
        props.setProperty("c_EDD", "15/10/2027");
        props.setProperty("ar2_EPDS3", "2");
        props.setProperty("ar2_labBlood", "AB");
        props.setProperty("ar2_labScreen", "SIPS");
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenReturn(props);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        BcAr2007PageViewModel model = (BcAr2007PageViewModel) assembler
                .resolve(request("formbcar2007pg2", 101, 5, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.val("ar2_age")).isEqualTo("31");
        assertThat(model.stylesheetName()).isEqualTo("bcAr2007Style.css");
        assertThat(model.gestationStartDate()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(model.epdsScores()).containsEntry("ar2_EPDS3", "2").hasSize(10);
        assertThat(model.bloodGroupOptions()).containsExactly("", "O", "A", "B", "AB");
        assertThat(model.screenOptions()).containsExactly("", "TMS", "IPS", "SIPS", "declined");
        assertThat(model.selected("ar2_labBlood", "AB")).isEqualTo("selected");
        assertThat(model.selected("ar2_labScreen", "SIPS")).isEqualTo("selected");
    }

    @Test
    void shouldWrapSqlExceptionWithoutExposingPatientData() throws Exception {
        when(record.getFormRecord(any(), anyInt(), anyInt())).thenThrow(new SQLException("boom"));

        assertThatThrownBy(() -> assembler.resolve(request("formbcar2007pg3", 101, 5, false, Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to load BCAR2007 form record")
                .hasCauseInstanceOf(SQLException.class);
    }
}
