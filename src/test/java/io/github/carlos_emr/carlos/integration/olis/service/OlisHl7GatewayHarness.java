/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.service.ContextManagementService;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletLaunchResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.PcoiViewletMessageParser;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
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
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapRequest;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The real gateway with the real consent and audit services; OLIS, the credentials and the tables are stand-ins. */
public final class OlisHl7GatewayHarness {

    public static final Instant NOW = Instant.parse("2026-12-20T18:00:00Z");

    public final OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
    public final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    public final OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
    public final ProviderDao providers = mock(ProviderDao.class);
    public final OlisTransactionLogDao transactionLog = mock(OlisTransactionLogDao.class);
    public final OlisConsentOverrideLogDao overrideLog = mock(OlisConsentOverrideLogDao.class);
    public final List<String> sent = new ArrayList<>();
    public final List<OlisTransactionLog> transactions = new ArrayList<>();
    public final List<OlisConsentOverrideLog> overrides = new ArrayList<>();
    /** What was sent and stored, in its order. */
    public final List<String> events = new ArrayList<>();
    public final OlisConsentOverrideCoordinator coordinator;
    public final OlisQueryGateway gateway;

    private Instant now = NOW;
    private Function<OlisSoapRequest, OlisSoapResponse> olis = _ -> answered(reply("AA", "NF", null, 0));

    public OlisHl7GatewayHarness() {
        Clock clock = mock(Clock.class);
        when(clock.instant()).thenAnswer(_ -> now);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(availability.isAvailable()).thenReturn(true);
        when(availability.isHl7TransportOffered()).thenReturn(true);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        OlisDecryptedSoapCredentials settings = mock(OlisDecryptedSoapCredentials.class);
        when(settings.getSendingApplication()).thenReturn("2.16.840.1.113883.3.239.14:AZ123");
        when(settings.getSendingFacility()).thenReturn("FAKE_PRODUCT");
        when(vault.loadDecryptedSoapCredentials()).thenReturn(settings);
        when(transactionLog.save(any())).thenAnswer(call -> {
            OlisTransactionLog row = call.getArgument(0);
            transactions.add(row);
            row.setId(400L + transactions.size());
            events.add("logged " + row.getOutcome());
            return row;
        });
        when(overrideLog.save(any())).thenAnswer(call -> {
            OlisConsentOverrideLog row = call.getArgument(0);
            overrides.add(row);
            events.add("override " + row.getPcoiOutcomeCode());
            return row;
        });
        doAnswer(call -> {
            events.add("override " + call.<OlisConsentOverrideLog>getArgument(0).getPcoiOutcomeCode());
            return null;
        }).when(overrideLog).merge(any());
        OlisSoapTransport transport = (request, credentials) -> {
            sent.add(request.hl7Payload());
            events.add("sent");
            return olis.apply(request);
        };
        OlisAuditLogService audit =
                new OlisAuditLogService(transactionLog, overrideLog, mock(OlisAlertEventDao.class), clock);
        coordinator = new OlisConsentOverrideCoordinator(mock(ContextManagementService.class),
                mock(PcoiFramePolicyResolver.class), mock(PcoiViewletLaunchResolver.class),
                mock(PcoiViewletMessageParser.class), audit);
        gateway = new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                new OlisHl7QueryBuilder(clock), transport, audit, coordinator, rights, providers,
                new OlisHl7v251ResponseParser(), clock);
    }

    public void olisAnswers(Function<OlisSoapRequest, OlisSoapResponse> answer) {
        olis = answer;
    }

    public void olisAnswers(String payload) {
        olis = _ -> answered(payload);
    }

    public void pass(Duration time) {
        now = now.plus(time);
    }

    public static OlisSoapResponse answered(String payload) {
        return new OlisSoapResponse(true, 200, null, payload, null, null, 5L);
    }

    public static LoggedInInfo login() {
        LoggedInInfo login = new LoggedInInfo();
        login.setLoggedInProvider(doctor());
        return login;
    }

    public static Provider doctor() {
        Provider doctor = new Provider();
        doctor.setProviderNo("101");
        doctor.setLastName("FAKE-LAST");
        doctor.setFirstName("FAKE-FIRST");
        doctor.setPractitionerNo("900001");
        doctor.setPractitionerNoType("CPSO");
        return doctor;
    }

    public static OlisHl7QueryRequest.Builder patientQuery() {
        return OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01).demographicNo(7).patientHin("0000000001")
                .patientDob(LocalDate.of(1985, 5, 10)).startTimestamp(NOW.minusSeconds(86400)).endTimestamp(NOW);
    }

    /** An answer in the layout of the printed examples, with the given error codes in {@code ERR-1.4}. */
    public static String reply(String acknowledgement, String queryStatus, String codes, int orders) {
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
            reply.append(order("FAKE-ORDER-" + order));
        }
        return reply.toString();
    }

    /** One part of a longer answer, with the pointer to the next part unless this is the last one. */
    public static String part(int firstOrder, int lastOrder, String pointer) {
        StringBuilder part = new StringBuilder(reply("AA", "OK", null, 0));
        for (int order = firstOrder; order <= lastOrder; order++) {
            part.append(order("FAKE-ORDER-" + order));
        }
        return pointer == null ? part.toString() : part.append("DSC|").append(pointer).append('\r').toString();
    }

    public static String order(String number) {
        return "PID|1||0000000001^^^^JHN^^^^ON&Ontario&HL70347||FAKE-LAST^FAKE-FIRST||19850510|F\rPV1|1|Z\r"
                + "ORC||||" + number + "^^2.16.840.1.113883.3.239.14:4001^ISO\r"
                + "OBR|1|" + number + "-1^^2.16.840.1.113883.3.239.14:4001^ISO||TR10186-5^Ferritin^HL79901|||"
                + "20261219080000-0500|||||||||||||||20261219120000-0500|||F\rZBR||\r"
                + "OBX|1|NM|2276-4^Ferritin^HL79902|1|12|ug/L|||||F|||20261219080000-0500\r";
    }
}
