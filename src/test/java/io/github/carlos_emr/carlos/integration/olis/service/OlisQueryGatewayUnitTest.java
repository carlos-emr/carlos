/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Exercise the HL7 to SOAP handoff and the audit record on either side of the transport boundary. */
@Tag("unit")
class OlisQueryGatewayUnitTest {
    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();
    private final OlisDecryptedSoapCredentials credentials = new OlisDecryptedSoapCredentials(
            "https://example.invalid/HIAL", "2.16.840.1.113883.3.239.14:AZ123", "FAKE_PRODUCT", null, null,
            10, 45, 65536, new byte[]{1}, null, new byte[]{2}, null, "synthetic");
    private final OlisHl7QueryRequest poll = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
            .facilityId("2.16.840.1.113883.3.59.1:4004").forProvider("101")
            .startTimestamp(OlisHl7GatewayHarness.NOW.minusSeconds(3600))
            .endTimestamp(OlisHl7GatewayHarness.NOW).build();
    private OlisSoapRequest dispatched;

    @BeforeEach
    void configure() {
        when(olis.providers.getProvider("101")).thenReturn(OlisHl7GatewayHarness.doctor());
        when(olis.vault.loadDecryptedSoapCredentials()).thenReturn(credentials);
    }

    private OlisTransactionLog verifyDispatch(String profile) {
        assertThat(olis.transactions).hasSize(1);
        var row = olis.transactions.getFirst();
        assertThat(row.getQueryProfile()).isEqualTo(profile);
        assertThat(row.getTransport()).isEqualTo("HL7_SOAP");
        assertThat(row.getXRequestId()).isEqualTo(dispatched.clientTransactionId());
        assertThat(dispatched.hl7Payload()).contains("|^2.16.840.1.113883.3.239.14:AZ123^ISO|FAKE_PRODUCT|^OLIS^X500|",
                "|SPQ^" + profile + "^SPQ_Q08|" + dispatched.clientTransactionId() + "|P|2.3.1");
        assertThat(credentials.getMtlsKeystoreBytes()).containsExactly(0);
        assertThat(credentials.getWssKeystoreBytes()).containsExactly(0);
        return row;
    }

    @Test
    void shouldCorrelateTheHl7PollWithTheSoapAndAuditTransactions() {
        var response = new OlisSoapResponse(true, 200, null, OlisHl7GatewayHarness.reply("AA", "OK", null, 1),
                null, null, 17L);
        olis.olisAnswers(request -> {
            dispatched = request;
            return response;
        });
        assertThat(olis.gateway.executeSystemPollQuery(poll, null)).isEqualTo(response.withTransactionLogId(401L));
        var row = verifyDispatch("Z06");
        assertThat(dispatched.hl7Payload()).contains("2.16.840.1.113883.3.59.1:4004");
        assertThat(row.getProviderNo()).isEqualTo("SYSTEM");
        assertThat(row.getOutcome()).isEqualTo("SUCCESS");
        assertThat(row.getHttpStatus()).isEqualTo(200);
        assertThat(row.getResultCount()).isOne();
        assertThat(row.getDurationMs()).isEqualTo(17L);
    }

    @Test
    void shouldLinkInlineConsentToTheFailedTransaction_whenAClinicianQueryReturnsASoapFault() {
        var query = OlisHl7GatewayHarness.patientQuery()
                .inlineConsentOverride("900001", "MDL", "Z", PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS,
                        "Synthetic justification").build();
        olis.olisAnswers(request -> {
            dispatched = request;
            return new OlisSoapResponse(false, 500, null, null, "Client", "SOAP_FAULT", 23L);
        });

        var response = olis.gateway.executeHl7ClinicianQuery(OlisHl7GatewayHarness.login(), query);

        var row = verifyDispatch("Z01");
        assertThat(response.transactionLogId()).isEqualTo(row.getId());
        assertThat(response.completion()).isEqualTo(OlisHl7SearchResult.Completion.STOPPED);
        assertThat(dispatched.hl7Payload()).contains("@ZPD.1^Z");
        assertThat(row.getOutcome()).isEqualTo("SERVER_ERROR");
        assertThat(row.getHttpStatus()).isEqualTo(500);
        assertThat(row.isConsentOverrideUsed()).isTrue();
        assertThat(row.getErrorCategory()).isEqualTo("SOAP_FAULT");
        assertThat(row.getDiagnosticCode()).isEqualTo("Client");
        assertThat(row.getDurationMs()).isEqualTo(23L);
        assertThat(olis.overrides).singleElement().satisfies(record -> {
            assertThat(record.getTransactionLogId()).isEqualTo(row.getId());
            assertThat(record.getPcoiOutcomeCode()).isEqualTo("HL7_FAULT");
            assertThat(record.getReasonText()).isEqualTo("Synthetic justification");
        });
    }

    @Test
    void shouldRetainClientCorrelationAndReportTimeout_whenTheSoapCallFails() {
        var failure = new OlisTransportException("TIMEOUT", "NO_ANSWER_IN_TIME", "synthetic");
        olis.olisAnswers(request -> {
            dispatched = request;
            throw failure;
        });
        assertThatThrownBy(() -> olis.gateway.executeSystemPollQuery(poll, " actor ")).isSameAs(failure);
        var row = verifyDispatch("Z06");
        assertThat(row.getProviderNo()).isEqualTo("actor");
        assertThat(row.getOutcome()).isEqualTo("TIMEOUT");
        assertThat(row.getHttpStatus()).isNull();
        assertThat(row.getErrorCategory()).isEqualTo("TIMEOUT");
        assertThat(row.getDiagnosticCode()).isEqualTo("NO_ANSWER_IN_TIME");
    }
}
