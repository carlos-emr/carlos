/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.service;

import java.util.Map;

import org.hl7.fhir.dstu3.model.Bundle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.commn.dao.CVCImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsentDao;
import io.github.carlos_emr.carlos.commn.model.CVCImmunization;
import io.github.carlos_emr.carlos.commn.model.Consent;
import io.github.carlos_emr.carlos.integration.fhir.api.DHIR;
import io.github.carlos_emr.carlos.integration.fhir.builder.FhirBundleBuilder;
import io.github.carlos_emr.carlos.integration.fhir.manager.OscarFhirResourceManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** An immunization is prepared for the repository only if it was given and the patient has agreed to share its kind. */
@DisplayName("Preparing an immunization for the DHIR")
@Tag("unit")
@Tag("fast")
@Tag("prevention")
class DhirReviewServiceUnitTest {

    private final CVCImmunizationDao immunizations = mock(CVCImmunizationDao.class);
    private final ConsentDao consents = mock(ConsentDao.class);
    private final OscarFhirResourceManager resourceManager = mock(OscarFhirResourceManager.class);
    private final ClinicDAO clinicDao = mock(ClinicDAO.class);
    private final LoggedInInfo user = new LoggedInInfo();
    private final DhirReviewService service = new DhirReviewService(immunizations, consents, resourceManager, clinicDao);

    private static PreventionCommand prevention(String given) {
        return new PreventionCommand("42", null, "Flu", "2026-09-01", "999998", null, given, null, false, "123", null, null, Map.of());
    }

    private void vaccine(boolean ispa) {
        CVCImmunization vaccine = new CVCImmunization();
        vaccine.setIspa(ispa);
        when(immunizations.findBySnomedConceptId("123")).thenReturn(vaccine);
    }

    private void consent(String type, boolean optout) {
        Consent consent = new Consent();
        consent.setOptout(optout);
        when(consents.findByDemographicAndConsentType(42, type)).thenReturn(consent);
    }

    private Bundle prepare(String given) {
        Bundle bundle = new Bundle();
        FhirBundleBuilder builder = mock(FhirBundleBuilder.class);
        when(builder.getBundle()).thenReturn(bundle);
        try (MockedStatic<DHIR> dhir = mockStatic(DHIR.class)) {
            dhir.when(() -> DHIR.getFhirBundleBuilder(user, 42, 100, resourceManager, clinicDao)).thenReturn(builder);
            return service.prepare(user, prevention(given), 100).orElse(null);
        }
    }

    @ParameterizedTest
    @CsvSource({"true,dhir_ispa_consent,dhir_non_ispa_consent", "false,dhir_non_ispa_consent,dhir_ispa_consent"})
    void shouldAskForTheConsent_ofTheKindOfTheVaccine(boolean ispa, String needed, String other) {
        vaccine(ispa);
        consent(other, false);
        assertThat(prepare("given")).isNull();

        consent(needed, true);
        assertThat(prepare("given")).isNull();

        consent(needed, false);
        assertThat(prepare("given")).isNotNull();
        assertThat(prepare("given_ext")).isNotNull();
    }

    @Test
    void shouldAskForTheGeneralConsent_forAVaccineThatTheCatalogueDoesNotKnow() {
        consent("dhir_non_ispa_consent", false);

        assertThat(prepare("given")).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"refused", "ineligible", "never", "previous", ""})
    void shouldPrepareNothing_whenNothingWasGiven(String given) {
        consent("dhir_non_ispa_consent", false);

        assertThat(prepare(given)).isNull();
    }
}
