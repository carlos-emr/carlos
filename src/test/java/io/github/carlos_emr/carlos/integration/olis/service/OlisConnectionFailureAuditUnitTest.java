/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/** What an administrator and the consent override log are told when the connection to OLIS fails. */
@Tag("unit")
@DisplayName("OLIS HL7 connection failures in alert and override log")
class OlisConnectionFailureAuditUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T18:00:00Z");

    @ParameterizedTest
    @CsvSource({
            "CERTIFICATE_REFUSED,    TLS_OR_SIGNATURE_ERROR, a certificate was refused",
            "CERTIFICATE_EXPIRED,    TLS_OR_SIGNATURE_ERROR, a certificate has expired",
            "REPLY_SIGNER_EXPIRED,   TLS_OR_SIGNATURE_ERROR, the certificate that signed the answer has expired",
            "HOST_UNKNOWN,           POLL_OUTAGE,            the host name of the OLIS address is unknown",
            "TIMEOUT,                POLL_OUTAGE,            OLIS did not answer in time"})
    void shouldNameTheCause_inTheOutageAlert(String category, OlisAlertEvent.AlertType type, String words) {
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeSystemPollQuery(any(), anyString()))
                .thenThrow(new OlisTransportException(category, "FAKE_CODE", "FAKE"));

        String alert = alertAfterPolling(gateway, target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "MDL", "900001",
                "FAKE-10"), category, type);

        assertThat(alert).contains("category=" + category).contains(words);
    }

    /** Nobody sees the refusal of a scheduled poll, so the alert has to say which entries to look at. */
    @ParameterizedTest
    @CsvSource({
            "PROVIDER_Z04, MDL, 900001,           101, FAKE-SYSTEM,        system and conformance identifiers",
            "PROVIDER_Z04, NUR, 900001,           101, 2.16.840.1.1:FAKE,  licence type",
            "PROVIDER_Z04, MDL, 900001,           102, 2.16.840.1.1:FAKE,  provider number",
            "FACILITY_Z06, HIC, 2.16.840.1.1:4004,   , 2.16.840.1.1:FAKE,  provider number",
            "FACILITY_Z06, HIC, 900001,           101, 2.16.840.1.1:FAKE,  facility number"})
    void shouldSayWhatToCheck_whenAPollCannotBePutTogether(
            String scope, String licenceType, String number, String providerNo, String system, String toCheck) {
        OlisSoapTransport transport = mock(OlisSoapTransport.class);
        ProviderDao providers = mock(ProviderDao.class);
        when(providers.getProvider("101")).thenReturn(doctor());
        OlisQueryGateway gateway = gateway(system, transport, providers, mock(OlisAuditLogService.class),
                mock(OlisConsentOverrideCoordinator.class));

        String alert = alertAfterPolling(gateway, target(scope, licenceType, number, providerNo), "QUERY_INCOMPLETE",
                OlisAlertEvent.AlertType.POLL_OUTAGE);

        assertThat(alert).contains("could not write the query; check").contains(toCheck).endsWith(")");
        assertThat(alert.length()).as("room in the alert table").isLessThanOrEqualTo(255);
        verifyNoInteractions(transport);
    }

    private static OlisProviderPollState target(
            String scope, String licenceType, String licenceNumber, String providerNo) {
        OlisProviderPollState target = new OlisProviderPollState();
        target.setId(10L);
        target.setProviderNo(providerNo);
        target.setScopeType(scope);
        target.setLicenseType(licenceType);
        target.setLicenseNumber(licenceNumber);
        target.setLastPollTimestamp(NOW.minusSeconds(3600));
        return target;
    }

    /** Runs a scheduled poll that fails for the given cause and returns the text of its alert. */
    private static String alertAfterPolling(OlisQueryGateway gateway, OlisProviderPollState target, String category,
            OlisAlertEvent.AlertType type) {
        OlisConfig settings = new OlisConfig();
        settings.setEnabled(true);
        settings.setHl7SoapEnabled(true);
        settings.setOutageAlertThreshold(1);
        settings.setLastSuccessAt(NOW.minusSeconds(3600));
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(settings));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(settings));
        OlisProviderPollStateDao targets = mock(OlisProviderPollStateDao.class);
        when(targets.findEnabledTargets()).thenReturn(List.of(target));
        when(targets.findForUpdate(10L)).thenReturn(target);
        OlisPollLockDao lock = mock(OlisPollLockDao.class);
        when(lock.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lock.renewLease(any(), any(), any(), any(), any())).thenReturn(true);
        OlisPollRunDao runs = mock(OlisPollRunDao.class);
        when(runs.saveOrUpdate(any())).thenAnswer(call -> call.getArgument(0));
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        OlisPollRun run = new OlisPollingOrchestrator(new OlisFeatureAvailability(() -> "ON"), configDao, targets, lock,
                runs, gateway, audit, mock(SecurityInfoManager.class), transactions,
                Clock.fixed(NOW, ZoneOffset.UTC)).runScheduledPoll();

        assertThat(run.getErrorCategory()).isEqualTo(category);
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(audit).recordAlertOnce(eq(type), eq(OlisAlertEvent.Severity.CRITICAL), text.capture(), eq("SYSTEM"));
        return text.getValue();
    }

    private static OlisQueryGateway gateway(String system, OlisSoapTransport transport, ProviderDao providers,
            OlisAuditLogService audit, OlisConsentOverrideCoordinator overrides) {
        OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(LoggedInInfo.class), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), any())).thenReturn(true);
        OlisDecryptedSoapCredentials settings = mock(OlisDecryptedSoapCredentials.class);
        when(settings.getSendingApplication()).thenReturn(system);
        when(settings.getSendingFacility()).thenReturn("FAKE_PRODUCT");
        OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
        when(vault.loadDecryptedSoapCredentials()).thenReturn(settings);
        return new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                new OlisHl7QueryBuilder(), transport, audit, overrides, rights, providers,
                new OlisHl7v251ResponseParser(), Clock.systemUTC());
    }

    private static Provider doctor() {
        Provider doctor = new Provider();
        doctor.setProviderNo("101");
        doctor.setLastName("FAKE-LAST");
        doctor.setFirstName("FAKE-FIRST");
        doctor.setPractitionerNo("900001");
        doctor.setPractitionerNoType("CPSO");
        return doctor;
    }

    /** The override is on record in every case; its result tells whether the query may have reached OLIS. */
    @ParameterizedTest
    @CsvSource({
            "CERTIFICATE_REFUSED, SERVER_CERTIFICATE_REFUSED, HL7_NOT_SENT, TRANSPORT_ERROR",
            "TIMEOUT,             CONNECT_TIMED_OUT,          HL7_NOT_SENT, TIMEOUT",
            "TIMEOUT,             NO_ANSWER_IN_TIME,          HL7_UNKNOWN,  TIMEOUT"})
    void shouldRecordTheOverride_whetherOrNotTheQueryReachedOlis(String category, String code,
            OlisConsentOverrideLog.Hl7Result result, OlisTransactionLog.Outcome outcome) {
        OlisSoapTransport transport = mock(OlisSoapTransport.class);
        when(transport.send(any(), any())).thenThrow(new OlisTransportException(category, code, "FAKE"));
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        OlisConsentOverrideCoordinator overrides = mock(OlisConsentOverrideCoordinator.class);
        OlisConsentOverrideLog record = new OlisConsentOverrideLog();
        when(overrides.recordHl7InlineOverride(
                "101", 7, PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS, "FAKE reason")).thenReturn(record);
        OlisQueryGateway gateway = gateway("2.16.840.1.113883.3.239.14:AZ123", transport, mock(ProviderDao.class),
                audit, overrides);
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("101");
        when(login.getLoggedInProvider()).thenReturn(doctor());

        assertThatThrownBy(() -> gateway.executeHl7ClinicianQuery(login,
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01).demographicNo(7).patientHin("0000000001")
                        .patientDob(LocalDate.of(1985, 5, 10)).patientSex("F").startTimestamp(NOW.minusSeconds(86400))
                        .endTimestamp(NOW)
                        .inlineConsentOverride("900001", "MDL", "Z",
                                PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS, "FAKE reason")
                        .build()))
                .isInstanceOf(OlisTransportException.class);

        verify(audit).recordTransaction(eq("101"), eq("101"), eq(7), any(), eq("Z01"), eq(outcome), any(), anyString(),
                any(), any(), any(), any(), eq(true), anyInt(), anyLong(), eq(category), eq(code));
        verify(overrides).recordHl7Result(record, result, null);
    }
}
