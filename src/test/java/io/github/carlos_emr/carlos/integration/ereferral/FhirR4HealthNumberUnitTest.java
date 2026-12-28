/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ereferral;

import static org.mockito.ArgumentMatchers.eq;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.util.List;
import java.util.Map;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Identifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Under which naming system a health number reaches an application. Each province and territory has
 * its own, registered in the Canadian URI Registry; a ten-digit number of another province looks
 * like an Ontario one, so a wrong name cannot be noticed by the application.
 */
@Tag("unit")
@DisplayName("FHIR R4 Patient: naming system of the health number")
class FhirR4HealthNumberUnitTest {

    private static final String SYSTEMS = "https://fhir.infoway-inforoute.ca/NamingSystem/";
    private static final String ONTARIO = SYSTEMS + "ca-on-patient-hcn";
    private static final String VERSION_CODE =
            "http://ehealthontario.ca/fhir/StructureDefinition/ext-id-health-card-version-code";

    @Test
    @DisplayName("should name the Ontario system and give the version code of an Ontario card")
    void shouldGiveTheVersionCode_ofAnOntarioCard() {
        Identifier number = onlyIdentifier(patient("ON", "9990-000-002", " VX "));

        assertThat(number.getSystem()).isEqualTo(ONTARIO);
        assertThat(number.getValue()).isEqualTo("9990000002");
        assertThat(number.getExtensionString(VERSION_CODE)).isEqualTo("VX");
        assertThat(onlyIdentifier(patient("on ", "9990000002", "")).hasExtension()).isFalse();
        assertThat(onlyIdentifier(patient("CA-ON", "9990000002", null)).getSystem()).isEqualTo(ONTARIO);
    }

    @ParameterizedTest(name = "card type {0}")
    @CsvSource({"AB, ab", "BC, bc", "MB, mb", "NB, nb", "NL, nl", "NF, nl", "NS, ns", "NT, nt", "NU, nu", "PE, pe",
            "QC, qc", "SK, sk", "YT, yt", "qc, qc"})
    @DisplayName("should name the system of the province or territory that issued the card")
    void shouldNameTheIssuingProvince_forACardFromElsewhereInCanada(String cardType, String code) {
        Identifier number = onlyIdentifier(patient(cardType, "FAKQ 8051 0217", "VX"));

        assertThat(number.getSystem()).isEqualTo(SYSTEMS + "ca-" + code + "-patient-healthcare-id");
        assertThat(number.getValue()).isEqualTo("FAKQ80510217");
        assertThat(number.hasExtension()).isFalse();
    }

    @ParameterizedTest(name = "card type \"{0}\"")
    @ValueSource(strings = {"OT", "US-NY", "", "  ", "null", "-50"})
    @DisplayName("should give the number without a system when CARLOS does not know who issued the card")
    void shouldNameNoSystem_forACardOfAnUnknownIssuer(String cardType) {
        Identifier number = onlyIdentifier(patient("null".equals(cardType) ? null : cardType, "9990000002", "VX"));

        assertThat(number.hasSystem()).isFalse();
        assertThat(number.getValue()).isEqualTo("9990000002");
        assertThat(number.getType().getCodingFirstRep().getCode()).isEqualTo("JHN");
        assertThat(number.getType().getText()).isNotBlank();
        assertThat(number.hasExtension()).isFalse();
    }

    @ParameterizedTest(name = "{0} finds {1}")
    @CsvSource({
            "9990000002, 1 2 3",
            "ca-on-patient-hcn|9990000002, 1",
            "ca-bc-patient-healthcare-id|9990000002, 2",
            "ca-qc-patient-healthcare-id|9990000002, ''",
            "|9990000002, 3"})
    @DisplayName("should find only the patients whose number has the system the search names")
    void shouldFindThePatients_byTheSystemOfTheSearch(String identifier, String expected) {
        String sent = identifier.startsWith("ca-") ? SYSTEMS + identifier : identifier;

        Bundle found = service().searchResources(
                new SmartAuthorizationService.SmartPrincipal("g-hcn", "smart-app", "999998", 1, null, null, null,
                        "user/*.rs", null, "NATIVE_MFA"),
                "Patient", Map.of("identifier", sent), "https://emr.example.test/carlos/fhir/r4", "corr-hcn");

        assertThat(String.join(" ", found.getEntry().stream()
                .map(entry -> entry.getResource().getIdElement().getIdPart()).toList())).isEqualTo(expected);
        assertThat(found.getTotal()).isEqualTo(found.getEntry().size());
    }

    private static FhirR4RestService service() {
        SmartFeatureAvailability ontario = mock(SmartFeatureAvailability.class);
        when(ontario.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq((String) null))).thenReturn(true);
        when(security.hasPrivilege(any(), anyString(), anyString(), any(String.class))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), anyInt())).thenReturn(true);
        DemographicDao demographicDao = mock(DemographicDao.class);
        Demographic ontarian = patient("ON", "9990000002", "VX");
        Demographic visitor = patient("BC", "9990000002", null);
        visitor.setDemographicNo(2);
        Demographic unknown = patient(null, "9990000002", null);
        unknown.setDemographicNo(3);
        List<Demographic> holders = List.of(ontarian, visitor, unknown);
        when(demographicDao.searchByNormalizedHealthCard("9990000002")).thenReturn(holders);
        holders.forEach(holder ->
                when(demographicDao.getDemographicById(holder.getDemographicNo())).thenReturn(holder));
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnly(any(), anyString(), anyString(), any())).thenReturn(true);
        var rest = new FhirR4RestService(ReferralTestPolicy.enabled(ontario), demographicDao, null, null,
                mock(EReferralRequestDao.class), null, null, security, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        return rest;
    }

    private static Identifier onlyIdentifier(Demographic patient) {
        return assertThat(ClinicalResourceMapper.toFhirPatient(patient).getIdentifier())
                .singleElement().actual();
    }

    private static Demographic patient(String cardType, String number, String version) {
        Demographic d = new Demographic();
        d.setDemographicNo(1);
        d.setLastName("FAKE-Card");
        d.setHcType(cardType);
        d.setHin(number);
        d.setVer(version);
        return d;
    }
}
