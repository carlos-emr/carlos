/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.service;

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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Exercise the HL7 to SOAP handoff and the audit record on either side of the transport boundary. */
@Tag("unit")
class OlisQueryGatewayUnitTest {
    private final OlisSoapTransport transport = mock(OlisSoapTransport.class);
    private final OlisAuditLogService audit = mock(OlisAuditLogService.class);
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
                new OlisHl7QueryBuilder(), transport, audit, mock(OlisConsentOverrideCoordinator.class),
                mock(SecurityInfoManager.class));
    }

    private String verifyDispatch() {
        var request = ArgumentCaptor.forClass(OlisSoapRequest.class);
        verify(transport).send(request.capture(), same(credentials));
        var envelope = request.getValue();
        assertThat(envelope.submitterId()).isEqualTo("FAKE-ID");
        assertThat(envelope.submitterRole()).isEqualTo("SYSTEM");
        assertThat(envelope.submitterOrganization()).isEqualTo("Fake Clinic");
        assertThat(envelope.hl7Payload()).contains("|TEST|FAKE_CLINIC|OLIS|OLIS|", "FAKE-FACILITY",
                "|QBP^Z06^QBP_Q11|" + envelope.clientTransactionId() + "|P|2.5.1");
        assertThat(credentials.getMtlsKeystoreBytes()).containsExactly(0);
        assertThat(credentials.getWssKeystoreBytes()).containsExactly(0);
        return envelope.clientTransactionId();
    }

    @Test
    void shouldCorrelateTheHl7PollWithTheSoapAndAuditTransactions() {
        var response = new OlisSoapResponse(true, 200, "server-id", "synthetic", null, null, 17L);
        when(transport.send(any(), same(credentials))).thenReturn(response);
        assertThat(gateway().executeSystemPollQuery(poll, null)).isEqualTo(response);
        String clientId = verifyDispatch();
        verify(audit).recordTransaction("SYSTEM", null, OlisTransactionLog.Transport.HL7_SOAP,
                "Z06", OlisTransactionLog.Outcome.SUCCESS, 200, clientId, "server-id", null, null,
                null, false, 1, 17L, null, null);
    }

    @Test
    void shouldRetainClientCorrelationAndReportTimeout_whenTheSoapCallFails() {
        var failure = new OlisTransportException("TIMEOUT", "SOAP_TIMEOUT", "synthetic");
        when(transport.send(any(), same(credentials))).thenThrow(failure);
        assertThatThrownBy(() -> gateway().executeSystemPollQuery(poll, " actor ")).isSameAs(failure);
        String clientId = verifyDispatch();
        verify(audit).recordTransaction("actor", null, OlisTransactionLog.Transport.HL7_SOAP,
                "Z06", OlisTransactionLog.Outcome.TIMEOUT, null, clientId, null, null, null,
                null, false, 0, 0L, "TIMEOUT", "SOAP_TIMEOUT");
    }
}
