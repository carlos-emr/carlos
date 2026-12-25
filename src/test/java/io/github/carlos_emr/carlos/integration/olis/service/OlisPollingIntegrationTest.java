/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Automatic OLIS polling against the real poll tables and the real inbox import, with {@link OlisStandIn} in the
 * place of OLIS: which periods are asked for, what is stored, and what the poll tables say afterwards.
 */
@Tag("integration")
@Tag("olis")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DisplayName("OLIS polling runs")
class OlisPollingIntegrationTest extends CarlosTestBase {

    private static final Instant START = Instant.parse("2026-11-20T15:00:00Z");

    @Autowired PlatformTransactionManager transactions;
    @Autowired PatientLabRoutingDao patients;
    @Autowired ProviderLabRoutingDao providers;
    @Autowired LabRoutingLookupDao lookups;
    @Autowired MeasurementMapDao measurementMap;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired LabMeasurementFilingService filing;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final ManualClock clock = new ManualClock(START);
    private final OlisStandIn olis = new OlisStandIn(clock);
    private final OlisConfigDao configs = new OlisConfigDao();
    private final BreakableStateDao states = new BreakableStateDao();
    private final BreakableLockDao locks = new BreakableLockDao();
    private final BreakableRunDao runs = new BreakableRunDao();
    private final OlisAlertEventDao alerts = new OlisAlertEventDao();
    private TransactionTemplate tx;
    private OlisInboxIngestionService ingestion;

    @BeforeEach
    void connectThePollTables() {
        tx = new TransactionTemplate(transactions);
        for (Object dao : List.of(configs, states, locks, runs, alerts)) {
            applicationContext.getAutowireCapableBeanFactory().autowireBean(dao);
        }
        ingestion = new OlisInboxIngestionService(new OlisHl7v251ResponseParser(), new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(), messages, infos, providers, patients, lookups,
                measurementMap, filing, clock);
        removeEverything();
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                    .executeUpdate();
            OlisConfig config = new OlisConfig();
            config.setId(OlisConfig.SINGLETON_ID);
            config.setEnabled(true);
            config.setHl7SoapEnabled(true);
            config.setOutageAlertThreshold(3);
            config.setLastUpdateDate(START);
            configs.saveOrUpdate(config);
        });
    }

    @AfterEach
    void removeEverything() {
        tx.executeWithoutResult(status -> {
            for (String entity : List.of("OlisPollRun", "OlisPollLock", "OlisProviderPollState", "OlisAlertEvent",
                    "OlisConfig", "ProviderLabRoutingModel", "PatientLabRouting", "Hl7TextInfo", "Hl7TextMessage")) {
                em.createQuery("delete from " + entity).executeUpdate();
            }
        });
    }

    @Test
    void shouldEndAndCountTheRun_whenTheDatabaseFailsDuringIt() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START);
        states.broken = true;

        poll();

        assertThat(storedRuns()).singleElement().satisfies(run -> {
            assertThat(run.getStatus()).isEqualTo("FAILED");
            assertThat(run.getCompletedAt()).isEqualTo(START);
            assertThat(run.getErrorCategory()).isEqualTo("POLL_RUN_FAILURE");
        });
        assertThat(failureCount()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheFirstError_whenTheLeaseCannotBeReleasedEither() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START);
        states.broken = true;
        locks.broken = true;

        assertThat(poll().getErrorCategory()).isEqualTo("POLL_RUN_FAILURE");

        // The lease that was never released runs out; now the run cannot be closed either.
        clock.forward(Duration.ofMinutes(11));
        runs.broken = true;
        assertThatThrownBy(this::poll).hasMessage("FAKE targets unavailable");
    }

    @Test
    void shouldCloseTheInterruptedRun_whenTheNextPollStarts() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START);
        tx.executeWithoutResult(status -> {
            for (String state : List.of("RUNNING", "SUCCESS")) {
                OlisPollRun earlier = new OlisPollRun();
                earlier.setTriggerType("SCHEDULED");
                earlier.setStartedAt(START.minusSeconds(60));
                earlier.setStatus(state);
                earlier.setLastUpdateDate(START);
                runs.saveOrUpdate(earlier);
            }
        });
        olis.onceWhen(query -> true, OlisStandIn::timeout);

        poll();

        assertThat(storedRuns()).extracting(OlisPollRun::getStatus, OlisPollRun::getErrorCategory)
                .containsExactly(tuple("FAILED", "RUN_INTERRUPTED"), tuple("SUCCESS", null), tuple("FAILED", "TIMEOUT"));
        assertThat(storedRuns().getFirst().getCompletedAt()).isEqualTo(START);
        assertThat(failureCount()).as("the interrupted run and this one").isEqualTo(2);
    }

    @Test
    void shouldStartTheNextQueryAtTheNewestReport_afterReportsWereReceived() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minus(Duration.ofDays(2)));
        olis.release("FAKE-2", START.minusSeconds(60));
        olis.release("FAKE-1", START.minusSeconds(7200));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
        // The clock of OLIS is behind: this one was stamped before the last poll, but released after it.
        olis.release("FAKE-3", START.minusSeconds(5));
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2", "FAKE-3");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(5));
    }

    @Test
    void shouldStartTheNextQueryAtTheNewestChange_ofAnOrderWithSeveralTests() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(1800));
        olis.release("FAKE-1", START.minusSeconds(3000), START.minusSeconds(60), START.minusSeconds(600));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldKeepTheStart_whenNothingWasFound() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(1800));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(1800));
        assertThat(olis.queries).extracting(OlisHl7QueryRequest::getStartTimestamp)
                .containsOnly(START.minusSeconds(1800));
    }

    @Test
    void shouldAskInStepsOfAMonth_forAPractitioner() {
        Instant start = START.minus(Duration.ofDays(100));
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, start);
        olis.release("FAKE-EARLY", start);
        olis.release("FAKE-LATE", START.minus(Duration.ofDays(20)));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-EARLY", "FAKE-LATE");
        assertThat(startOf(target)).isEqualTo(START.minus(Duration.ofDays(20)));
        assertThat(olis.queries).hasSize(4);
    }

    @Test
    void shouldAskForTheWholePeriodAtOnce_forAFacility() {
        Instant start = START.minus(Duration.ofDays(100));
        target(OlisProviderPollState.SCOPE_FACILITY_Z06, start);

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(olis.queries).singleElement().satisfies(query -> {
            assertThat(query.getStartTimestamp()).isEqualTo(start);
            assertThat(query.getEndTimestamp()).isEqualTo(START);
        });
    }

    @Test
    void shouldReachToday_whenAPractitionerHadNoReportForMonths() {
        Instant start = START.minus(Duration.ofDays(100));
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, start);

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");
        assertThat(startOf(target)).as("nothing was received").isEqualTo(start);

        olis.release("FAKE-NEW", START.plusSeconds(600));
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(storedOrders()).containsExactly("FAKE-NEW");
        assertThat(startOf(target)).isEqualTo(START.plusSeconds(600));
    }

    @Test
    void shouldNotSkipAPeriod_whenAnOrderCarriesALaterChange() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minus(Duration.ofDays(40)));
        olis.release("FAKE-TWO-TESTS", START.minus(Duration.ofDays(35)), START.minus(Duration.ofDays(1)));
        olis.release("FAKE-BETWEEN", START.minus(Duration.ofDays(5)));
        olis.onceWhen(query -> query.getEndTimestamp().equals(START), OlisStandIn::timeout);

        assertThat(poll().getStatus()).isEqualTo("FAILED");
        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-TWO-TESTS", "FAKE-BETWEEN");
    }

    @Test
    void shouldReadTheWholeAnswer_whenItHasMoreThanTwentyPages() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 2;
        for (int order = 0; order < 45; order++) {
            olis.release("FAKE-" + order, START.minusSeconds(3600 - order));
        }

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(storedOrders()).hasSize(45);
        assertThat(olis.queries).hasSize(23);
    }

    @Test
    void shouldAskAgainInFull_whenAPageFailedAtTheLastPoll() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 1;
        olis.release("FAKE-1", START.minusSeconds(60));
        olis.release("FAKE-2", START.minusSeconds(120));
        olis.onceWhen(query -> query.getContinuationPointer() != null, OlisStandIn::timeout);

        assertThat(poll().getStatus()).isEqualTo("FAILED");
        assertThat(startOf(target)).as("the second page is missing").isEqualTo(START.minusSeconds(3600));

        clock.forward(Duration.ofMinutes(30));
        assertThat(poll().getStatus()).isEqualTo("SUCCESS");
        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @ParameterizedTest(name = "refused with {0}")
    @ValueSource(strings = {"AE", "AR", "NF"})
    void shouldAskAgainInFull_whenOlisNoLongerKnowsThePointer(String refusal) {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 1;
        olis.unknownPointerStatus = refusal;
        olis.release("FAKE-1", START.minusSeconds(60));
        olis.release("FAKE-2", START.minusSeconds(120));
        olis.forgetPointersOnce();

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldDropThePointer_thatAnEarlierBuildStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        tx.executeWithoutResult(status -> {
            OlisProviderPollState stored = states.find(target.getId());
            stored.setContinuationPointer("CONT_V1:" + START.minusSeconds(1800).toEpochMilli() + "|FAKE-OLD");
            states.saveOrUpdate(stored);
        });

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(olis.queries).singleElement()
                .satisfies(query -> assertThat(query.getContinuationPointer()).isNull());
        assertThat(stored(target).getContinuationPointer()).isNull();
    }

    @Test
    void shouldKeepTheStart_whenOlisRefusesEveryPointer() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 1;
        olis.unknownPointerStatus = "NF";
        olis.release("FAKE-1", START.minusSeconds(60));
        olis.release("FAKE-2", START.minusSeconds(120));
        olis.forgetPointersOnce();
        olis.forgetPointersOnce();

        assertThat(poll().getStatus()).isEqualTo("FAILED");

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
        assertThat(olis.queries).as("the query and its pointer, twice").hasSize(4);
    }

    @Test
    void shouldNotSendAPointer_whenItIsTenMinutesOld() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 1;
        olis.release("FAKE-1", START.minusSeconds(60));
        olis.release("FAKE-2", START.minusSeconds(120));
        olis.alteration = answer -> {
            if (olis.queries.size() == 1) {
                clock.forward(Duration.ofMinutes(10));
            }
            return answer;
        };

        assertThat(poll().getErrorCategory()).isEqualTo("LEASE_LOST");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2");
        assertThat(olis.queries).extracting(query -> query.getContinuationPointer() != null)
                .containsExactly(false, false, true);
    }

    @Test
    void shouldKeepAStartThatWasChanged_whileThePollWasRunning() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        Instant changed = START.minus(Duration.ofDays(5));
        olis.release("FAKE-1", START.minusSeconds(60));
        olis.alteration = answer -> {
            tx.executeWithoutResult(status -> {
                OlisProviderPollState edited = states.find(target.getId());
                edited.setLastPollTimestamp(changed);
                states.saveOrUpdate(edited);
            });
            return answer;
        };

        poll();

        assertThat(startOf(target)).isEqualTo(changed);
    }

    @Test
    void shouldReportAMissingStartTimeOnce_withoutAskingOlis() {
        OlisProviderPollState facility = target(OlisProviderPollState.SCOPE_FACILITY_Z06, null);
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(60));

        OlisPollRun run = poll();
        for (int repeat = 0; repeat < 3; repeat++) {
            clock.forward(Duration.ofMinutes(30));
            poll();
        }

        assertThat(run.getStatus()).isEqualTo("PARTIAL");
        assertThat(run.getErrorCategory()).isEqualTo("START_TIME_MISSING");
        assertThat(run.getTargetsFailed()).isEqualTo(1);
        assertThat(olis.queries).extracting(OlisHl7QueryRequest::getProfile).containsOnly(OlisHl7QueryProfile.Z04);
        assertThat(storedOrders()).as("the other target goes on").containsExactly("FAKE-1");
        assertThat(stored(facility).getLastRunStatus()).isEqualTo("FAILED");
        assertThat(stored(facility).getLastErrorCategory()).isEqualTo("START_TIME_MISSING");
        assertThat(storedAlerts()).singleElement().satisfies(alert -> {
            assertThat(alert.getAlertType()).isEqualTo("START_TIME_MISSING");
            assertThat(alert.getMessage()).contains("FAC FAKE-1").contains("start time");
        });
        assertThat(failureCount()).as("the connection works").isZero();
    }

    @Test
    void shouldNotCallTheConnectionHealthy_whenNoTargetHasAStartTime() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, null);

        assertThat(poll().getStatus()).isEqualTo("FAILED");

        assertThat(olis.queries).isEmpty();
        OlisConfig health = tx.execute(status -> configs.findSingleton().orElseThrow());
        assertThat(health.getLastSuccessAt()).isNull();
        assertThat(health.getLastFailureAt()).isNull();
    }

    private OlisPollRun poll() {
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeSystemPollQuery(any(), anyString())).thenAnswer(call -> olis.answer(call.getArgument(0)));
        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                new OlisFeatureAvailability(() -> "ON"), configs, states, locks, runs, gateway,
                new OlisAuditLogService(mock(OlisTransactionLogDao.class), mock(OlisConsentOverrideLogDao.class),
                        new CommittingAlertDao(), clock),
                mock(SecurityInfoManager.class), transactions, clock);
        orchestrator.setIngestionCallback(ingestion);
        return orchestrator.runScheduledPoll();
    }

    private OlisProviderPollState target(String scope, Instant start) {
        return tx.execute(status -> {
            OlisProviderPollState target = new OlisProviderPollState();
            target.setScopeType(scope);
            target.setProviderNo("999998");
            target.setLicenseType(OlisProviderPollState.SCOPE_FACILITY_Z06.equals(scope) ? "FAC" : "MDL");
            target.setLicenseNumber("FAKE-1");
            target.setLastPollTimestamp(start);
            target.setLastUpdateDate(START);
            return states.saveOrUpdate(target);
        });
    }

    private OlisProviderPollState stored(OlisProviderPollState target) {
        return tx.execute(status -> states.find(target.getId()));
    }

    private Instant startOf(OlisProviderPollState target) {
        return stored(target).getLastPollTimestamp();
    }

    /** The orders in the inbox, each as often as it was stored. */
    private List<String> storedOrders() {
        return tx.execute(status -> em.createQuery("select i.accessionNumber from Hl7TextInfo i", String.class)
                .getResultList());
    }

    private List<OlisPollRun> storedRuns() {
        return tx.execute(status ->
                em.createQuery("select r from OlisPollRun r order by r.id", OlisPollRun.class).getResultList());
    }

    private List<OlisAlertEvent> storedAlerts() {
        return tx.execute(status -> alerts.findUnacknowledged(200));
    }

    private int failureCount() {
        return tx.execute(status -> configs.findSingleton().orElseThrow().getConsecutiveFailureCount());
    }

    /** The service is a transactional bean in the application; here only its DAO needs the transaction. */
    private final class CommittingAlertDao extends OlisAlertEventDao {
        @Override
        public OlisAlertEvent save(OlisAlertEvent alert) {
            return tx.execute(status -> alerts.save(alert));
        }

        @Override
        public boolean exists(String alertType, String message) {
            return Boolean.TRUE.equals(tx.execute(status -> alerts.exists(alertType, message)));
        }
    }

    private static final class BreakableStateDao extends OlisProviderPollStateDao {
        private boolean broken;

        @Override
        public List<OlisProviderPollState> findEnabledTargets() {
            if (broken) {
                throw new DataAccessResourceFailureException("FAKE targets unavailable");
            }
            return super.findEnabledTargets();
        }
    }

    private static final class BreakableLockDao extends OlisPollLockDao {
        private boolean broken;

        @Override
        public boolean releaseLease(String lockName, String ownerNode, Instant now, String auditUser) {
            if (broken) {
                throw new DataAccessResourceFailureException("FAKE release failed");
            }
            return super.releaseLease(lockName, ownerNode, now, auditUser);
        }
    }

    private static final class BreakableRunDao extends OlisPollRunDao {
        private boolean broken;

        @Override
        public OlisPollRun saveOrUpdate(OlisPollRun run) {
            if (broken && run.getId() != null) {
                throw new DataAccessResourceFailureException("FAKE runs unavailable");
            }
            return super.saveOrUpdate(run);
        }
    }

    private static final class ManualClock extends Clock {
        private Instant now;

        ManualClock(Instant now) {
            this.now = now;
        }

        void forward(Duration time) {
            now = now.plus(time);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
