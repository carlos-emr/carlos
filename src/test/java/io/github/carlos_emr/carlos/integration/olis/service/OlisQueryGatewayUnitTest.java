/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Exercise the HL7 to SOAP handoff and the audit record on either side of the transport boundary. */
@Tag("unit")
class OlisQueryGatewayUnitTest {
    private final OlisSoapTransport transport = mock(OlisSoapTransport.class);
    private final OlisAuditLogService audit = mock(OlisAuditLogService.class);
    private final OlisConsentOverrideCoordinator consent = mock(OlisConsentOverrideCoordinator.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final OlisDecryptedSoapCredentials credentials = new OlisDecryptedSoapCredentials(
            "https://example.invalid/HIAL", "TEST", "FAKE_CLINIC", "FAKE-ID", "Fake Clinic",
            10, 45, 4096, new byte[]{1}, null, new byte[]{2}, null, "synthetic");
    private final OlisHl7QueryRequest poll = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
            .facilityId("FAKE-FACILITY").build();

    private OlisQueryGateway gateway() {
        var availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);
        var vault = mock(OlisCredentialVaultService.class);
        when(vault.loadDecryptedSoapCredentials()).thenReturn(credentials);
        return new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                new OlisHl7QueryBuilder(), transport, audit, consent, security);
    }

    private OlisSoapRequest verifyDispatch() {
        var request = ArgumentCaptor.forClass(OlisSoapRequest.class);
        verify(transport).send(request.capture(), same(credentials));
        var envelope = request.getValue();
        assertThat(envelope.submitterId()).isEqualTo("FAKE-ID");
        assertThat(envelope.submitterOrganization()).isEqualTo("Fake Clinic");
        assertThat(envelope.hl7Payload()).contains("|TEST|FAKE_CLINIC|OLIS|OLIS|");
        assertThat(credentials.getMtlsKeystoreBytes()).containsExactly(0);
        assertThat(credentials.getWssKeystoreBytes()).containsExactly(0);
        return envelope;
    }

    private String verifyPollDispatch() {
        var envelope = verifyDispatch();
        assertThat(envelope.submitterRole()).isEqualTo("SYSTEM");
        assertThat(envelope.hl7Payload()).contains("FAKE-FACILITY",
                "|QBP^Z06^QBP_Q11|" + envelope.clientTransactionId() + "|P|2.5.1");
        return envelope.clientTransactionId();
    }

    @Test
    void shouldCorrelateTheHl7PollWithTheSoapAndAuditTransactions() {
        var response = new OlisSoapResponse(true, 200, "server-id", "synthetic", null, null, 17L);
        when(transport.send(any(), same(credentials))).thenReturn(response);
        assertThat(gateway().executeSystemPollQuery(poll, null)).isEqualTo(response);
        String clientId = verifyPollDispatch();
        verify(audit).recordTransaction("SYSTEM", null, OlisTransactionLog.Transport.HL7_SOAP,
                "Z06", OlisTransactionLog.Outcome.SUCCESS, 200, clientId, "server-id", null, null,
                null, false, 1, 17L, null, null);
    }

    @Test
    void shouldLinkInlineConsentToTheFailedTransaction_whenAClinicianQueryReturnsASoapFault() {
        var clinician = new LoggedInInfo();
        clinician.setLoggedInProvider(new Provider("999998"));
        when(security.hasPrivilege(clinician, "_lab", "r", "1001")).thenReturn(true);
        when(security.hasPrivilege(clinician, "_olis", "r", "1001")).thenReturn(true);
        when(security.hasPrivilege(clinician, "_demographic", "r", "1001")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(clinician, 1001)).thenReturn(true);
        var basis = PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS;
        var query = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01)
                .demographicNo(1001).patientHin("0000000001").patientDob(LocalDate.of(1985, 5, 10))
                .inlineConsentOverride("FAKE-CPSO-1", "MDL", "B", basis, "Synthetic justification")
                .build();
        var fault = new OlisSoapResponse(false, 500, null, null, "Client", "SOAP_FAULT", 23L);
        when(transport.send(any(), same(credentials))).thenReturn(fault);
        var transaction = new OlisTransactionLog();
        transaction.setId(42L);
        when(audit.recordTransaction(eq("999998"), eq(1001), eq(OlisTransactionLog.Transport.HL7_SOAP),
                eq("Z01"), eq(OlisTransactionLog.Outcome.SERVER_ERROR), eq(500), anyString(), isNull(),
                isNull(), isNull(), isNull(), eq(true), eq(0), eq(23L), eq("SOAP_FAULT"), eq("Client")))
                .thenReturn(transaction);

        var response = gateway().executeHl7ClinicianQuery(clinician, query);

        assertThat(response).isEqualTo(new OlisSoapResponse(false, 500, null, null,
                "Client", "SOAP_FAULT", 23L, 42L));
        var envelope = verifyDispatch();
        assertThat(envelope.submitterRole()).isEqualTo("PRACTITIONER");
        assertThat(envelope.hl7Payload()).contains("|QBP^Z01^QBP_Q11|" + envelope.clientTransactionId() + "|P|2.5.1",
                "|B^FAKE-CPSO-1^MDL^PATIENT_EXPRESS");
        verify(audit).recordTransaction("999998", 1001, OlisTransactionLog.Transport.HL7_SOAP,
                "Z01", OlisTransactionLog.Outcome.SERVER_ERROR, 500, envelope.clientTransactionId(), null,
                null, null, null, true, 0, 23L, "SOAP_FAULT", "Client");
        verify(consent).recordHl7InlineOverride("999998", 1001, basis, "Synthetic justification", 42L);
        verifyNoMoreInteractions(audit, consent);
    }

    @Test
    void shouldRetainClientCorrelationAndReportTimeout_whenTheSoapCallFails() {
        var failure = new OlisTransportException("TIMEOUT", "SOAP_TIMEOUT", "synthetic");
        when(transport.send(any(), same(credentials))).thenThrow(failure);
        assertThatThrownBy(() -> gateway().executeSystemPollQuery(poll, " actor ")).isSameAs(failure);
        String clientId = verifyPollDispatch();
        verify(audit).recordTransaction("actor", null, OlisTransactionLog.Transport.HL7_SOAP,
                "Z06", OlisTransactionLog.Outcome.TIMEOUT, null, clientId, null, null, null,
                null, false, 0, 0L, "TIMEOUT", "SOAP_TIMEOUT");
    }
}
