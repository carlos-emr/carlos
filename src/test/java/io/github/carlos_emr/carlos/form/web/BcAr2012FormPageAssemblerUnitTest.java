/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BcAr2012FormPageAssembler} and {@link BcAr2012PageViewModel}.
 *
 * @since 2027-01-02
 */
@Tag("unit")
@Tag("form")
@DisplayName("BC-AR 2012 form page assembler")
class BcAr2012FormPageAssemblerUnitTest {

    private static FormPageRequest requestFor(String view, int formId, boolean viewOnly, Map<String, String> params) {
        return new FormPageRequest(new LoggedInInfo(), view, 1001, formId, viewOnly, "/carlos", Locale.ENGLISH, params, null, "doctor");
    }

    private static BcAr2012FormPageAssembler assemblerWith(PropertyDao propertyDao, Properties recordProps, String hospital) {
        return new BcAr2012FormPageAssembler(propertyDao) {
            @Override
            protected Properties loadFormRecord(LoggedInInfo user, int demographicNo, int formId) {
                Properties copy = new Properties();
                if (recordProps != null) {
                    copy.putAll(recordProps);
                }
                return copy;
            }

            @Override
            protected String resolveBcarHospital() {
                return hospital;
            }
        };
    }

    @Test
    void shouldReturnEmpty_forUnrelatedFormView() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, new Properties(), null);

        assertThat(assembler.resolve(requestFor("formbcar2007pg1", 0, false, Map.of()))).isEmpty();
        assertThat(assembler.resolve(null)).isEmpty();
    }

    @Test
    void shouldDispatchNewForm_toPage1WithRiskInfoResource() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        Property resourceProp = new Property();
        resourceProp.setValue("https://resources.example/bcar/");
        when(propertyDao.findByName("resource")).thenReturn(List.of(resourceProp));

        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-DOE");
        props.setProperty("c_givenName", "FAKE-JANE");
        props.setProperty("c_surname_cur", "FAKE-DOE");
        props.setProperty("c_givenName_cur", "FAKE-JANE");

        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, "FAKE Hospital");
        FormPageResolution resolution = assembler.resolve(requestFor("formbcar2012", 0, false, Map.of("warning", "history"))).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2012pg1");
        BcAr2012PageViewModel model = (BcAr2012PageViewModel) resolution.pageModel();
        assertThat(model.formClass()).isEqualTo("BCAR2012");
        assertThat(model.link()).isEqualTo("formbcar2012pg1.jsp");
        assertThat(model.pageKey()).isEqualTo("pg1");
        assertThat(model.projectHome()).isEqualTo("carlos");
        assertThat(model.resource()).isEqualTo("https://resources.example/bcar/ob/riskinfo/");
        assertThat(model.bcarHospital()).isEqualTo("FAKE Hospital");
        assertThat(model.moName()).isEqualTo("FAKE-DOE, FAKE-JANE");
        assertThat(model.warningHistory()).isTrue();
        assertThat(model.syncAvailable()).isFalse();
        assertThat(model.values().get("c_lastVisited")).isEqualTo("pg1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pg1", "pg2", "pg3"})
    void shouldDispatchSavedForm_toValidLastVisitedPage(String lastVisited) {
        PropertyDao propertyDao = mock(PropertyDao.class);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties props = new Properties();
        props.setProperty("c_lastVisited", lastVisited);
        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, null);

        FormPageResolution resolution = assembler.resolve(requestFor("formbcar2012", 7, false, Map.of("historyet", "1"))).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2012" + lastVisited);
        BcAr2012PageViewModel model = (BcAr2012PageViewModel) resolution.pageModel();
        assertThat(model.pageKey()).isEqualTo(lastVisited);
        assertThat(model.historyet()).isEqualTo("1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "pg4", "pg1/../../admin/admin", "PG2", "pg2 "})
    void shouldFallbackToPage1_whenLastVisitedIsInvalid(String invalid) {
        PropertyDao propertyDao = mock(PropertyDao.class);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties props = new Properties();
        props.setProperty("c_lastVisited", invalid);
        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, null);

        FormPageResolution resolution = assembler.resolve(requestFor("formbcar2012", 7, false, Map.of())).orElseThrow();

        assertThat(resolution.resolvedView()).isEqualTo("form/formbcar2012pg1");
    }

    @Test
    void shouldPopulatePage2DefaultsSyncAndEpdsScores() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties props = new Properties();
        props.setProperty("c_surname", "FAKE-OLD");
        props.setProperty("c_surname_cur", "FAKE-NEW");
        props.setProperty("c_givenName", "FAKE-A");
        props.setProperty("c_givenName_cur", "FAKE-A");
        props.setProperty("pg1_ageAtEDD", "31");
        props.setProperty("pg3_date1", "01/05/2026");
        props.setProperty("c_EDD", "10/10/2026");
        props.setProperty("ar2_topVBAC", "checked='checked'");
        props.setProperty("ar2_labBlood", "AB");
        props.setProperty("ar2_EPDS3", "2");
        props.setProperty("ar2_EPDS10", "0");

        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, null);
        FormPageResolution resolution = assembler.resolve(requestFor("formbcar2012pg2", 12, true, Map.of("provNo", "999998"))).orElseThrow();

        assertThat(resolution.resolvedView()).isNull();
        BcAr2012PageViewModel model = (BcAr2012PageViewModel) resolution.pageModel();
        assertThat(model.viewOnly()).isTrue();
        assertThat(model.requestProvNo()).isEqualTo("999998");
        assertThat(model.syncAvailable()).isTrue();
        assertThat(model.syncValues()).containsEntry("c_surname", "FAKE-NEW");
        assertThat(model.hasPg3Date1()).isTrue();
        assertThat(model.values().get("ar2_age")).isEqualTo("31");
        assertThat(model.checked("ar2_topVBAC")).isEqualTo("checked");
        assertThat(model.checked("ar2_missing")).isEmpty();
        assertThat(model.selected("ar2_labBlood", "AB")).isTrue();
        assertThat(model.selected("ar2_labBlood", "O")).isFalse();
        assertThat(model.eddStartDate()).isEqualTo("2026-01-03");
        assertThat(model.epdsScores())
                .hasSize(10)
                .containsEntry("ar2_EPDS3", "2")
                .containsEntry("ar2_EPDS10", "0")
                .containsEntry("ar2_EPDS1", "");
        assertThat(model.resource()).isEqualTo("http://resource.oscarmcmaster.org/oscarResource/");
        assertThat(model.bloodGroupOptions()).containsExactly("", "O", "A", "B", "AB");
        assertThat(model.afpScreenOptions()).containsExactly("", "TMS", "IPS", "SIPS", "declined");
        assertThat(model.clientConfig())
                .containsEntry("page", "pg2")
                .containsEntry("hasPg3Date1", true)
                .containsEntry("cEdd", "10/10/2026")
                .containsEntry("eddStartDate", "2026-01-03");
    }

    @Test
    void shouldUseCaseInsensitiveOptionMatchAndFallbackDefaults_onViewModel() {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("pg1_obHistSex1", "f");
        values.put("pg1_birthWeitUnits1", "KG");

        BcAr2012PageViewModel model = new BcAr2012PageViewModel(
                "BCAR2012", "formbcar2012pg1.jsp", "pg1", 1001, 5, "999998", "",
                false, false, false, false, "carlos", "https://example/", "", "", "FAKE-MO",
                "", List.of(), List.of(), values, Map.of(), Map.of());

        assertThat(model.selectedIgnoreCase("pg1_obHistSex1", "F")).isTrue();
        assertThat(model.selectedIgnoreCase("pg1_birthWeitUnits1", "kg")).isTrue();
        assertThat(model.valueOrDefault("demographic_no", "0")).isEqualTo("0");
        assertThat(model.valueOrDefault("pg1_obHistSex1", "X")).isEqualTo("f");
    }

    @Test
    void shouldPreserveExplicitEmptyMoName_withoutOverwritingWithFallback() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties props = new Properties();
        props.setProperty("pg1_moName", "");
        props.setProperty("c_surname", "FAKE-DOE");
        props.setProperty("c_givenName", "FAKE-JANE");

        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, null);
        BcAr2012PageViewModel model = (BcAr2012PageViewModel) assembler
                .resolve(requestFor("formbcar2012pg1", 7, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.moName()).isEmpty();
    }

    @Test
    void shouldPopulatePage3WithoutEpdsScores() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        when(propertyDao.findByName("resource")).thenReturn(List.of());

        Properties props = new Properties();
        props.setProperty("c_EDD", "");
        BcAr2012FormPageAssembler assembler = assemblerWith(propertyDao, props, null);
        BcAr2012PageViewModel model = (BcAr2012PageViewModel) assembler
                .resolve(requestFor("formbcar2012pg3", 7, false, Map.of()))
                .orElseThrow()
                .pageModel();

        assertThat(model.pageKey()).isEqualTo("pg3");
        assertThat(model.link()).isEqualTo("formbcar2012pg3.jsp");
        assertThat(model.eddStartDate()).isEmpty();
        assertThat(model.epdsScores()).isEmpty();
        assertThat(model.hasPg3Date1()).isFalse();
    }
}
