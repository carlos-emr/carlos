/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7GatewayHarness;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/** A refusal after an override over HL7: OLIS has to end its override too (R01.33, 10.2.4.8.8). */
@Tag("unit")
@Tag("olis")
@DisplayName("Withdrawal of an OLIS HL7 consent override")
class OlisConsentWithdrawalUnitTest {

    private final OlisHl7GatewayHarness olis = new OlisHl7GatewayHarness();
    private final DemographicDao charts = mock(DemographicDao.class);
    private final Demographic chart = new Demographic();
    private final OlisConfig config = new OlisConfig();
    private final LoggedInInfo login = OlisHl7GatewayHarness.login();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/olis/consentDecision");
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        chart.setDemographicNo(7);
        chart.setLastName("FAKE-LAST");
        chart.setFirstName("FAKE-FIRST");
        chart.setHin("0000000001");
        chart.setSex("F");
        chart.setYearOfBirth("1985");
        chart.setMonthOfBirth("05");
        chart.setDateOfBirth("10");
        when(charts.getDemographicById(7)).thenReturn(chart);
        config.setEnabled(true);
        config.setHl7SoapEnabled(true);
        when(olis.overrideLog.existsHl7OverrideNotWithdrawn(anyString(), anyInt(), any(), any())).thenReturn(true);
        request.setParameter("demographicNo", "7");
        request.setParameter("transport", "HL7_SOAP");
        request.setParameter("decision", "REFUSE");
        request.setParameter("transactionLogId", "77");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(true), login);
        PageRequests.clear();
        PageRequests.request(request);
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
    }

    /** The decision may stand at a prompt of the FHIR search; the override over HL7 ends all the same. */
    @ParameterizedTest
    @ValueSource(strings = {"HL7_SOAP", "FHIR_R4"})
    void shouldEndTheOverrideInOlis_whenTheClinicianRefuses(String transport) throws Exception {
        request.setParameter("transport", transport);

        JsonNode shown = decide();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.get("withdrawn").asBoolean()).isTrue();
        assertThat(shown.get("message").asText()).contains("ended the override");
        assertThat(olis.sent).singleElement().asString()
                .contains("|Z_QryLabInfoForPatientID^").contains("@PID.3.1^0000000001~").contains("@PID.7^19850510~")
                .contains("@ZRP.1.1^900001~@ZRP.1.13^MDL~").contains("~@ZPD.1^\"\"~").contains("@QRD.7.1^1~")
                .doesNotContain("@ZSD");
        assertThat(olis.events).as("the refusal counts in CARLOS before OLIS is asked").containsExactly(
                "override REFUSE", "override HL7_UNKNOWN", "sent", "logged SUCCESS", "override HL7_ACCEPTED");
        assertThat(olis.overrides).singleElement().satisfies(refusal -> {
            assertThat(refusal.getDecision()).isEqualTo("REFUSE");
            assertThat(refusal.getTransactionLogId()).isEqualTo(401L);
        });
        assertThat(olis.transactions).singleElement().satisfies(row -> {
            assertThat(row.getDemographicNo()).isEqualTo(7);
            assertThat(row.isConsentOverrideUsed()).isFalse();
        });
    }

    /** What OLIS holds back again, or an order that cannot be read, says nothing against the withdrawal. */
    @ParameterizedTest
    @ValueSource(strings = {"320", "920"})
    void shouldTakeTheConsentWarningForAConfirmation_andShowNoResults(String warning) throws Exception {
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AA", "OK", warning, 1)
                .replace("|20261219120000-0500|", "|FAKE-TIME|"));

        assertThat(decide().get("withdrawn").asBoolean()).isTrue();

        assertThat(olis.overrides.get(0).getPcoiOutcomeCode()).isEqualTo("HL7_ACCEPTED");
        assertThat(response.getContentAsString()).doesNotContain("Ferritin").doesNotContain("FAKE-ORDER");
    }

    @ParameterizedTest
    @CsvSource({"REFUSE, false", "CANCEL, true"})
    void shouldSendNothing_whenNoOverrideIsRefused(String decision, boolean overridden) throws Exception {
        when(olis.overrideLog.existsHl7OverrideNotWithdrawn(anyString(), anyInt(), any(), any()))
                .thenReturn(overridden);
        request.setParameter("decision", decision);

        JsonNode shown = decide();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.has("withdrawn")).isFalse();
        assertThat(shown.has("message")).isFalse();
        assertThat(olis.events).containsExactly("override " + decision);
        assertThat(olis.overrides.get(0).getTransactionLogId()).isEqualTo(77L);
    }

    @ParameterizedTest
    @CsvSource({"AE, HL7_REJECTED", "AR, HL7_REJECTED", "XX, HL7_FAULT", "TIMEOUT, HL7_UNKNOWN",
            "HOST_UNKNOWN, HL7_NOT_SENT", "FAKE, HL7_UNKNOWN", "925, HL7_NOT_APPLIED"})
    void shouldSayThatTheOverrideMayGoOn_whenOlisDoesNotConfirm(String answer, String result) throws Exception {
        olis.olisAnswers(_ -> switch (answer) {
            case "TIMEOUT" -> throw new OlisTransportException(answer, "NO_ANSWER_IN_TIME", "FAKE cause");
            case "HOST_UNKNOWN" -> throw new OlisTransportException(answer, "FAKE_CODE", "FAKE cause");
            case "FAKE" -> throw new IllegalStateException("FAKE fault");
            case "925" -> OlisHl7GatewayHarness.answered(OlisHl7GatewayHarness.reply("AA", "NF", answer, 0));
            default -> OlisHl7GatewayHarness.answered(OlisHl7GatewayHarness.reply(answer, answer, "109", 0));
        });

        JsonNode shown = decide();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(shown.get("ok").asBoolean()).as("the refusal is recorded").isTrue();
        assertThat(shown.get("withdrawn").asBoolean()).isFalse();
        assertThat(shown.get("message").asText()).contains("did not confirm", "Refuse", "8 hours")
                .doesNotContain("FAKE");
        assertThat(olis.overrides).singleElement().satisfies(refusal -> {
            assertThat(refusal.getDecision()).isEqualTo("REFUSE");
            assertThat(refusal.getPcoiOutcomeCode()).isEqualTo(result);
        });
    }

    /** OLIS knows the override under the clinician who gave it, so the clinic cannot take it back. */
    @ParameterizedTest
    @ValueSource(strings = {"closed", "switched off", "no chart", "no health number", "no birth date", "no licence",
            "no licence type", "no settings"})
    void shouldRecordThatOlisWasNotTold_whenNothingCanBeSent(String lacking) throws Exception {
        OlisDecryptedSoapCredentials clinic = olis.vault.loadDecryptedSoapCredentials();
        when(clinic.getHicId()).thenReturn("2.16.840.1.113883.3.59.1:4004");
        when(clinic.getHicName()).thenReturn("FAKE CLINIC");
        switch (lacking) {
            case "closed" -> when(olis.availability.isHl7TransportOffered()).thenReturn(false);
            case "switched off" -> config.setHl7SoapEnabled(false);
            case "no chart" -> when(charts.getDemographicById(7)).thenReturn(null);
            case "no health number" -> chart.setHin(null);
            case "no birth date" -> chart.setYearOfBirth(null);
            case "no licence" -> login.getLoggedInProvider().setPractitionerNo(null);
            case "no licence type" -> login.getLoggedInProvider().setPractitionerNoType("FAKE");
            default -> when(clinic.getSendingApplication()).thenReturn(null);
        }

        JsonNode shown = decide();

        assertThat(shown.get("ok").asBoolean()).isTrue();
        assertThat(shown.get("withdrawn").asBoolean()).isFalse();
        assertThat(shown.get("message").asText()).contains("did not confirm");
        assertThat(olis.sent).isEmpty();
        assertThat(olis.overrides).singleElement().satisfies(refusal -> {
            assertThat(refusal.getPcoiOutcomeCode()).isEqualTo("HL7_NOT_SENT");
            assertThat(refusal.getTransactionLogId()).as("the search with the prompt").isEqualTo(77L);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"en-CA", "fr-CA", "es", "pl", "pt-BR"})
    void shouldTellHowItEnded_inEveryLanguage(String tag) throws Exception {
        request.addPreferredLocale(Locale.forLanguageTag(tag));
        String ended = decide().path("message").asText();
        olis.olisAnswers(OlisHl7GatewayHarness.reply("AE", "AE", "109", 0));
        String open = decide().path("message").asText();

        assertThat(List.of(ended, open)).allMatch(text -> text.contains("OLIS")).noneMatch(text -> text.contains("???"));
        assertThat(open).contains("8", "4");
        assertThat(ended).doesNotContain("8");
    }

    private JsonNode decide() throws Exception {
        response = new MockHttpServletResponse();
        PageRequests.response(response);
        OlisConfigDao settings = mock(OlisConfigDao.class);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        new RecordOlisConsentDecisionController(
                olis.rights, olis.availability, providerOf(settings), providerOf(olis.coordinator), charts, providerOf(olis.gateway)).execute();
        return new ObjectMapper().readTree(response.getContentAsString());
    }
}
