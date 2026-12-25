/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

/** Which custodian and which person CARLOS names to OLIS in an HL7 query. */
@Tag("unit")
@DisplayName("OLIS HL7 queries name who asks")
class OlisHl7RequesterUnitTest {

    private static final Instant START = Instant.parse("2026-12-17T05:00:00Z");
    private static final String DOCTOR = "@ZRP.1.1^900001~@ZRP.1.13^MDL~@ZRP.1.22.1^ON~@ZRP.1.22.3^HL70347"
            + "~@ZRP.1.2^FAKE-LAST~@ZRP.1.3^FAKE-FIRST~@ZRP.1.4^";

    private final OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
    private final OlisSoapTransport transport = mock(OlisSoapTransport.class);
    private final ProviderDao providerDao = mock(ProviderDao.class);
    private final OlisDecryptedSoapCredentials settings = mock(OlisDecryptedSoapCredentials.class);
    private OlisQueryGateway gateway;

    @BeforeEach
    void connect() {
        OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), any())).thenReturn(true);
        when(settings.getSendingApplication()).thenReturn("2.16.840.1.113883.3.239.14:AZ123");
        when(settings.getSendingFacility()).thenReturn("FAKE_PRODUCT");
        when(vault.loadDecryptedSoapCredentials()).thenReturn(settings);
        when(transport.send(any(), any())).thenReturn(new OlisSoapResponse(true, 200, null, "MSH|FAKE", null, null, 5L));
        gateway = new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                new OlisHl7QueryBuilder(), transport, mock(OlisAuditLogService.class),
                mock(OlisConsentOverrideCoordinator.class), rights, providerDao, new OlisHl7v251ResponseParser(),
                Clock.systemUTC());
    }

    @Test
    void shouldNameTheClinicianTwice_whenTheRecordHoldsALicence() {
        gateway.executeHl7ClinicianQuery(login(provider("101", "900001", "CPSO")), patientQuery());

        assertThat(sentSegment("ZSH")).isEqualTo("ZSH|101|FAKE-FIRST FAKE-LAST");
        assertThat(sentSegment("SPR")).contains(DOCTOR);
    }

    @Test
    void shouldNameTheOrganization_whenTheClinicianHasNoLicenceThatOlisKnows() {
        when(settings.getHicId()).thenReturn("2.16.840.1.113883.3.59.1:4004");
        when(settings.getHicName()).thenReturn("FAKE Clinic");

        gateway.executeHl7ClinicianQuery(login(provider("102", "700001", "CNORN")), patientQuery());

        assertThat(sentSegment("ZSH")).isEqualTo("ZSH|102|FAKE-FIRST FAKE-LAST");
        assertThat(sentSegment("SPR")).contains("@ZRP.1.1^2.16.840.1.113883.3.59.1:4004~@ZRP.1.13^ISO")
                .contains("@ZRP.1.2^FAKE Clinic").doesNotContain("700001");
    }

    @Test
    void shouldRefuseToAsk_whenNoCustodianIsKnown() {
        when(settings.getHicId()).thenReturn("FAKE-HIC");
        when(settings.getHicName()).thenReturn("FAKE Clinic");

        assertThatThrownBy(() -> gateway.executeHl7ClinicianQuery(login(provider("102", null, null)), patientQuery()))
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("licence number");
        verifyNoInteractions(transport);
    }

    /** The specification names the practitioner in both places when an automatic process asks for that person. */
    @Test
    void shouldNameThePolledPractitionerTwice_forAScheduledPoll() {
        when(providerDao.getProvider("103")).thenReturn(provider("103", null, null));

        gateway.executeSystemPollQuery(practitionerPoll().forProvider("103").build(), "SYSTEM");

        assertThat(sentSegment("ZSH")).isEqualTo("ZSH|103|FAKE-FIRST FAKE-LAST");
        assertThat(sentSegment("SPR")).contains(DOCTOR);
    }

    @Test
    void shouldNameThePersonWhoStartedIt_forAManualPoll() {
        Provider administrator = provider("104", null, null);
        administrator.setFirstName("FAKE-ADMIN");
        when(providerDao.getProvider("103")).thenReturn(provider("103", null, null));
        when(providerDao.getProvider("104")).thenReturn(administrator);

        gateway.executeSystemPollQuery(practitionerPoll().forProvider("103").build(), "104");

        assertThat(sentSegment("ZSH")).isEqualTo("ZSH|104|FAKE-ADMIN FAKE-LAST");
        assertThat(sentSegment("SPR")).contains(DOCTOR);
    }

    @Test
    void shouldSayThatThePollIsIncomplete_whenNoProviderRecordMatches() {
        assertThatThrownBy(() -> gateway.executeSystemPollQuery(practitionerPoll().build(), "SYSTEM"))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("QUERY_INCOMPLETE"));
        verifyNoInteractions(transport);
    }

    private String sentSegment(String name) {
        ArgumentCaptor<OlisSoapRequest> sent = ArgumentCaptor.forClass(OlisSoapRequest.class);
        Mockito.verify(transport).send(sent.capture(), any());
        return sent.getValue().hl7Payload().lines().filter(line -> line.startsWith(name + "|")).findFirst().orElse("");
    }

    private static OlisHl7QueryRequest patientQuery() {
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01).demographicNo(1).patientHin("0000000001")
                .patientDob(LocalDate.of(1985, 5, 10)).startTimestamp(START).build();
    }

    private static OlisHl7QueryRequest.Builder practitionerPoll() {
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04).practitioner("900001", "MDL").startTimestamp(START);
    }

    private static LoggedInInfo login(Provider provider) {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(provider);
        return login;
    }

    private static Provider provider(String number, String licence, String licenceType) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName("FAKE-FIRST");
        provider.setLastName("FAKE-LAST");
        provider.setPractitionerNo(licence);
        provider.setPractitionerNoType(licenceType);
        return provider;
    }
}
