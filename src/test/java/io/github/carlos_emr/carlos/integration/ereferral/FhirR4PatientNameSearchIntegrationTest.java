/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.hl7.fhir.r4.model.Bundle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

/** An application looks for a patient by name and birth date in a clinic where many share the name. */
@Tag("integration")
@Tag("database")
@Tag("search")
@Transactional
@DisplayName("FHIR R4 Patient search by name and birth date")
class FhirR4PatientNameSearchIntegrationTest extends CarlosTestBase {

    private static final SmartAuthorizationService.SmartPrincipal CLINICIAN =
            new SmartAuthorizationService.SmartPrincipal(
                    "g-name", "fake-app", "999998", 1, null, null, null, "user/*.rs", null, "NATIVE_MFA");

    @Autowired private DemographicDao demographicDao;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;

    private final Set<Integer> refused = new HashSet<>();
    private final Set<Integer> locked = new HashSet<>();
    private FhirR4RestService rest;

    @BeforeEach
    void setUp() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq((String) null))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), any(String.class)))
                .thenAnswer(call -> !refused.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), any(String.class)))
                .thenAnswer(call -> !refused.contains(Integer.valueOf(call.<String>getArgument(3))));
        when(security.isAllowedAccessToPatientRecord(any(), any()))
                .thenAnswer(call -> !locked.contains(call.<Integer>getArgument(1)));
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario), demographicDao, null, null,
                mock(EReferralRequestDao.class), null, null, security, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
    }

    @Test
    @DisplayName("should find a patient whom sixty others with the same family name used to hide")
    void shouldFindThePatient_amongManyOfTheSameName() throws Exception {
        List<String> numbers = new ArrayList<>();
        for (int i = 10; i < 70; i++) {
            numbers.add(patient("FAKE-Common", "FAKE-Given" + i, "19" + i, "05", "17"));
        }
        em.flush();

        assertThat(search(Map.of("family", "FAKE-Common")).getTotal()).isEqualTo(60);
        for (int i : List.of(0, 29, 59)) {
            assertThat(ids(search(Map.of("family", "FAKE-Common", "given", "FAKE-Given" + (10 + i)))))
                    .containsExactly(numbers.get(i));
            assertThat(ids(search(Map.of("family", "FAKE-Common", "birthdate", "19" + (10 + i) + "-05-17"))))
                    .containsExactly(numbers.get(i));
        }

        List<String> paged = new ArrayList<>();
        for (int offset = 0; offset < 60; offset += 25) {
            Bundle page = search(Map.of("family", "FAKE-Common", "_count", "25", "_offset", String.valueOf(offset)));
            assertThat(page.getLink("next") != null).as("next after %s", offset).isEqualTo(offset < 50);
            paged.addAll(ids(page));
        }
        assertThat(paged).containsExactlyElementsOf(numbers);
    }

    @Test
    @DisplayName("should neither show nor count the patients the user may not open")
    void shouldLeaveOutThePatients_theUserMayNotOpen() throws Exception {
        List<String> readable = new ArrayList<>();
        for (int i = 100; i < 160; i++) {
            String number = patient("FAKE-Shared", "FAKE-Given" + i, "1980", "05", "17");
            switch (i % 3) {
                case 0 -> refused.add(Integer.valueOf(number));
                case 1 -> locked.add(Integer.valueOf(number));
                default -> readable.add(number);
            }
        }
        em.flush();

        Bundle found = search(Map.of("family", "FAKE-Shared", "_count", "15"));

        assertThat(found.getTotal()).isEqualTo(20);
        assertThat(ids(found)).containsExactlyElementsOf(readable.subList(0, 15));
    }

    @ParameterizedTest(name = "family={0} given={1} birthdate={2}")
    @CsvSource(delimiter = ';', nullValues = "-", value = {
            "FAKE-Alt; -; -; Ann Ben Cat",
            "FAKE-AltA,FAKE-AltC; -; -; Ann Cat",
            "FAKE-AltA, ,FAKE-Nobody; -; -; Ann",
            "FAKE-Alt; FAKE-Ben,FAKE-Cat; -; Ben Cat",
            "FAKE-Alt; -; 1980-05-01,1982-12-31; Ann Cat",
            "FAKE-Alt; FAKE-Ann; 1980-05-01,1982-12-31; Ann",
            "FAKE-Alt; -; 1980; Ann Ben",
            "FAKE-Alt; -; 1980-05; Ann",
            "FAKE-Alt; -; eq1980-05-01; Ann",
            "FAKE-Alt; -; 1980-06-01; Ben",
            "FAKE-Com\\, Jr; -; -; Dan",
            "FAKE-Com, Jr; -; -; Dan",
            "FAKE-%; -; -; ''",
            "FAKE_Alt; -; -; ''"})
    @DisplayName("should read a comma as or, a shorter date as the whole year or month, and signs as themselves")
    void shouldReadAlternativesAndDates_asFhirDefinesThem(
            String family, String given, String birthdate, String expected) throws Exception {
        patient("FAKE-AltA", "FAKE-Ann", "1980", "05", "01");
        patient("FAKE-AltB", "FAKE-Ben", "1980", "6", "1");
        patient("FAKE-AltC", "FAKE-Cat", "1982", "12", "31");
        patient("FAKE-Com, Jr", "FAKE-Dan", "1990", "01", "01");
        em.flush();
        Map<String, String> criteria = new HashMap<>(Map.of("family", family));
        if (given != null) {
            criteria.put("given", given);
        }
        if (birthdate != null) {
            criteria.put("birthdate", birthdate);
        }

        assertThat(search(criteria).getEntry().stream()
                .map(entry -> ((org.hl7.fhir.r4.model.Patient) entry.getResource()).getNameFirstRep()
                        .getGivenAsSingleString().replace("FAKE-", ""))
                .toList()).containsExactlyInAnyOrder(expected.isEmpty() ? new String[0] : expected.split(" "));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ge1980-01-01", "1980-13", "1980-02-30", "80", "FAKE", "1980-05-01T10:00:00Z"})
    @DisplayName("should refuse a birth date it cannot search for instead of finding nobody")
    void shouldRefuseABirthDate_thatCannotBeRead(String birthdate) {
        assertThatThrownBy(() -> search(Map.of("family", "FAKE-Alt", "birthdate", birthdate)))
                .isInstanceOfSatisfying(SmartProtocolException.class, refusal -> {
                    assertThat(refusal.getHttpStatus()).isEqualTo(400);
                    assertThat(refusal.getMessage()).doesNotContain(birthdate);
                });
    }

    private Bundle search(Map<String, String> criteria) {
        return rest.searchResources(CLINICIAN, "Patient", criteria, "https://emr.example.test/fhir/r4", "corr");
    }

    private static List<String> ids(Bundle bundle) {
        return bundle.getEntry().stream().map(entry -> entry.getResource().getIdElement().getIdPart()).toList();
    }

    private String patient(String family, String given, String year, String month, String day) throws Exception {
        Demographic patient = new Demographic();
        EntityDataGenerator.generateTestDataForModelClass(patient);
        patient.setLastName(family);
        patient.setFirstName(given);
        patient.setYearOfBirth(year);
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        patient.setPatientStatus("AC");
        em.persist(patient);
        return String.valueOf(patient.getDemographicNo());
    }
}
