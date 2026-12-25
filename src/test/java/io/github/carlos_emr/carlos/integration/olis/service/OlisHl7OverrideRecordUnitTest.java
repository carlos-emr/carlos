/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static io.github.carlos_emr.carlos.integration.olis.service.OlisHl7GatewayHarness.reply;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultException;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Every consent override over HL7 is on record with who consented and why before the query is sent, and then with
 * what became of it (OntarioMD EMR OLIS 4.4, OLIS03.06).
 */
@Tag("unit")
@DisplayName("OLIS HL7 consent override on record")
class OlisHl7OverrideRecordUnitTest {

    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();

    @Test
    void shouldRecordBasisAndReason_beforeTheQueryIsSent() {
        olis.olisAnswers(reply("AA", "OK", null, 2));

        override();

        assertThat(olis.events).containsExactly(
                "override HL7_UNKNOWN", "sent", "logged SUCCESS", "override HL7_ACCEPTED");
        assertThat(olis.overrides).singleElement().satisfies(row -> {
            assertThat(row.getProviderNo()).isEqualTo("101");
            assertThat(row.getDemographicNo()).isEqualTo(7);
            assertThat(row.getTransport()).isEqualTo("HL7_SOAP");
            assertThat(row.getDecision()).isEqualTo("CONTINUE");
            assertThat(row.getConsentBasis()).isEqualTo("EMERGENCY");
            assertThat(row.getReasonText()).isEqualTo("FAKE reason");
            assertThat(row.getTransactionLogId()).isEqualTo(401L);
        });
    }

    /**
     * An override opens all that OLIS has on the patient (R01.33, 7.1.4), so OLIS did not apply it when it still holds
     * results back (320) or says so itself (925). Warning 920 only tells how it was before the query.
     */
    @ParameterizedTest(name = "{0} {1} {2}: {3}")
    @CsvSource(nullValues = "-", value = {
            "AA, NF, -,       HL7_ACCEPTED",
            "AA, NF, 920,     HL7_ACCEPTED",
            "AA, OK, 904,     HL7_ACCEPTED",
            "AA, OK, 320,     HL7_NOT_APPLIED",
            "AA, NF, 320~920, HL7_NOT_APPLIED",
            "AA, OK, 904~925, HL7_NOT_APPLIED",
            "AA, NF, 925,     HL7_NOT_APPLIED",
            "AE, AE, 109,     HL7_REJECTED",
            "AE, NF, 920,     HL7_REJECTED",
            "AR, AR, -,       HL7_REJECTED",
            "AA, -,  -,       HL7_FAULT"})
    void shouldRecordWhatOlisMadeOfIt_forEveryAnswer(
            String acknowledgement, String queryStatus, String codes, String result) {
        olis.olisAnswers(reply(acknowledgement, queryStatus, codes, 0));

        override();

        assertThat(onlyRecord().getPcoiOutcomeCode()).isEqualTo(result);
        assertThat(onlyRecord().getTransactionLogId()).isEqualTo(401L);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "false, -,           SOAP_FAULT,               soap:Server",
            "false, -,           SOAP_RESPONSE_TOO_LARGE,  RESPONSE_TOO_LARGE",
            "true,  FAKE-SECRET, -,                        -"})
    void shouldRecordAFault_forAnAnswerThatCannotBeUsed(
            boolean success, String payload, String category, String code) {
        olis.olisAnswers(_ -> new OlisSoapResponse(success, 200, null, payload, code, category, 5L));

        override();

        assertThat(onlyRecord().getPcoiOutcomeCode()).isEqualTo("HL7_FAULT");
        assertThat(onlyRecord().getTransactionLogId()).isEqualTo(401L);
    }

    @ParameterizedTest
    @CsvSource({
            "TIMEOUT,             NO_ANSWER_IN_TIME,          HL7_UNKNOWN",
            "CONNECTION_CLOSED,   CLOSED_WITHOUT_ANSWER,      HL7_UNKNOWN",
            "TIMEOUT,             CONNECT_TIMED_OUT,          HL7_NOT_SENT",
            "CERTIFICATE_REFUSED, SERVER_CERTIFICATE_REFUSED, HL7_NOT_SENT"})
    void shouldRecordWhetherItMayHaveArrived_withoutAnAnswer(String category, String code, String result) {
        olis.olisAnswers(_ -> {
            throw new OlisTransportException(category, code, "FAKE");
        });

        assertThatThrownBy(this::override).isInstanceOf(OlisTransportException.class);

        assertThat(onlyRecord().getPcoiOutcomeCode()).isEqualTo(result);
        assertThat(onlyRecord().getConsentBasis()).isEqualTo("EMERGENCY");
        assertThat(onlyRecord().getReasonText()).isEqualTo("FAKE reason");
        assertThat(onlyRecord().getTransactionLogId()).isEqualTo(401L);
    }

    @Test
    void shouldRecordThatNothingWasSent_whenCarlosCannotWriteTheQuery() {
        LoggedInInfo withoutLicence = OlisHl7GatewayHarness.login();
        withoutLicence.getLoggedInProvider().setPractitionerNo(null);

        assertThatThrownBy(() -> override(withoutLicence)).isInstanceOf(OlisValidationException.class);
        assertThat(olis.events).containsExactly("override HL7_UNKNOWN", "override HL7_NOT_SENT");

        doThrow(new OlisCredentialVaultException("FAKE")).when(olis.vault).loadDecryptedSoapCredentials();
        assertThatThrownBy(this::override).isInstanceOf(OlisCredentialVaultException.class);
        assertThat(olis.overrides).hasSize(2)
                .allSatisfy(row -> assertThat(row.getPcoiOutcomeCode()).isEqualTo("HL7_NOT_SENT"));
    }

    /** When CARLOS cannot store the answer, the record must not claim that nothing was sent. */
    @Test
    void shouldLeaveTheResultOpen_whenTheLogFailsAfterwards() {
        doThrow(new IllegalStateException("FAKE database")).when(olis.transactionLog).save(any());

        assertThat(catchThrowable(this::override)).isInstanceOf(IllegalStateException.class);

        assertThat(olis.sent).hasSize(1);
        assertThat(onlyRecord().getPcoiOutcomeCode()).isEqualTo("HL7_UNKNOWN");
    }

    @Test
    void shouldRecordNothing_forASearchWithoutOverride() {
        olis.gateway.executeHl7ClinicianQuery(
                OlisHl7GatewayHarness.login(), OlisHl7GatewayHarness.patientQuery().build());

        assertThat(olis.overrides).isEmpty();
    }

    private void override() {
        override(OlisHl7GatewayHarness.login());
    }

    private void override(LoggedInInfo login) {
        olis.gateway.executeHl7ClinicianQuery(login, OlisHl7GatewayHarness.patientQuery()
                .inlineConsentOverride("900001", "MDL", "R", PcoiConsentCodes.ConsentBasis.EMERGENCY, "FAKE reason")
                .build());
    }

    private OlisConsentOverrideLog onlyRecord() {
        assertThat(olis.overrides).hasSize(1);
        return olis.overrides.get(0);
    }
}
