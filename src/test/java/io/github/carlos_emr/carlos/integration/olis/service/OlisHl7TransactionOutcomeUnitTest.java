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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

/** The transaction log tells an administrator what OLIS made of each HL7 query. */
@Tag("unit")
@DisplayName("OLIS HL7 answers in the transaction log")
class OlisHl7TransactionOutcomeUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-20T18:00:00Z");

    private final OlisSoapTransport transport = mock(OlisSoapTransport.class);
    private final OlisTransactionLogDao log = mock(OlisTransactionLogDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private OlisQueryGateway gateway;

    @BeforeEach
    void connect() {
        OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        OlisDecryptedSoapCredentials settings = mock(OlisDecryptedSoapCredentials.class);
        when(settings.getSendingApplication()).thenReturn("2.16.840.1.113883.3.239.14:AZ123");
        when(settings.getSendingFacility()).thenReturn("FAKE_PRODUCT");
        OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
        when(vault.loadDecryptedSoapCredentials()).thenReturn(settings);
        when(log.save(any())).thenAnswer(call -> {
            OlisTransactionLog row = call.getArgument(0);
            row.setId(404L);
            return row;
        });
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        gateway = new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                new OlisHl7QueryBuilder(clock), transport,
                new OlisAuditLogService(log, mock(OlisConsentOverrideLogDao.class), mock(OlisAlertEventDao.class), clock),
                mock(OlisConsentOverrideCoordinator.class), rights, providers, new OlisHl7v251ResponseParser());
    }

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
        answers(reply(acknowledgement, queryStatus, codes, orders));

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
        answers(payload);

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
        when(transport.send(any(), any()))
                .thenThrow(new OlisTransportException("TIMEOUT", "NO_ANSWER_IN_TIME", "FAKE"));

        assertThatThrownBy(this::search).isInstanceOf(OlisTransportException.class);

        assertThat(loggedRow().getOutcome()).isEqualTo("TIMEOUT");
    }

    /** The poll itself decides what to do with an answer, so it still gets the whole message. */
    @Test
    void shouldHandThePollItsAnswer_andLogTheRefusal() {
        String refusal = reply("AR", "AR", "401", 0);
        answers(refusal);
        when(providers.getProvider("101")).thenReturn(doctor());

        OlisSoapResponse answered = gateway.executeSystemPollQuery(OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner("900001", "MDL").forProvider("101").startTimestamp(NOW.minusSeconds(3600)).build(),
                "SYSTEM");

        assertThat(answered.success()).isTrue();
        assertThat(answered.hl7ResponsePayload()).isEqualTo(refusal);
        assertThat(answered.transactionLogId()).isEqualTo(404L);
        assertThat(loggedRow().getOutcome()).isEqualTo("CLIENT_ERROR");
        assertThat(loggedRow().getDiagnosticCode()).isEqualTo("401");
    }

    private void answers(String payload) {
        when(transport.send(any(), any())).thenReturn(new OlisSoapResponse(true, 200, null, payload, null, null, 5L));
    }

    private void search() {
        LoggedInInfo login = mock(LoggedInInfo.class);
        Provider doctor = doctor();
        when(login.getLoggedInProviderNo()).thenReturn("101");
        when(login.getLoggedInProvider()).thenReturn(doctor);
        gateway.executeHl7ClinicianQuery(login, OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01).demographicNo(7)
                .patientHin("0000000001").patientDob(LocalDate.of(1985, 5, 10))
                .startTimestamp(NOW.minusSeconds(86400)).build());
    }

    private OlisTransactionLog loggedRow() {
        ArgumentCaptor<OlisTransactionLog> row = ArgumentCaptor.forClass(OlisTransactionLog.class);
        verify(log, times(1)).save(row.capture());
        return row.getValue();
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

    /** An answer in the layout of the printed examples, with the given error codes in {@code ERR-1.4}. */
    static String reply(String acknowledgement, String queryStatus, String codes, int orders) {
        StringBuilder reply = new StringBuilder("MSH|^~\\&|^OLIS^X500||^2.16.840.1.113883.3.239.14:AZ123^ISO||"
                + "20261220130000-0500||ERP^Z99^ERP_R09|FAKE-MSG|P|2.3.1||||||8859/1\rMSA|" + acknowledgement
                + "|FAKE-MSG\r");
        if (codes != null) {
            reply.append("ERR|^^^").append(String.join("&FAKE-TEXT&HL70357~^^^", codes.split("~")))
                    .append("&FAKE-TEXT&HL70357\r");
        }
        if (queryStatus != null) {
            reply.append("QAK|FAKE-MSG|").append(queryStatus).append("|\r");
        }
        for (int order = 1; order <= orders; order++) {
            reply.append("PID|1||0000000001^^^^JHN^^^^ON&Ontario&HL70347||FAKE-LAST^FAKE-FIRST||19850510|F\r"
                    + "PV1|1|Z\rORC||||FAKE-ORDER-").append(order).append("^^2.16.840.1.113883.3.239.14:4001^ISO\r")
                    .append("OBR|1|FAKE-TEST-").append(order).append("^^2.16.840.1.113883.3.239.14:4001^ISO||"
                            + "TR10186-5^Ferritin^HL79901|||20261219080000-0500||||||||||||||"
                            + "|20261219120000-0500|||F\rZBR||\rOBX|1|NM|2276-4^Ferritin^HL79902|1|")
                    .append(order).append("|ug/L|||||F|||20261219080000-0500\r");
        }
        return reply.toString();
    }
}
