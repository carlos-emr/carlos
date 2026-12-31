/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.IncomingLabRules;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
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
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisRecipientResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
    @Autowired MrpRoutingService mrpRouting;
    @Autowired DemographicDao demographics;
    @Autowired DemographicMergedDao merges;
    @Autowired MeasurementMapDao measurementMap;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired LabMeasurementFilingService filing;
    @Autowired OscarLogDao auditLog;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final ManualClock clock = new ManualClock(START);
    private final OlisStandIn olis = new OlisStandIn(clock);
    private final OlisConfigDao configs = new OlisConfigDao();
    private final BreakableStateDao states = new BreakableStateDao();
    private final BreakableLockDao locks = new BreakableLockDao();
    private final BreakableRunDao runs = new BreakableRunDao();
    private final OlisAlertEventDao alerts = new OlisAlertEventDao();
    /** Orders that the database refuses. */
    private final Set<String> unstorable = new HashSet<>();
    /** Licence numbers whose queries always fail, each with the category of the failure. */
    private final Map<String, String> failing = new HashMap<>();
    private TransactionTemplate tx;
    private OlisInboxIngestionService ingestion;

    @BeforeEach
    void connectThePollTables() {
        tx = new TransactionTemplate(transactions);
        for (Object dao : List.of(configs, states, locks, runs, alerts)) {
            applicationContext.getAutowireCapableBeanFactory().autowireBean(dao);
        }
        Hl7TextInfoDao faultyInfos = mock(Hl7TextInfoDao.class, delegatesTo(infos));
        doAnswer(call -> {
            Hl7TextInfo info = call.getArgument(0);
            if (unstorable.contains(info.getAccessionNumber())) {
                throw new DataAccessResourceFailureException("FAKE report refused");
            }
            infos.persist(info);
            return null;
        }).when(faultyInfos).persist(any());
        ingestion = new OlisInboxIngestionService(new OlisHl7v251ResponseParser(), new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(), messages, faultyInfos, providers, patients, lookups,
                new OlisPatientResolver(lookups, demographics, new DemographicMergeResolver(merges)),
                new OlisRecipientResolver(mrpRouting), measurementMap, filing, auditLog, clock, transactions);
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
            em.createNativeQuery("delete from incomingLabRulesType").executeUpdate();
            em.createQuery("delete from IncomingLabRules").executeUpdate();
            em.createQuery("delete from Demographic d where d.lastName = 'FAKE-POLL'").executeUpdate();
            em.createQuery("delete from Provider p where p.providerNo like 'FAKE%'").executeUpdate();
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

    @ParameterizedTest
    @CsvSource({"true, SUCCESS", "false, FAILED"})
    void shouldLeaveATargetSwitchedOff_whenAnAdministratorDoesItWhileThePollWrites(boolean answered, String result) {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        if (!answered) {
            failing.put("FAKE-1", "TIMEOUT");
        }
        try (ExecutorService administrator = Executors.newSingleThreadExecutor()) {
            states.whileWriting = () -> {
                Future<?> change = administrator.submit(() -> tx.executeWithoutResult(_ ->
                        em.createQuery("UPDATE OlisProviderPollState t SET t.enabled = false").executeUpdate()));
                try {
                    change.get(500, TimeUnit.MILLISECONDS);
                } catch (TimeoutException _) {
                    // It waits for the poll.
                } catch (Exception failure) {
                    throw new AssertionError(failure);
                }
            };

            poll();
        }

        assertThat(stored(target).getLastRunStatus()).isEqualTo(result);
        assertThat(stored(target).isEnabled()).isFalse();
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

    @Test
    void shouldAskForFewerReports_whenTheAnswerIsTooLarge() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.largestAnswer = 5;
        for (int order = 0; order < 12; order++) {
            olis.release(new OlisStandIn.Report(
                    "FAKE-" + order, List.of(START.minusSeconds(600 - order)), "ST", order < 2 ? 5 : 1));
        }

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(storedOrders()).hasSize(12).doesNotHaveDuplicates();
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(589));
        assertThat(olis.queries).extracting(OlisHl7QueryRequest::getMaxQuantity).startsWith(100, 10, 1).endsWith(1);
        assertThat(olis.queries).extracting(OlisHl7QueryRequest::getEndTimestamp).containsOnly(START);
    }

    @Test
    void shouldNameTheSizeAsTheCause_whenOneReportAloneIsTooLarge() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.largestAnswer = 5;
        olis.release(new OlisStandIn.Report("FAKE-1", List.of(START.minusSeconds(60)), "ST", 6));

        assertThat(poll().getErrorCategory()).isEqualTo("SOAP_RESPONSE_TOO_LARGE");

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
    }

    @Test
    void shouldStoreTheOtherReports_whenOneCannotBeRead() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(180));
        olis.release(new OlisStandIn.Report("FAKE-NO-TYPE", List.of(START.minusSeconds(60)), "", 1));
        olis.release("FAKE-3", START.minusSeconds(120));

        OlisPollRun run = poll();
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(run.getStatus()).as("the connection works").isEqualTo("SUCCESS");
        assertThat(run.getErrorCategory()).isEqualTo("REPORT_UNREADABLE");
        assertThat(run.getReportsReceived()).isEqualTo(3);
        assertThat(run.getReportsIngested()).isEqualTo(2);
        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-3");
        assertThat(startOf(target)).as("it stays unreadable").isEqualTo(START.minusSeconds(60));
        assertThat(stored(target).getLastErrorCategory()).isEqualTo("REPORT_UNREADABLE");
        assertThat(storedAlerts()).as("raised once").singleElement().satisfies(alert -> {
            assertThat(alert.getSeverity()).isEqualTo("CRITICAL");
            assertThat(alert.getMessage()).contains("FAKE-NO-TYPE").doesNotContain("POLL", "value", "9999999903");
        });
    }

    @Test
    void shouldAskOnceMoreForAReport_whenItCouldNotBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(180));
        olis.release("FAKE-BROKEN", START.minusSeconds(120));
        olis.release("FAKE-3", START.minusSeconds(60));
        unstorable.add("FAKE-BROKEN");

        OlisPollRun run = poll();

        assertThat(run.getStatus()).isEqualTo("SUCCESS");
        assertThat(run.getErrorCategory()).isEqualTo("REPORT_NOT_STORED");
        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-3");
        assertThat(storedMessages()).as("nothing is left of the broken one").isEqualTo(2);
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
        assertThat(storedAlerts()).singleElement()
                .satisfies(alert -> assertThat(alert.getMessage()).contains("FAKE-BROKEN"));

        unstorable.clear();
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-3", "FAKE-BROKEN");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldGoOnAfterTheSecondPoll_whenAReportCanNeverBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-BROKEN", START.minusSeconds(120));
        olis.release("FAKE-2", START.minusSeconds(60));
        unstorable.add("FAKE-BROKEN");

        poll();
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
        assertThat(storedAlerts()).hasSize(1);
        assertThat(storedOrders()).containsExactly("FAKE-2");
    }

    @Test
    void shouldAskOnceMoreForEveryPractitioner_whenAReportCouldNotBeStored() {
        OlisProviderPollState first = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-1",
                provider("FAKE1", "1"), START.minusSeconds(3600));
        OlisProviderPollState second = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-2",
                provider("FAKE2", "1"), START.minusSeconds(3600));
        olis.release("FAKE-BROKEN", START.minusSeconds(120));
        olis.release("FAKE-2", START.minusSeconds(60));
        unstorable.add("FAKE-BROKEN");
        poll();
        unstorable.clear();
        clock.forward(Duration.ofMinutes(30));

        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-BROKEN", "FAKE-2");
        assertThat(inboxesWith("FAKE-BROKEN")).containsExactlyInAnyOrder("FAKE1", "FAKE2");
        assertThat(storedAlerts()).extracting(OlisAlertEvent::getMessage).hasSize(2)
                .anyMatch(message -> message.contains("MDL FAKE-1")).anyMatch(message -> message.contains("MDL FAKE-2"));
        assertThat(List.of(startOf(first), startOf(second))).containsOnly(START.minusSeconds(60));
    }

    @Test
    void shouldFailTheTarget_whenNoReportCanBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(120));
        olis.release("FAKE-2", START.minusSeconds(60));
        unstorable.addAll(List.of("FAKE-1", "FAKE-2"));

        OlisPollRun run = poll();

        assertThat(run.getStatus()).isEqualTo("FAILED");
        assertThat(run.getErrorCategory()).isEqualTo("REPORT_NOT_STORED");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
        assertThat(storedAlerts()).extracting(OlisAlertEvent::getMessage).hasSize(2)
                .anyMatch(message -> message.contains("order FAKE-1 "))
                .anyMatch(message -> message.contains("order FAKE-2 "));
        assertThat(failureCount()).isEqualTo(1);
    }

    @Test
    void shouldNotFailTheTarget_whenTheDatabaseTakesOtherNewReports() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-BROKEN", START.minusSeconds(60));
        unstorable.add("FAKE-BROKEN");
        assertThat(poll().getStatus()).as("a single report can be the cause itself").isEqualTo("SUCCESS");
        clock.forward(Duration.ofMinutes(30));
        olis.release("FAKE-2", START.plusSeconds(60));
        olis.release("FAKE-3", START.plusSeconds(120));
        olis.release("FAKE-4", START.plusSeconds(180));
        unstorable.addAll(List.of("FAKE-3", "FAKE-4"));

        OlisPollRun run = poll();

        assertThat(storedOrders()).containsExactly("FAKE-2");
        assertThat(run.getStatus()).isEqualTo("SUCCESS");
        assertThat(run.getErrorCategory()).isEqualTo("REPORT_NOT_STORED");
        assertThat(failureCount()).isZero();
    }

    @Test
    void shouldStillStoreLaterReports_whenSeveralCanNeverBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-BROKEN-1", START.minusSeconds(120));
        olis.release("FAKE-BROKEN-2", START.minusSeconds(60));
        unstorable.addAll(List.of("FAKE-BROKEN-1", "FAKE-BROKEN-2"));
        poll();
        // A quiet practitioner: the first period of 30 days holds only the two that cannot be stored.
        Instant later = START.plus(Duration.ofDays(35));
        olis.release("FAKE-3", later);
        olis.release("FAKE-4", later.plusSeconds(60));
        clock.forward(Duration.ofDays(37));

        OlisPollRun run = poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-3", "FAKE-4");
        assertThat(startOf(target)).isEqualTo(later.plusSeconds(60));
        assertThat(run.getStatus()).isEqualTo("SUCCESS");
        assertThat(run.getErrorCategory()).isEqualTo("REPORT_NOT_STORED");
        assertThat(storedAlerts()).as("one for each, raised once").hasSize(2);
    }

    @Test
    void shouldReadTheFurtherPages_whenNoReportOfOneCanBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.ownPageSize = 2;
        olis.release("FAKE-BROKEN-1", START.minusSeconds(240));
        olis.release("FAKE-BROKEN-2", START.minusSeconds(180));
        olis.release("FAKE-3", START.minusSeconds(120));
        olis.release("FAKE-4", START.minusSeconds(60));
        unstorable.addAll(List.of("FAKE-BROKEN-1", "FAKE-BROKEN-2"));

        assertThat(poll().getStatus()).as("the database takes reports").isEqualTo("SUCCESS");

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-3", "FAKE-4");
        assertThat(startOf(target)).as("both are asked for once more").isEqualTo(START.minusSeconds(3600));
        clock.forward(Duration.ofMinutes(30));
        poll();
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldLoseNoReport_whenTheDatabaseTakesNoneForHours() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(120));
        olis.release("FAKE-2", START.minusSeconds(60));
        unstorable.addAll(List.of("FAKE-1", "FAKE-2"));
        for (int repeat = 0; repeat < 4; repeat++) {
            poll();
            clock.forward(Duration.ofMinutes(30));
        }
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(3600));
        assertThat(storedAlerts()).as("the connection works, so no outage").extracting(OlisAlertEvent::getAlertType)
                .containsExactly("REPORT_MISSING", "REPORT_MISSING");
        unstorable.clear();

        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2");
        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldLoseNoReport_whenTheDatabaseStopsTakingThemAfterAnOrdinaryPoll() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-0", START.minusSeconds(600));
        assertThat(poll().getStatus()).isEqualTo("SUCCESS");
        clock.forward(Duration.ofMinutes(30));
        List<String> refused = List.of("FAKE-1", "FAKE-2", "FAKE-3", "FAKE-4", "FAKE-5");
        for (String order : refused) {
            olis.release(order, START.plusSeconds(60L * (1 + refused.indexOf(order))));
        }
        unstorable.addAll(refused);

        assertThat(poll().getStatus()).as("OLIS sends FAKE-0 again, but nothing new gets in").isEqualTo("FAILED");
        for (int repeat = 0; repeat < 3; repeat++) {
            clock.forward(Duration.ofMinutes(30));
            assertThat(poll().getErrorCategory()).isEqualTo("REPORT_NOT_STORED");
            assertThat(startOf(target)).isEqualTo(START.minusSeconds(600));
        }
        assertThat(storedAlerts()).as("one for each").hasSize(5);
        unstorable.clear();
        clock.forward(Duration.ofMinutes(30));
        poll();

        assertThat(storedOrders())
                .containsExactlyInAnyOrder("FAKE-0", "FAKE-1", "FAKE-2", "FAKE-3", "FAKE-4", "FAKE-5");
        assertThat(startOf(target)).isEqualTo(START.plusSeconds(300));
    }

    @Test
    void shouldLoseNoReport_whenTheDatabaseStopsTakingThemDuringAPoll() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-1", START.minusSeconds(180));
        olis.release("FAKE-2", START.minusSeconds(120));
        olis.release(new OlisStandIn.Report("FAKE-NO-TYPE", List.of(START.minusSeconds(60)), "", 1));
        unstorable.add("FAKE-2");
        for (int repeat = 0; repeat < 4; repeat++) {
            assertThat(poll().getStatus()).isEqualTo("SUCCESS");
            clock.forward(Duration.ofMinutes(30));
        }
        assertThat(startOf(target)).as("the newest in the inbox").isEqualTo(START.minusSeconds(180));
        unstorable.clear();

        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-1", "FAKE-2");
        assertThat(startOf(target)).as("asking again does not help the unreadable one").isEqualTo(START.minusSeconds(60));
    }

    @Test
    void shouldLoseNoNewReport_whenOlderOnesCanNeverBeStored() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release("FAKE-BROKEN", START.minusSeconds(120));
        olis.release("FAKE-2", START.minusSeconds(60));
        unstorable.add("FAKE-BROKEN");
        poll();
        clock.forward(Duration.ofMinutes(30));
        olis.release("FAKE-3", START.plusSeconds(60));
        olis.release("FAKE-4", START.plusSeconds(120));
        unstorable.addAll(List.of("FAKE-3", "FAKE-4"));
        for (int repeat = 0; repeat < 3; repeat++) {
            poll();
            clock.forward(Duration.ofMinutes(30));
        }
        assertThat(startOf(target)).as("past the broken one, not past the new ones").isEqualTo(START.minusSeconds(60));
        unstorable.removeAll(List.of("FAKE-3", "FAKE-4"));

        poll();

        assertThat(storedOrders()).containsExactlyInAnyOrder("FAKE-2", "FAKE-3", "FAKE-4");
        assertThat(startOf(target)).isEqualTo(START.plusSeconds(120));
    }

    @Test
    void shouldNameTheRealFailure_whenAnotherTargetMissesAReport() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        olis.release(new OlisStandIn.Report("FAKE-NO-TYPE", List.of(START.minusSeconds(60)), "", 1));
        for (int repeat = 0; repeat < 3; repeat++) {
            olis.onceWhen(query -> "FAKE-9".equals(query.getPractitionerLicenseNumber()), () -> {
                throw new OlisTransportException("AUTH_FAILURE", "FAKE", "FAKE refused certificate");
            });
            assertThat(poll().getErrorCategory()).isEqualTo("AUTH_FAILURE");
            clock.forward(Duration.ofMinutes(30));
        }

        OlisConfig health = tx.execute(status -> configs.findSingleton().orElseThrow());
        assertThat(health.getLastFailureCategory()).isEqualTo("AUTH_FAILURE");
        assertThat(storedAlerts()).extracting(OlisAlertEvent::getAlertType)
                .containsExactlyInAnyOrder("REPORT_MISSING", "AUTH_FAILURE");
    }

    @Test
    void shouldNameTheMissingStart_whenAnotherTargetMissesAReport() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", null);
        olis.release(new OlisStandIn.Report("FAKE-NO-TYPE", List.of(START.minusSeconds(60)), "", 1));

        OlisPollRun run = poll();

        assertThat(run.getStatus()).isEqualTo("PARTIAL");
        assertThat(run.getErrorCategory()).as("why a target failed").isEqualTo("START_TIME_MISSING");
    }

    @Test
    void shouldStartTheNextQueryAtTheNewestChange_ofAnOrderThatCannotBeRead() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(1800));
        olis.release(new OlisStandIn.Report(
                "FAKE-NO-TYPE", List.of(START.minusSeconds(60), START.minusSeconds(3000)), "", 1));

        assertThat(poll().getErrorCategory()).isEqualTo("REPORT_UNREADABLE");

        assertThat(startOf(target)).isEqualTo(START.minusSeconds(60));
    }

    /** Nobody opens the inbox of a provider who left the clinic or whose number was mistyped. */
    @Test
    void shouldPutTheReportIntoTheUnclaimedInbox_whenTheProviderOfTheTargetIsNotActive() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-1", provider("FAKE1", "0"), START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-2", "FAKE3", START.minusSeconds(3600));
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxesWith("FAKE-REPORT")).containsExactly(ProviderLabRoutingDao.UNCLAIMED_PROVIDER);
    }

    @Test
    void shouldPutTheReportIntoTheInboxOfTheTarget_whenItsProviderIsActive() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-1", provider("FAKE1", "1"), START.minusSeconds(3600));
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxesWith("FAKE-REPORT")).containsExactly("FAKE1");
    }

    /** As for the reports that a laboratory sends itself: Administration, Labs/Inbox, Lab Forwarding Rules. */
    @ParameterizedTest
    @ValueSource(strings = {"1", "0"})
    void shouldFollowTheForwardingRule_ofTheProviderOfTheTarget(String stillWorksHere) {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-1", provider("FAKE1", stillWorksHere),
                START.minusSeconds(3600));
        rule("FAKE1", "F", provider("FAKE2", "1"));
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxEntries("FAKE-REPORT")).containsExactlyInAnyOrder("FAKE1 F", "FAKE2 N");
    }

    @Test
    void shouldEndTheForwarding_whenTheRulesFormACircle() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-1", provider("FAKE1", "1"), START.minusSeconds(3600));
        rule("FAKE1", "N", provider("FAKE2", "1"));
        rule("FAKE2", "N", "FAKE1");
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxEntries("FAKE-REPORT")).containsExactlyInAnyOrder("FAKE1 N", "FAKE2 N");
    }

    @ParameterizedTest
    @CsvSource({OlisProviderPollState.SCOPE_FACILITY_Z06 + ", 1, FAKE2", OlisProviderPollState.SCOPE_FACILITY_Z06 + ", 0, 0",
            OlisProviderPollState.SCOPE_PROVIDER_Z04 + ", 1, FAKE2"})
    void shouldGiveTheReportToThePatientsDoctor_whenItsClinicianLeft(
            String scope, String doctorStillWorksHere, String inbox) {
        chart(provider("FAKE2", doctorStillWorksHere));
        licensed(provider("FAKE1", "0"), "FAKE-900");
        target(scope, "FAKE-900", "FAKE1", START.minusSeconds(3600));
        orderedBy("FAKE-900");
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxEntries("FAKE-REPORT")).containsExactly(inbox + " N");
    }

    @Test
    void shouldFollowTheForwardingRule_ofTheClinicianInTheReport() {
        chart(provider("FAKE3", "1"));
        licensed(provider("FAKE1", "1"), "FAKE-900");
        rule("FAKE1", "N", provider("FAKE2", "1"));
        target(OlisProviderPollState.SCOPE_FACILITY_Z06, START.minusSeconds(3600));
        orderedBy("FAKE-900");
        olis.release("FAKE-REPORT", START.minusSeconds(60));

        assertThat(poll().getStatus()).isEqualTo("SUCCESS");

        assertThat(inboxEntries("FAKE-REPORT")).containsExactlyInAnyOrder("FAKE1 N", "FAKE2 N");
    }

    /** The rules are for reports that arrive. This one was looked for, so nobody else waits for it. */
    @Test
    void shouldGiveAnImportToItsUserOnly_whateverTheRulesSay() {
        int chart = chart(provider("FAKE1", "1"));
        rule("FAKE1", "F", provider("FAKE2", "1"));
        olis.release("FAKE-REPORT", START.minusSeconds(60));
        OlisHl7QueryRequest search = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01).patientHin("9999999903")
                .patientDob(LocalDate.of(1980, 1, 2)).patientSex("F").startTimestamp(START.minusSeconds(3600)).endTimestamp(START).build();
        OlisNormalizedReport found = new OlisHl7v251ResponseParser().parse(olis.answer(search).hl7ResponsePayload())
                .reports().getFirst();

        ingestion.ingestNormalizedReport(found, chart, "FAKE1", "FAKE1");

        assertThat(inboxEntries("FAKE-REPORT")).containsExactly("FAKE1 N");
    }

    /** The threshold of the clinic is three failed polls in a row. */
    @Test
    void shouldRaiseOneAlert_forAllFailedPollsOfAnOutage() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        poll();

        failedPolls(2, OlisStandIn::timeout);
        assertThat(storedAlerts()).isEmpty();
        failedPolls(4, OlisStandIn::timeout);

        assertThat(storedAlerts()).singleElement().satisfies(alert -> {
            assertThat(alert.getAlertType()).isEqualTo("POLL_OUTAGE");
            assertThat(alert.getMessage()).contains("TIMEOUT", "since " + START);
        });

        poll();
        clock.forward(Duration.ofMinutes(30));
        failedPolls(4, OlisStandIn::timeout);

        assertThat(storedAlerts()).as("a new outage").hasSize(2);
    }

    @Test
    void shouldNotRepeatAnAcknowledgedAlert_whileTheOutageLasts() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        failedPolls(3, OlisStandIn::timeout);
        Long alert = storedAlerts().getFirst().getId();
        Instant seen = clock.instant();

        tx.executeWithoutResult(status -> alerts.acknowledge(alert, "FAKE1", seen));
        clock.forward(Duration.ofMinutes(5));
        tx.executeWithoutResult(status -> alerts.acknowledge(alert, "FAKE2", clock.instant()));
        failedPolls(3, OlisStandIn::timeout);

        assertThat(storedAlerts()).isEmpty();
        OlisAlertEvent stored = tx.execute(status -> alerts.find(alert));
        assertThat(stored.getAcknowledgedBy()).as("who saw it first").isEqualTo("FAKE1");
        assertThat(stored.getAcknowledgedAt()).isEqualTo(seen);
    }

    /** An expired certificate needs somebody to act, also when OLIS was already out of reach for another reason. */
    @Test
    void shouldRaiseAnotherAlert_whenTheCauseOfTheOutageChanges() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        failedPolls(4, OlisStandIn::timeout);

        failedPolls(2, () -> {
            throw new OlisTransportException("CERTIFICATE_EXPIRED", "FAKE-CODE", "FAKE expired");
        });

        assertThat(storedAlerts()).extracting(OlisAlertEvent::getAlertType)
                .containsExactly("TLS_OR_SIGNATURE_ERROR", "POLL_OUTAGE");
    }

    /** A practitioner whom OLIS always refuses must not hide that nobody's reports arrive any more. */
    @Test
    void shouldRaiseAnAlertForEachOutage_whileOneTargetIsAlwaysRefused() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", START.minusSeconds(3600));
        failing.put("FAKE-9", "HL7_APP_ERROR");
        polls(4);
        assertThat(acknowledgeAll()).singleElement().asString()
                .contains("MDL FAKE-9", "HL7_APP_ERROR", "since " + START.minusSeconds(60));

        for (int outage = 0; outage < 2; outage++) {
            Instant lastAnswer = clock.instant().minus(Duration.ofMinutes(30));
            failing.putAll(Map.of("FAKE-1", "TIMEOUT", "FAKE-9", "TIMEOUT"));
            polls(2);
            assertThat(storedAlerts()).as("below the threshold").isEmpty();
            polls(4);
            assertThat(acknowledgeAll()).singleElement().asString()
                    .startsWith("No OLIS poll succeeded since " + lastAnswer + " ").contains("TIMEOUT");

            failing.remove("FAKE-1");
            failing.put("FAKE-9", "HL7_APP_ERROR");
            polls(4);
            assertThat(storedAlerts()).as("the refused target is known").isEmpty();
        }
    }

    @Test
    void shouldRaiseAnAlertForEachTarget_thatFailsWhileOthersWork() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-8", "999996", START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", START.minusSeconds(3600));
        failing.put("FAKE-9", "HL7_APP_ERROR");
        polls(4);
        acknowledgeAll();

        for (int trouble = 0; trouble < 2; trouble++) {
            failing.put("FAKE-8", trouble == 0 ? "HL7_APP_ERROR" : "QUERY_INCOMPLETE");
            polls(2);
            assertThat(storedAlerts()).as("below the threshold").isEmpty();
            polls(3);
            assertThat(acknowledgeAll()).singleElement().asString().contains("MDL FAKE-8").endsWith(")");
            failing.remove("FAKE-8");
            polls(1);
        }
        assertThat(failureCount()).as("the connection works").isZero();
    }

    /** OLIS answers again in the middle of a poll: the targets that were tried before that failed once more. */
    @ParameterizedTest
    @ValueSource(ints = {2, 6})
    void shouldRaiseNoAlertForATarget_whenAnOutageEndsDuringAPoll(int failedPolls) {
        for (int number = 1; number <= 4; number++) {
            target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-" + number, "99999" + number, START.minusSeconds(3600));
        }
        polls(1);
        for (int number = 1; number <= 4; number++) {
            failing.put("FAKE-" + number, "TIMEOUT");
        }
        polls(failedPolls);
        assertThat(acknowledgeAll()).as("the outage itself").hasSize(failedPolls < 3 ? 0 : 1);

        failing.keySet().removeAll(Set.of("FAKE-3", "FAKE-4"));
        polls(1);
        assertThat(storedRuns().getLast().getStatus()).isEqualTo("PARTIAL");
        assertThat(storedAlerts()).isEmpty();

        failing.remove("FAKE-2");
        polls(1);
        assertThat(storedAlerts()).as("below the threshold").isEmpty();
        polls(1);
        assertThat(acknowledgeAll()).as("still failing while the others are read").singleElement().asString()
                .startsWith("No OLIS poll of MDL FAKE-1 succeeded since " + START + " ");
    }

    /** Such a poll counts as a failure of the connection, so it says nothing about the target it began with. */
    @Test
    void shouldRaiseNoAlertForATarget_afterPollsThatLostTheirLease() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", START.minusSeconds(3600));
        failing.put("FAKE-1", "TIMEOUT");
        locks.lostAfterOneTarget = true;
        polls(3);
        assertThat(storedRuns()).extracting(OlisPollRun::getErrorCategory).containsOnly("LEASE_LOST");
        assertThat(acknowledgeAll()).singleElement().asString().contains("LEASE_LOST");

        locks.lostAfterOneTarget = false;
        polls(1);

        assertThat(storedAlerts()).isEmpty();
    }

    /** The first months of this target are read at every poll, but it never gets to today. */
    @Test
    void shouldRaiseOneAlert_whenOnlyTheLastPeriodOfATargetFails() {
        target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        OlisProviderPollState behind = target(
                OlisProviderPollState.SCOPE_PROVIDER_Z04, "FAKE-9", "999997", START.minus(Duration.ofDays(100)));
        olis.release("FAKE-REPORT", START.minus(Duration.ofDays(90)));

        for (int repeat = 0; repeat < 6; repeat++) {
            olis.onceWhen(query -> "FAKE-9".equals(query.getPractitionerLicenseNumber())
                    && query.getEndTimestamp().equals(clock.instant()), OlisStandIn::timeout);
            polls(1);
        }

        assertThat(startOf(behind)).as("the first months").isEqualTo(START.minus(Duration.ofDays(90)));
        assertThat(acknowledgeAll()).singleElement().asString().contains("MDL FAKE-9", "TIMEOUT");
    }

    /** Switching off the target that fails does not repair the connection. */
    @Test
    void shouldNotCallTheConnectionHealthy_whenNoTargetIsSwitchedOn() {
        OlisProviderPollState target = target(OlisProviderPollState.SCOPE_PROVIDER_Z04, START.minusSeconds(3600));
        failedPolls(3, OlisStandIn::timeout);
        tx.executeWithoutResult(status -> {
            OlisProviderPollState edited = states.find(target.getId());
            edited.setEnabled(false);
            states.saveOrUpdate(edited);
        });
        olis.queries.clear();

        OlisPollRun run = poll();

        assertThat(olis.queries).isEmpty();
        assertThat(run.getStatus()).isEqualTo("DISABLED");
        assertThat(run.getErrorCategory()).isEqualTo("NO_POLLING_TARGET");
        assertThat(failureCount()).isEqualTo(3);
        OlisConfig health = tx.execute(status -> configs.findSingleton().orElseThrow());
        assertThat(health.getLastSuccessAt()).isNull();
        assertThat(health.getLastFailureCategory()).isEqualTo("TIMEOUT");
    }

    private void polls(int number) {
        for (int poll = 0; poll < number; poll++) {
            poll();
            clock.forward(Duration.ofMinutes(30));
        }
    }

    /** Returns the texts of the alerts that the settings page lists, and takes them off the page. */
    private List<String> acknowledgeAll() {
        List<OlisAlertEvent> active = storedAlerts();
        tx.executeWithoutResult(status ->
                active.forEach(alert -> alerts.acknowledge(alert.getId(), "FAKE1", clock.instant())));
        return active.stream().map(OlisAlertEvent::getMessage).toList();
    }

    private void failedPolls(int number, Supplier<OlisSoapResponse> failure) {
        for (int poll = 0; poll < number; poll++) {
            olis.onceWhen(query -> true, failure);
            poll();
            clock.forward(Duration.ofMinutes(30));
        }
    }

    private OlisPollRun poll() {
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeSystemPollQuery(any(), anyString())).thenAnswer(call -> {
            OlisHl7QueryRequest query = call.getArgument(0);
            String category = failing.get(query.getPractitionerLicenseNumber());
            if (category != null) {
                throw new OlisTransportException(category, "FAKE-CODE", "FAKE failure");
            }
            return olis.answer(query);
        });
        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                new OlisFeatureAvailability(() -> "ON"), configs, states, locks, runs, gateway,
                new OlisAuditLogService(mock(OlisTransactionLogDao.class), mock(OlisConsentOverrideLogDao.class),
                        new CommittingAlertDao(), clock),
                mock(SecurityInfoManager.class), transactions, clock);
        orchestrator.setIngestionCallback(ingestion);
        return orchestrator.runScheduledPoll();
    }

    @Test
    void shouldCountPartialPollsWithNullMomentAndNullCategory_andProtectPollLockOnClockStep() {
        tx.executeWithoutResult(status -> {
            OlisPollRun nullCategory = new OlisPollRun();
            nullCategory.setTriggerType(OlisPollRun.TriggerType.SCHEDULED.name());
            nullCategory.setTriggeredByProvider("SYSTEM");
            nullCategory.setStartedAt(START.minusSeconds(120));
            nullCategory.setStatus(OlisPollRun.RunStatus.PARTIAL.name());
            nullCategory.setErrorCategory(null);
            nullCategory.setLastUpdateUser("SYSTEM");
            nullCategory.setLastUpdateDate(START.minusSeconds(120));
            runs.saveOrUpdate(nullCategory);

            OlisPollRun targetFailure = new OlisPollRun();
            targetFailure.setTriggerType(OlisPollRun.TriggerType.SCHEDULED.name());
            targetFailure.setTriggeredByProvider("SYSTEM");
            targetFailure.setStartedAt(START.minusSeconds(60));
            targetFailure.setStatus(OlisPollRun.RunStatus.PARTIAL.name());
            targetFailure.setErrorCategory("SOAP_TIMEOUT");
            targetFailure.setLastUpdateUser("SYSTEM");
            targetFailure.setLastUpdateDate(START.minusSeconds(60));
            runs.saveOrUpdate(targetFailure);

            OlisPollRun leaseLost = new OlisPollRun();
            leaseLost.setTriggerType(OlisPollRun.TriggerType.SCHEDULED.name());
            leaseLost.setTriggeredByProvider("SYSTEM");
            leaseLost.setStartedAt(START.minusSeconds(30));
            leaseLost.setStatus(OlisPollRun.RunStatus.PARTIAL.name());
            leaseLost.setErrorCategory(OlisPollRun.LEASE_LOST);
            leaseLost.setLastUpdateUser("SYSTEM");
            leaseLost.setLastUpdateDate(START.minusSeconds(30));
            runs.saveOrUpdate(leaseLost);
        });

        Long allPartial = tx.execute(status -> runs.countPartialPollsStartedAfter(null));
        Long recentPartial = tx.execute(status -> runs.countPartialPollsStartedAfter(START.minusSeconds(90)));
        assertThat(allPartial).isEqualTo(2L);
        assertThat(recentPartial).isEqualTo(1L);

        // Verify OlisPollLockDao protects active leases across small backward clock steps
        // while reclaiming leases stranded far in the future.
        Boolean acquired = tx.execute(status -> locks.tryAcquireLease(
                "OLIS_TEST_LOCK", "node-a:1", START, Duration.ofMinutes(10), "SYSTEM"));
        assertThat(acquired).isTrue();
        // 2-minute NTP step-back: remaining lease (12m) stays within 1h tolerance -> rejected.
        Boolean stepBackStolen = tx.execute(status -> locks.tryAcquireLease(
                "OLIS_TEST_LOCK", "node-b:2", START.minus(Duration.ofMinutes(2)),
                Duration.ofMinutes(10), "SYSTEM"));
        assertThat(stepBackStolen).isFalse();
        // Far-future stranded lease (> leaseDuration + 1h ahead of now) -> reclaimed.
        Boolean farFutureReclaimed = tx.execute(status -> locks.tryAcquireLease(
                "OLIS_TEST_LOCK", "node-b:3", START.minus(Duration.ofHours(3)),
                Duration.ofMinutes(10), "SYSTEM"));
        assertThat(farFutureReclaimed).isTrue();
    }

    private OlisProviderPollState target(String scope, Instant start) {
        return target(scope, "FAKE-1", "999998", start);
    }

    private OlisProviderPollState target(String scope, String license, String providerNo, Instant start) {
        return tx.execute(status -> {
            OlisProviderPollState target = new OlisProviderPollState();
            target.setScopeType(scope);
            target.setProviderNo(providerNo);
            target.setLicenseType(OlisProviderPollState.SCOPE_FACILITY_Z06.equals(scope) ? "FAC" : "MDL");
            target.setLicenseNumber(license);
            target.setLastPollTimestamp(start);
            target.setLastUpdateDate(START.minusSeconds(60));
            return states.saveOrUpdate(target);
        });
    }

    private String provider(String number, String status) {
        tx.executeWithoutResult(transaction -> {
            Provider provider = new Provider(number, "FAKE-LAST", "doctor", "F", "", "FAKE-FIRST");
            provider.setStatus(status);
            em.persist(provider);
        });
        return number;
    }

    private void licensed(String providerNo, String licence) {
        tx.executeWithoutResult(status -> {
            Provider provider = em.find(Provider.class, providerNo);
            provider.setPractitionerNo(licence);
            provider.setPractitionerNoType("CPSO");
        });
    }

    private void orderedBy(String licence) {
        olis.alteration = answer -> answer.replaceAll("(OBR(?:\\|[^|\r]*){15}\\|)",
                "$1" + licence + "^FAKE-LAST^FAKE-FIRST^^^^^^^^^^MDL^^^^^^^^^ON&Ontario&HL70347");
    }

    /** A forwarding rule: what happens to the provider's own copy, and who else gets the report. */
    private void rule(String providerNo, String ownStatus, String recipient) {
        tx.executeWithoutResult(transaction -> {
            IncomingLabRules rule = new IncomingLabRules();
            rule.setProviderNo(providerNo);
            rule.setStatus(ownStatus);
            rule.setFrwdProviderNo(recipient);
            rule.addForwardType("HL7");
            em.persist(rule);
        });
    }

    /** The chart of the patient in the reports. */
    private int chart(String doctor) {
        return tx.execute(status -> {
            Demographic patient = new Demographic();
            patient.setHin("9999999903");
            patient.setLastName("FAKE-POLL");
            patient.setFirstName("FAKE-ONE");
            patient.setSex("F");
            patient.setYearOfBirth("1980");
            patient.setMonthOfBirth("01");
            patient.setDateOfBirth("02");
            patient.setProviderNo(doctor);
            patient.setPatientStatus("AC");
            em.persist(patient);
            return patient.getDemographicNo();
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

    private List<String> inboxesWith(String order) {
        return tx.execute(status -> em.createQuery("select r.providerNo from ProviderLabRoutingModel r, Hl7TextInfo i"
                + " where i.labNumber = r.labNo and i.accessionNumber = :order", String.class)
                .setParameter("order", order).getResultList());
    }

    /** Provider and status of each inbox entry. */
    private List<String> inboxEntries(String order) {
        return tx.execute(status -> em.createQuery("select concat(r.providerNo, ' ', r.status)"
                + " from ProviderLabRoutingModel r, Hl7TextInfo i where i.labNumber = r.labNo"
                + " and i.accessionNumber = :order", String.class).setParameter("order", order).getResultList());
    }

    private long storedMessages() {
        return tx.execute(status -> em.createQuery("select count(m) from Hl7TextMessage m", Long.class)
                .getSingleResult());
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
        /** What somebody else does once, between reading and writing a target. */
        private Runnable whileWriting;

        @Override
        public OlisProviderPollState saveOrUpdate(OlisProviderPollState target) {
            Runnable other = whileWriting;
            whileWriting = null;
            if (other != null) {
                other.run();
            }
            return super.saveOrUpdate(target);
        }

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
        private boolean lostAfterOneTarget;
        private String lastRenewedBy;

        @Override
        public boolean renewLease(
                String lockName, String ownerNode, Instant now, Duration leaseDuration, String auditUser) {
            if (lostAfterOneTarget && ownerNode.equals(lastRenewedBy)) {
                return false;
            }
            lastRenewedBy = ownerNode;
            return super.renewLease(lockName, ownerNode, now, leaseDuration, auditUser);
        }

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
