/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.model.ProviderExt;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderExtDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Chart facts")
class ChartFactsTest {
    private static final int PATIENT = OperationFixture.PATIENT;

    private final OperationFixture fixture = new OperationFixture();
    private final DemographicManager charts = mock(DemographicManager.class);
    private final DemographicExtDao extensions = mock(DemographicExtDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private final ProviderExtDao signatures = mock(ProviderExtDao.class);
    private final UserPropertyDAO preferences = mock(UserPropertyDAO.class);
    private final ClinicDAO clinics = mock(ClinicDAO.class);
    private final AppointmentManager appointments = mock(AppointmentManager.class);
    private final PropertyDao table = mock(PropertyDao.class);
    private final Map<String, String> site = new HashMap<>();
    private final Demographic chart = new Demographic();
    private final ChartFacts facts = new ChartFacts(fixture.security, charts, extensions, providers, signatures, preferences, clinics,
            appointments, new SiteSettings(site::get, table, preferences));

    ChartFactsTest() {
        chart.setDemographicNo(PATIENT);
        chart.setLastName("FAKE-Chart");
        chart.setFirstName(" Cora ");
        when(charts.getDemographic(any(), anyInt())).thenReturn(chart);
    }

    private Object read(String name) {
        return facts.read(fixture.reading(), Set.of(name)).get(name);
    }

    @ParameterizedTest
    @CsvSource({"1980,2,29,1980-02-29,1980,02,29", "1981,02,29,,1981,02,29", "1980,,,,1980,,", ",,,,,,", "1980,13,01,,1980,13,01",
            "0001,01,01,,0001,01,01", "1980,xx,01,,1980,xx,01"})
    void shouldKeepPartsOfBirthDate_whenDateIsIncompleteOrInvalid(String year, String month, String day, LocalDate date, String y, String m, String d) {
        chart.setYearOfBirth(year);
        chart.setMonthOfBirth(month);
        chart.setDateOfBirth(day);

        var values = facts.read(fixture.reading(), Set.of("patient.birthDate", "patient.birthYear", "patient.birthMonth", "patient.birthDay"));

        assertThat(values.get("patient.birthDate")).isEqualTo(date);
        assertThat(values.get("patient.birthYear")).isEqualTo(y);
        assertThat(values.get("patient.birthMonth")).isEqualTo(m);
        assertThat(values.get("patient.birthDay")).isEqualTo(d);
    }

    @Test
    void shouldTrimText_andLeaveBlankValuesOut() {
        chart.setChartNo("   ");
        chart.setHin(" 9876543210 ");

        assertThat(facts.read(fixture.reading(), Set.of("patient.firstName", "patient.hin", "patient.chartNo", "patient.sex", "patient.fullName")))
                .isEqualTo(Map.of("patient.firstName", "Cora", "patient.hin", "9876543210", "patient.fullName", "FAKE-Chart, Cora"));
    }

    @ParameterizedTest
    @CsvSource({"ON,ON", "BC,BC", "OT,", "PP,"})
    void shouldNameProvinceOfHealthCard_forProvincesOnly(String type, String province) {
        chart.setHcType(type);

        assertThat(read("patient.hinType")).isEqualTo(type);
        assertThat(read("patient.hinProvince")).isEqualTo(province);
    }

    @Test
    void shouldKeepReferringDoctor_apartFromFamilyPhysician() {
        chart.setFamilyDoctor("<rdohip>111222</rdohip><rd>FAKE-Referrer,Rex</rd>");
        chart.setFamilyPhysician("<family_doc_ohip>333444</family_doc_ohip><fdohip>333444</fdohip><fd>FAKE-Family,Fay</fd>");

        assertThat(read("patient.familyDoctor.name")).isEqualTo(chart.getFamilyDoctorName()).asString().contains("FAKE-Referrer");
        assertThat(read("patient.familyPhysician.name")).isEqualTo(chart.getFamilyPhysicianFullName()).asString().contains("FAKE-Family");
        assertThat(read("patient.familyDoctor.number")).isEqualTo("111222");
        assertThat(read("patient.familyPhysician.number")).isEqualTo("333444");
    }

    @Test
    void shouldReadExtensions_byKey() {
        when(extensions.getAllValuesForDemo(PATIENT)).thenReturn(Map.of("demo_cell", "555-0100", "hPhoneExt", "12", "example", " x "));

        assertThat(facts.read(fixture.reading(), Set.of("patient.phoneCell", "patient.phoneExtension", "patient.phoneWorkExtension",
                "patient.extension.example", "patient.extension.other")))
                .isEqualTo(Map.of("patient.phoneCell", "555-0100", "patient.phoneExtension", "12", "patient.extension.example", "x"));
        verify(extensions, times(1)).getAllValuesForDemo(PATIENT);
    }

    @Test
    void shouldPreferPrescriptionPhoneAndFax_overAccountValues() {
        var user = OperationFixture.provider(OperationFixture.USER, "FAKE-Userson", "Una", "111111");
        user.setWorkPhone("555-0101");
        user.setComments("<xml_p_specialty_code>26</xml_p_specialty_code><xml_p_fax>555-0102</xml_p_fax>");
        when(providers.getProvider(OperationFixture.USER)).thenReturn(user);
        when(preferences.getProviderPropertiesByNames(anyString(), any())).thenReturn(Map.of("rxPhone", "555-0199"));
        var signature = new ProviderExt();
        signature.setSignature("Dr. Una FAKE-Userson");
        when(signatures.find(OperationFixture.USER)).thenReturn(signature);

        assertThat(facts.read(fixture.reading(), Set.of("provider.phone", "provider.fax", "provider.specialtyCode", "provider.formattedName",
                "provider.signature", "provider.ohipNumber"))).isEqualTo(Map.of("provider.phone", "555-0199", "provider.fax", "555-0102",
                "provider.specialtyCode", "26", "provider.formattedName", "FAKE-Userson, Una", "provider.signature", "Dr. Una FAKE-Userson",
                "provider.ohipNumber", "111111"));
        verify(providers, times(1)).getProvider(OperationFixture.USER);
        verifyNoInteractions(charts);
    }

    @Test
    void shouldLeaveProviderOut_whenChartHasNone() {
        assertThat(read("mrp.lastName")).isNull();
        chart.setProviderNo("gone");
        assertThat(read("mrp.ohipNumber")).isNull();
    }

    @Test
    void shouldSplitClinicNumbers_onVerticalLines() {
        var clinic = new Clinic();
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicDelimPhone("555-0110| 555-0111 ||");
        when(clinics.getClinic()).thenReturn(clinic);

        assertThat(facts.read(fixture.reading(), Set.of("clinic.name", "clinic.phones", "clinic.faxes", "clinic.city")))
                .isEqualTo(Map.of("clinic.name", "FAKE Clinic", "clinic.phones", List.of("555-0110", "555-0111")));
        verify(clinics, times(1)).getClinic();
    }

    @Test
    void shouldHideAppointment_ofAnotherPatient() {
        var visit = mock(Appointment.class);
        when(visit.getId()).thenReturn(55);
        when(visit.getReason()).thenReturn("FAKE reason");
        when(visit.getDemographicNo()).thenReturn(PATIENT + 1);
        when(appointments.getAppointment(any(), anyInt())).thenReturn(visit);
        var names = Set.of("appointment.number", "appointment.reason");

        assertThat(facts.read(fixture.saved(), names)).isEmpty();
        when(visit.getDemographicNo()).thenReturn(PATIENT);
        assertThat(facts.read(fixture.saved(), names)).isEqualTo(Map.of("appointment.number", "55", "appointment.reason", "FAKE reason"));
        assertThat(facts.read(fixture.reading(), names)).isEmpty();
        fixture.deny("_appointment", "r");
        assertThat(facts.read(fixture.saved(), names)).isEmpty();
    }

    /** Whoever wants imported notes with their lines would otherwise get them on one line, and nothing would say why. */
    @Test
    void shouldFail_whenASettingOfTheUserCannotBeRead() {
        assertThat(read("user.setting.consultation_req_paste_fmt")).isNull();
        when(preferences.getProp(OperationFixture.USER, "consultation_req_paste_fmt")).thenThrow(new IllegalStateException("FAKE failure"));

        assertThatThrownBy(() -> read("user.setting.consultation_req_paste_fmt")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldReadNamedSettings_exceptCredentials() {
        site.putAll(Map.of("clinic_code", " 77 ", "FAKE-new.setting", "x", "db_password", "secret"));
        var paste = new UserProperty();
        paste.setValue("multi");
        when(preferences.getProp(OperationFixture.USER, "consultation_req_paste_fmt")).thenReturn(paste);

        assertThat(facts.type("site.setting.clinic_code")).isEqualTo(ValueType.TEXT);
        assertThat(read("site.setting.clinic_code")).isEqualTo("77");
        assertThat(read("site.setting.clinic_no")).isNull();
        assertThat(read("site.setting.FAKE-new.setting")).isEqualTo("x");
        assertThat(read("user.setting.consultation_req_paste_fmt")).isEqualTo("multi");
        for (var hidden : List.of("site.setting.db_password", "site.setting.", "site.settingList.api_token", "user.setting.signingKey",
                "site.setting.a b", "patient.password", "patient.extension.", "mrp")) {
            assertThat(facts.type(hidden)).as(hidden).isNull();
            assertThatThrownBy(() -> read(hidden)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldRefuseChartFacts_withoutPrivilege() {
        fixture.deny("_demographic", "r");
        when(fixture.security.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(false);

        assertThatThrownBy(() -> read("patient.lastName")).isInstanceOf(SecurityException.class).hasMessageNotContaining("FAKE");
        verifyNoInteractions(charts);
    }

    /** Nothing of the chart, not even that it has no such number: an empty value would be one that nobody has recorded. */
    @Test
    void shouldRefuseEveryFactOfTheChart_whenThereIsNoneOrTheOneOfAnotherPatient() {
        var other = new Demographic();
        other.setDemographicNo(PATIENT + 1);
        other.setLastName("FAKE-Other");
        var names = ChartFacts.names().stream().filter(name -> name.startsWith("patient.") || name.startsWith("mrp.")).map(name -> name.replace("<key>", "example")).toList();
        assertThat(names).contains("patient.fullName", "patient.hin", "patient.phoneCell", "patient.familyDoctor.name", "patient.extension.example", "mrp.number");

        for (var found : Arrays.asList(null, other, new Demographic())) {
            when(charts.getDemographic(any(), anyInt())).thenReturn(found);
            for (var name : names) {
                assertThatThrownBy(() -> facts.read(fixture.reading(), Set.of("today", name))).as(name).isInstanceOf(IllegalStateException.class).hasMessage("Chart is not available");
            }
        }
        verifyNoInteractions(extensions, providers);
    }

    @Test
    void shouldGiveAgeInWords_onlyForKnownPastBirthDate() {
        chart.setYearOfBirth("1980");
        chart.setMonthOfBirth("03");
        chart.setDateOfBirth("10");
        assertThat(read("patient.ageText")).asString().startsWith("45 ");

        chart.setYearOfBirth("2027");
        assertThat(read("patient.ageText")).isNull();
        chart.setYearOfBirth("1980");
        chart.setMonthOfBirth(null);
        assertThat(read("patient.ageText")).isNull();
    }

    @Test
    void shouldReadEachSourceOnce_andOnlyWhenRequested() {
        var values = facts.read(fixture.reading(), Set.of("patient.lastName", "patient.firstName", "today", "now.time"));

        assertThat(values).containsEntry("today", OperationFixture.TODAY);
        assertThat(values.get("now.time")).asString().matches("[0-2][0-9]:[0-5][0-9]");
        verify(charts, times(1)).getDemographic(any(), anyInt());
        verifyNoInteractions(clinics, providers, extensions, preferences, signatures, appointments);
    }
}
