/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static io.github.carlos_emr.carlos.integration.olis.service.OlisHl7GatewayHarness.reply;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The transaction log tells an administrator what OLIS made of each HL7 query. */
@Tag("unit")
@DisplayName("OLIS HL7 answers in the transaction log")
class OlisHl7TransactionOutcomeUnitTest {

    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();

    @ParameterizedTest(name = "{0} {1} {2}, {3} orders")
    @CsvSource(nullValues = "-", value = {
            // MSA QAK  codes        orders outcome      block category             code
            "AA, OK, -,              3, SUCCESS,      -,   -,                   -",
            "AA, NF, -,              0, SUCCESS,      -,   -,                   -",
            "AA, OK, 904,            1, SUCCESS,      -,   -,                   -",
            "AA, OK, 320,            2, BLOCKED_320,  320, -,                   -",
            "AA, NF, 920,            0, BLOCKED_920,  920, -,                   -",
            "AA, NF, 320~920,        0, BLOCKED_920,  920, -,                   -",
            "AE, NF, 920,            0, BLOCKED_920,  920, -,                   -",
            "AE, AE, 109,            0, CLIENT_ERROR, -,   HL7_APP_ERROR,       109",
            "AE, AE, 904~109,        0, CLIENT_ERROR, -,   HL7_APP_ERROR,       109",
            "AA, AE, 324,            0, CLIENT_ERROR, -,   HL7_APP_ERROR,       324",
            "AE, AE, 320~404,        0, CLIENT_ERROR, 320, HL7_APP_ERROR,       404",
            "AR, AR, 401,            0, CLIENT_ERROR, -,   HL7_APP_REJECT,      401",
            "AE, AE, 999,            0, SERVER_ERROR, -,   HL7_APP_ERROR,       999",
            "AR, AR, -,              0, SERVER_ERROR, -,   HL7_APP_REJECT,      AR",
            "AA, -,  -,              0, SERVER_ERROR, -,   HL7_NOT_ACKNOWLEDGED, NO_ACKNOWLEDGEMENT"})
    void shouldLogWhatOlisAnswered_forEveryKindOfAnswer(String acknowledgement, String queryStatus, String codes,
            int orders, OlisTransactionLog.Outcome outcome, String block, String category, String code) {
        olis.olisAnswers(reply(acknowledgement, queryStatus, codes, orders));

        search();

        assertThat(loggedRow()).satisfies(row -> {
            assertThat(row.getOutcome()).isEqualTo(outcome.name());
            assertThat(row.getResultCount()).isEqualTo(orders);
            assertThat(row.getConsentBlockCode()).isEqualTo(block);
            assertThat(row.getErrorCategory()).isEqualTo(category);
            assertThat(row.getDiagnosticCode()).isEqualTo(code);
        });
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "FAKE-SECRET, OLIS_HL7_MISSING_MSH",
            "-,           OLIS_HL7_EMPTY_PAYLOAD"})
    void shouldLogOneRow_forAnAnswerThatCannotBeRead(String payload, String code) {
        olis.olisAnswers(payload);

        search();

        assertThat(loggedRow()).satisfies(row -> {
            assertThat(row.getOutcome()).isEqualTo("SERVER_ERROR");
            assertThat(row.getResultCount()).isZero();
            assertThat(row.getErrorCategory()).isEqualTo("PARSE_ERROR");
            assertThat(row.getDiagnosticCode()).isEqualTo(code);
        });
    }

    @Test
    void shouldLogOneRow_whenNothingIsAnswered() {
        olis.olisAnswers(_ -> {
            throw new OlisTransportException("TIMEOUT", "NO_ANSWER_IN_TIME", "FAKE");
        });

        assertThatThrownBy(this::search).isInstanceOf(OlisTransportException.class);

        assertThat(loggedRow().getOutcome()).isEqualTo("TIMEOUT");
    }

    /** The poll itself decides what to do with an answer, so it still gets the whole message. */
    @Test
    void shouldHandThePollItsAnswer_andLogTheRefusal() {
        String refusal = reply("AR", "AR", "401", 0);
        olis.olisAnswers(refusal);
        when(olis.providers.getProvider("101")).thenReturn(OlisHl7GatewayHarness.doctor());

        OlisSoapResponse answered = olis.gateway.executeSystemPollQuery(
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04).practitioner("900001", "MDL").forProvider("101")
                        .startTimestamp(OlisHl7GatewayHarness.NOW.minusSeconds(3600)).build(), "SYSTEM");

        assertThat(answered.success()).isTrue();
        assertThat(answered.hl7ResponsePayload()).isEqualTo(refusal);
        assertThat(answered.transactionLogId()).isEqualTo(401L);
        assertThat(loggedRow().getOutcome()).isEqualTo("CLIENT_ERROR");
        assertThat(loggedRow().getDiagnosticCode()).isEqualTo("401");
    }

    private void search() {
        olis.gateway.executeHl7ClinicianQuery(
                OlisHl7GatewayHarness.login(), OlisHl7GatewayHarness.patientQuery().build());
    }

    private OlisTransactionLog loggedRow() {
        assertThat(olis.transactions).hasSize(1);
        return olis.transactions.get(0);
    }
}
