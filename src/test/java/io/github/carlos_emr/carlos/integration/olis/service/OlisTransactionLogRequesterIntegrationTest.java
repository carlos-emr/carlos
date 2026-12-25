/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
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
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapTransport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * OntarioMD EMR OLIS 4.4, OLIS06.02 d): every log entry names the practitioner OLIS was asked for, also when
 * CARLOS or somebody else started the query.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("dao")
@Tag("olis")
@DisplayName("For whom an OLIS query was made")
class OlisTransactionLogRequesterIntegrationTest extends CarlosTestBase {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-25T12:00:00Z"), ZoneOffset.UTC);

    @PersistenceContext
    private EntityManager entityManager;

    private final OlisTransactionLogDao log = new OlisTransactionLogDao();
    private final OlisSoapTransport transport = mock(OlisSoapTransport.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final OlisConfigDao configDao = mock(OlisConfigDao.class);
    private final ProviderDao providers = mock(ProviderDao.class);
    private OlisAuditLogService audit;
    private OlisQueryGateway gateway;

    @BeforeEach
    void connectTheLogToTheTestDatabase() throws Exception {
        applicationContext.getAutowireCapableBeanFactory().autowireBean(log);
        audit = new OlisAuditLogService(log, mock(OlisConsentOverrideLogDao.class), mock(OlisAlertEventDao.class), CLOCK);
        OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
        when(vault.loadDecryptedSoapCredentials()).thenAnswer(_ -> new OlisDecryptedSoapCredentials(
                "https://olis.example.invalid", "2.16.840.1.113883.3.239.14:AZ123", "FAKE_PRODUCT", "FAKE-HIC", "FAKE Clinic", 5, 5, 1000,
                new byte[] {1}, new char[] {'x'}, new byte[] {1}, new char[] {'x'}, "FAKE"));
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        gateway = new OlisQueryGateway(new OlisFeatureAvailability(() -> "ON"), configDao, vault,
                mock(OlisFhirQueryClient.class), new OlisHl7QueryBuilder(CLOCK), transport, audit,
                mock(OlisConsentOverrideCoordinator.class), rights, providers, new OlisHl7v251ResponseParser());
        for (String number : List.of("100001", "100003", "100004", "999998")) {
            when(providers.getProvider(number)).thenReturn(provider(number));
        }
    }

    @Test
    void shouldNameThePractitionerOfEachTarget_whenCarlosFetchesByItself() throws Exception {
        when(providers.getProviderByPractitionerNo("900002")).thenReturn(provider("100002"));
        when(transport.send(any(), any()))
                .thenReturn(answer("FAKE-SRV-1")).thenReturn(answer("FAKE-SRV-2")).thenReturn(answer("FAKE-SRV-3"))
                .thenThrow(new OlisTransportException("TIMEOUT", "READ_TIMEOUT", "FAKE timeout"));

        poll(target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "100001", "MDL", "900001"),
                target(OlisProviderPollState.SCOPE_PROVIDER_Z04, null, "NPL", "900002"),
                target(OlisProviderPollState.SCOPE_FACILITY_Z06, "100003", "FAC", "2.16.840.1.113883.3.59.1:4004"),
                target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "100004", "MDL", "900004"));

        assertThat(entries()).extracting(OlisTransactionLog::getProviderNo, OlisTransactionLog::getRequestingPractitioner,
                        OlisTransactionLog::getXCorrelationId, OlisTransactionLog::getOutcome)
                .containsExactlyInAnyOrder(tuple("SYSTEM", "100001", "FAKE-SRV-1", "SUCCESS"),
                        tuple("SYSTEM", "NPL:900002", "FAKE-SRV-2", "SUCCESS"),
                        tuple("SYSTEM", "100003", "FAKE-SRV-3", "SUCCESS"),
                        tuple("SYSTEM", "100004", null, "TIMEOUT"));
    }

    @Test
    void shouldNameTheSearchingClinician_forAQueryOfTheirOwn() throws Exception {
        when(transport.send(any(), any())).thenReturn(answer("FAKE-SRV-1"));
        LoggedInInfo clinician = mock(LoggedInInfo.class);
        Provider clinicianRecord = provider("999998");
        when(clinician.getLoggedInProviderNo()).thenReturn("999998");
        when(clinician.getLoggedInProvider()).thenReturn(clinicianRecord);

        gateway.executeHl7ClinicianQuery(clinician, OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner("900001", "MDL").forProvider("100001").startTimestamp(CLOCK.instant()).build());
        audit.recordTransaction("999997", 1001, OlisTransactionLog.Transport.FHIR_R4, "PCOI_VIEWLET_ATTEMPT",
                OlisTransactionLog.Outcome.SUCCESS, null, null, null, null, null, null, false, 0, 0L, null, null);

        assertThat(entries())
                .extracting(OlisTransactionLog::getProviderNo, OlisTransactionLog::getRequestingPractitioner)
                .containsExactlyInAnyOrder(tuple("999998", "999998"), tuple("999997", "999997"));
    }

    private List<OlisTransactionLog> entries() {
        entityManager.flush();
        entityManager.clear();
        return log.findRecent(50);
    }

    private void poll(OlisProviderPollState... targets) {
        OlisConfig config = new OlisConfig();
        config.setEnabled(true);
        config.setHl7SoapEnabled(true);
        config.setOutageAlertThreshold(3);
        when(configDao.findSingleton()).thenReturn(Optional.of(config));
        OlisProviderPollStateDao targetDao = mock(OlisProviderPollStateDao.class);
        when(targetDao.findEnabledTargets()).thenReturn(List.of(targets));
        OlisPollLockDao lock = mock(OlisPollLockDao.class);
        when(lock.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lock.renewLease(any(), any(), any(), any(), any())).thenReturn(true);
        OlisPollRunDao runs = mock(OlisPollRunDao.class);
        when(runs.saveOrUpdate(any())).thenAnswer(invocation -> invocation.getArgument(0));
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        new OlisPollingOrchestrator(new OlisFeatureAvailability(() -> "ON"), configDao, targetDao, lock, runs, gateway,
                audit, rights, transactions, CLOCK).runScheduledPoll();
    }

    private static Provider provider(String number) {
        Provider provider = new Provider();
        provider.setProviderNo(number);
        provider.setFirstName("FAKE-FIRST");
        provider.setLastName("FAKE-LAST");
        return provider;
    }

    private static OlisSoapResponse answer(String serverTransactionId) {
        return new OlisSoapResponse(true, 200, serverTransactionId,
                OlisHl7TransactionOutcomeUnitTest.reply("AA", "NF", null, 0), null, null, 15L);
    }

    private static OlisProviderPollState target(String scope, String providerNo, String licenceType, String licence) {
        OlisProviderPollState target = new OlisProviderPollState();
        target.setScopeType(scope);
        target.setProviderNo(providerNo);
        target.setLicenseType(licenceType);
        target.setLicenseNumber(licence);
        target.setLastPollTimestamp(CLOCK.instant().minusSeconds(3600));
        return target;
    }
}
