/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 * Modifications by CARLOS Contributors, 2026: rewritten from SitesManage2ActionUnitTest.java.
 */

package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.SystemPreferences.CLINIC_SETTINGS_KEYS;
import io.github.carlos_emr.carlos.commn.service.ClinicInformationService.ClinicalSettings;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneFormFailures;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Administration > Clinic/Agency Address: what the page shows, and who may save what. */
@Tag("unit")
@Tag("web")
@DisplayName("ClinicManageController")
class ClinicManageControllerUnitTest extends CarlosUnitTestBase {

    private static final String UPDATE = "/admin/ManageClinicUpdate";

    private ClinicDAO clinics;
    private SystemPreferencesDao preferences;
    private SecurityInfoManager security;
    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private Clinic stored;

    @BeforeEach
    void prepare() {
        clinics = createAndRegisterMock(ClinicDAO.class);
        preferences = createAndRegisterMock(SystemPreferencesDao.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin"), anyString(), any())).thenReturn(true);
        stored = new Clinic();
        stored.setId(5);
        stored.setClinicName("FAKE Clinic");
        stored.setStatus("A");
        when(clinics.getClinic()).thenReturn(stored);
        when(clinics.getClinicForUpdate()).thenReturn(stored);
        pages = PageServletFixture.withRegisteredMocks(ClinicManageController.class, PhoneFormFailures.class);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String> values) throws Exception {
        request = pages.signedIn(verb, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    @Test
    void shouldShowClinicAndSettings_forTheSection() throws Exception {
        when(preferences.isReadBooleanPreference(CLINIC_SETTINGS_KEYS.enable_group_notes)).thenReturn(true);
        when(preferences.getReadIntPreference(CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, 0, 0, 4)).thenReturn(2);

        assertThat(send("GET", "/admin/ManageClinic", Map.of()).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");

        assertThat(request.getAttribute("clinic")).isSameAs(stored);
        assertThat(request.getAttribute("clinicSettings")).isEqualTo(new ClinicalSettings(false, 2, true, false));
        assertThat(request.getAttribute("saved")).isEqualTo(false);
        assertThat(request.getAttribute("canWriteClinicAdmin")).isEqualTo(true);
    }

    @ParameterizedTest
    @CsvSource({"5,200", "6,404", "0,404", "-1,404", "abc,404", "'',404"})
    void shouldShowTheClinicOnly_whenTheLinkMeansThisOne(String expected, int status) throws Exception {
        assertThat(send("GET", "/admin/ManageClinic", Map.of("expectedClinicId", expected)).getStatus()).isEqualTo(status);
    }

    @Test
    void shouldStoreTheTypedClinic_whenItIsTheOneShown() throws Exception {
        MockHttpServletResponse response = send("POST", UPDATE, Map.of("id", "5", "status", "I", "clinicName", "FAKE Renamed",
                "clinicAddress", "12-B O'Neil Street", "clinicCity", "Faketown", "clinicProvince", "QC", "clinicPostal", "A1A 1A1",
                "clinicLocationCode", "F1"));

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/admin/ManageClinic?saved=true");
        verify(clinics).save(stored);
        assertThat(stored).returns("FAKE Renamed", Clinic::getClinicName).returns("I", Clinic::getStatus)
                .returns("12-B O'Neil Street", Clinic::getClinicAddress).returns("Faketown", Clinic::getClinicCity)
                .returns("QC", Clinic::getClinicProvince).returns("A1A 1A1", Clinic::getClinicPostal)
                .returns("F1", Clinic::getClinicLocationCode);
        verify(preferences, never()).upsertPreferences(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStoreAndAuditTheSettings_whenTheFormHasThem() throws Exception {
        Map<String, String> form = new HashMap<>(Map.of("id", "5", "clinicSettingsSubmitted", "true",
                "enableDigitalSignatures", "true", "rxInteractionWarningLevel", "3", "enableEncounterTime", "true"));

        send("POST", UPDATE, form);

        verify(preferences).upsertPreferences(Map.of(CLINIC_SETTINGS_KEYS.enable_digital_signatures, "true",
                CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, "3", CLINIC_SETTINGS_KEYS.enable_group_notes, "false",
                CLINIC_SETTINGS_KEYS.enable_encounter_time, "true"));
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(), eq("ClinicManage.update"),
                eq("enable_digital_signatures=true,rx_interaction_warning_level=3,enable_group_notes=false,enable_encounter_time=true")));
    }

    @Test
    void shouldShowAllWarnings_whenTheLevelIsUnknown() throws Exception {
        send("POST", UPDATE, Map.of("id", "5", "clinicSettingsSubmitted", "true", "rxInteractionWarningLevel", "9"));

        verify(preferences).upsertPreferences(Map.of(CLINIC_SETTINGS_KEYS.enable_digital_signatures, "false",
                CLINIC_SETTINGS_KEYS.rx_interaction_warning_level, "0", CLINIC_SETTINGS_KEYS.enable_group_notes, "false",
                CLINIC_SETTINGS_KEYS.enable_encounter_time, "false"));
    }

    @Test
    void shouldKeepTheStatus_whenTheFormHasNoKnownOne() throws Exception {
        send("POST", UPDATE, Map.of("id", "5", "status", "X"));

        assertThat(stored.getStatus()).isEqualTo("A");
    }

    @ParameterizedTest
    @CsvSource({"999,409", "'',409", "0,409", "abc,400"})
    void shouldStoreNothing_whenTheFormShowedAnotherClinic(String id, int status) throws Exception {
        assertThat(send("POST", UPDATE, Map.of("id", id, "clinicSettingsSubmitted", "true")).getStatus()).isEqualTo(status);

        verify(clinics, never()).save(any());
        verify(preferences, never()).upsertPreferences(any());
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldStoreNothing_whenANumberCannotBeRead() throws Exception {
        MockHttpServletResponse response = send("POST", UPDATE,
                Map.of("id", "5", "clinicSettingsSubmitted", "true", "clinicPhone", "604-555-0100 (front desk)"));

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/phoneFormError.jsp");
        verify(clinics, never()).save(any());
        verify(preferences, never()).upsertPreferences(any());
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRefuseTheSave_whenNotPost(String verb) throws Exception {
        MockHttpServletResponse response = send(verb, UPDATE, Map.of("id", "5"));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(clinics, preferences);
    }

    @Test
    void shouldOnlyShow_withoutTheRightToWrite() throws Exception {
        when(security.hasPrivilege(any(), eq("_admin"), eq("w"), any())).thenReturn(false);

        assertThat(send("GET", "/admin/ManageClinic", Map.of()).getStatus()).isEqualTo(200);
        assertThat(send("POST", UPDATE, Map.of("id", "5")).getStatus()).isEqualTo(403);
        verify(clinics, never()).save(any());
    }
}
