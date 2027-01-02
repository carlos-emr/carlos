/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.demographic.service.AddressPhoneHistoryLoader;
import io.github.carlos_emr.carlos.demographic.service.CountryProvinceLoader;
import io.github.carlos_emr.carlos.demographic.service.PatientSearchLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** The lists, the history and the check for duplicates that the registration page and the master record ask for. */
@Tag("unit")
@Tag("demographic")
@Tag("security")
@DisplayName("DemographicLookupController")
class DemographicLookupControllerUnitTest {

    private static final String CODES = "/demographic/CountryAndProvinceCodes";
    private static final String HISTORY = "/demographic/PhoneAndAddressHistory";
    private static final String DUPLICATES = "/demographic/CheckForDuplicates";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final AddressPhoneHistoryLoader histories = mock(AddressPhoneHistoryLoader.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void prepare() throws IOException {
        CountryProvinceLoader provinces = new CountryProvinceLoader();
        pages = PageServletFixture.with(rights, DemographicLookupController.class,
                () -> new DemographicLookupController(provinces, histories, patients,
                        new PatientSearchLoader(patients, mock(DemographicCustDao.class), mock(ProviderDao.class),
                                mock(OscarAppointmentDao.class)), rights));
        allow("r");
        allow("w");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(7))).thenReturn(true);
    }

    @AfterEach
    void release() {
        pages.close();
    }

    private void allow(String level) {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq(level), any())).thenReturn(true);
    }

    private MockHttpServletResponse send(String verb, String address, Map<String, String> values) throws Exception {
        MockHttpServletRequest request = pages.signedIn(verb, address);
        values.forEach(request::setParameter);
        return pages.send(request);
    }

    private JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    @Test
    void shouldListTheCountries_withoutACountry() throws Exception {
        JsonNode countries = json(send("GET", CODES, Map.of()));

        assertThat(countries).contains(new ObjectMapper().readTree("{\"value\":\"CA\",\"label\":\"Canada\"}"))
                .hasSizeGreaterThan(200);
    }

    @Test
    void shouldListTheProvinces_ofACountry() throws Exception {
        JsonNode provinces = json(send("GET", CODES, Map.of("country", "CA")));

        assertThat(provinces).contains(new ObjectMapper().readTree("{\"value\":\"CA-ON\",\"label\":\"Ontario\"}"))
                .allMatch(province -> province.get("value").asText().startsWith("CA-"));
    }

    @Test
    void shouldListNoProvinces_whenNoCountryIsChosen() throws Exception {
        assertThat(json(send("GET", CODES, Map.of("country", "")))).isEmpty();
    }

    @Test
    void shouldAnswerNotFound_forAnUnknownCountry() throws Exception {
        assertThat(send("GET", CODES, Map.of("country", "FAKE")).getStatus()).isEqualTo(404);
    }

    @Test
    void shouldSendTheHistory_ofThePatient() throws Exception {
        when(histories.history(7)).thenReturn(List.of(
                new AddressPhoneHistoryLoader.Item("1 FAKE St, Faketown,ON,K1A0A1", "2026-03-05", "address"),
                new AddressPhoneHistoryLoader.Item("613-555-0100", null, "phone")));

        assertThat(json(send("GET", HISTORY, Map.of("demographicNo", "7")))).isEqualTo(new ObjectMapper().readTree("""
                [{"name": "1 FAKE St, Faketown,ON,K1A0A1", "dateSeen": "2026-03-05", "type": "address"},
                 {"name": "613-555-0100", "dateSeen": null, "type": "phone"}]"""));
    }

    @Test
    void shouldRefuseTheHistory_forAPatientWhoseRecordIsClosed() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(8))).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("9"))).thenReturn(false);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(9))).thenReturn(true);

        for (String patient : List.of("8", "9")) {
            assertThat(send("GET", HISTORY, Map.of("demographicNo", patient)).getStatus()).isEqualTo(403);
        }

        verifyNoInteractions(histories);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "FAKE", "0", "-7"})
    void shouldRefuseTheHistory_forAnUnreadablePatient(String patient) throws Exception {
        assertThat(send("GET", HISTORY, Map.of("demographicNo", patient)).getStatus()).isEqualTo(400);

        verifyNoInteractions(histories);
    }

    @Test
    void shouldSayWhetherThePatientExists_byTrimmedName() throws Exception {
        when(patients.existsByFirstAndLastName("Zoë", "FAKE-O'Neil")).thenReturn(true);

        assertThat(json(send("POST", DUPLICATES, Map.of("firstName", " Zoë ", "lastName", "FAKE-O'Neil"))).toString())
                .isEqualTo("{\"hasDuplicates\":true}");
        assertThat(json(send("POST", DUPLICATES, Map.of("firstName", "Zoe", "lastName", "FAKE-O'Neil"))).toString())
                .isEqualTo("{\"hasDuplicates\":false}");
    }

    @Test
    void shouldSayThereIsNoDuplicate_whenANameIsMissing() throws Exception {
        assertThat(json(send("POST", DUPLICATES, Map.of("lastName", "FAKE", "firstName", " "))).toString())
                .isEqualTo("{\"hasDuplicates\":false}");
        assertThat(json(send("POST", DUPLICATES, Map.of("firstName", "FAKE"))).toString()).isEqualTo("{\"hasDuplicates\":false}");

        verifyNoInteractions(patients);
    }

    @Test
    void shouldRefuseANameInTheAddress_forTheDuplicateCheck() throws Exception {
        assertThat(send("GET", DUPLICATES, Map.of("firstName", "FAKE", "lastName", "FAKE")).getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @CsvSource({"GET," + CODES + ",r", "GET," + HISTORY + ",r", "POST," + DUPLICATES + ",w"})
    void shouldRefuse_withoutTheRight(String verb, String address, String level) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq(level), any())).thenReturn(false);

        MockHttpServletResponse refusal = send(verb, address,
                Map.of("demographicNo", "7", "firstName", "FAKE", "lastName", "FAKE"));
        assertThat(refusal.getStatus()).isEqualTo(403);
        assertThat(refusal.getContentAsByteArray()).isEmpty();

        verifyNoInteractions(patients, histories);
    }

    @Test
    void shouldAskForNoRight_whenNobodyIsSignedIn() throws Exception {
        assertThat(pages.send(pages.request("GET", CODES)).getStatus()).isEqualTo(403);

        verifyNoInteractions(rights);
    }
}
