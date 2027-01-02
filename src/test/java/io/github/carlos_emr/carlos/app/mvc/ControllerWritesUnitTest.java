/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.test.support.ApplicationBeans;
import io.github.carlos_emr.carlos.test.support.ShrinkingList;

import jakarta.persistence.EntityManager;
import org.apache.logging.log4j.Logger;
import org.hibernate.Session;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.jdbc.core.simple.SimpleJdbcInsert;
import org.springframework.jdbc.object.SqlUpdate;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Everything that a page controller stores is stored by a service in one transaction. Read from the compiled classes: every
 * call is followed from the controllers through helpers, static methods and services to the place that writes.
 *
 * <p>What still breaks a rule stands in a list that can only get shorter. How to repair a line is described in
 * {@code docs/web-pages.md} under "Writes". After a repair
 * {@code mvn test -Dtest=ControllerWritesUnitTest -Dcarlos.shortenLists=true} takes it off the list.</p>
 *
 * @since 2026-12-31
 */
@Tag("unit")
@DisplayName("Writes of page controllers")
class ControllerWritesUnitTest {

    private static final ShrinkingList LIST = new ShrinkingList(Path.of("src/test/resources/mvc/unfinished-writes.txt"));

    /** Methods whose writes hold without a transaction that can be seen here, by the reason. */
    private static final Map<String, List<String>> COVERED_OTHERWISE = Map.ofEntries(
            Map.entry("Each write is complete by itself and has to stay whatever becomes of the sign-in: the count of failed codes in a"
                    + " transaction of its DAO, the renewed password hash in one conditional update. The tests of carlos-ctl read this file",
                    List.of("login.Login2Action.authenticateCredentials", "login.Login2Action.validateMfaAndCompleteLogin")),
            Map.entry("Records each answer of the broker by itself; no transaction may be open while the broker is asked",
                    List.of("integration.oneid.service.OneIdTokenCleanupService.attemptRowRevocation",
                            "integration.oneid.service.OneIdTokenCleanupService.recordFailureOutcome",
                            "integration.oneid.service.OneIdTokenCleanupService.revokeGrantTokensNow")),
            Map.entry("Stores one row in a transaction of its DAO, before or after the mail service is asked; no transaction may be open meanwhile",
                    List.of("managers.EmailManager.prepareEmailForOutbox", "managers.EmailManager.updateEmailStatus")),
            Map.entry("Holds the row of the maintenance on a connection of its own around all transactions of an import",
                    List.of("demographic.cdsimport.service.CdsImportMaintenanceService.acquire",
                            "demographic.cdsimport.service.CdsImportMaintenanceService$Owner.finishMaintenance")),
            Map.entry("Each Teleplan broker reply is logged in its own REQUIRES_NEW transaction by TeleplanResponseLogDao.persistInOwnTransaction; no transaction may stay open across outbound HTTP calls, and confirmed password or sequence changes persist afterwards via transactional TeleplanAccountService",
                    List.of("billings.ca.bc.pageUtil.ManageTeleplanController.askForEligibility",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.changePassword",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.download",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.fetchRemittance",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.fetchSequenceNumber",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.logOn",
                            "billings.ca.bc.pageUtil.ManageTeleplanController.logOnToChangePassword",
                            "billings.ca.bc.pageUtil.TeleplanSendController.loginAndUpload")),
            Map.entry("Both prepareBatch and the returned recordBatch lambda execute inside TeleplanBatchPublisher.publish's REQUIRES_NEW TransactionTemplate, which cannot be traced through the Batch record",
                    List.of("billings.ca.bc.pageUtil.TeleplanFileController.prepareBatch")),
            Map.entry("Runs a single conditional JPQL UPDATE in SecurityDaoImpl.upgradePasswordHashIfUnchanged (Propagation.REQUIRES_NEW), isolating it from caller persistence contexts",
                    List.of("managers.SecurityManager.upgradeSavePasswordHash")),
            Map.entry("ClinicFacilityFallback.getDefaultFacilityId executes in its own REQUIRES_NEW TransactionTemplate resolved via SpringUtils and caches verified positive IDs",
                    List.of("demographic.cdsimport.assembler.CdsImportViewModelAssembler.assemble",
                            "demographic.cdsimport.service.CdsImportService.controlActor")),
            Map.entry("OneIdConsumedTokenJtiDaoImpl.tryRecordConsumed is REQUIRES_NEW so replay-guard inserts commit independently without poisoning an enclosing transaction",
                    List.of("integration.oneid.protocol.OneIdTokenValidator.validateTokenPair")),
            Map.entry("NativeLocalAuthBridge.verifyTotpWithReplayGuard delegates to SecurityDaoImpl.recordMfaAttempt and recordMfaAttemptBeforeForcedReset (REQUIRES_NEW with PESSIMISTIC_WRITE)",
                    List.of("integration.oneid.service.OneIdLinkProofService.check")),
            Map.entry("FileUploadCheck.storeIfNew and storeSavedFileIfNew run the duplicate check, checksum insert, and store callback in one REQUIRES_NEW READ_COMMITTED TransactionTemplate via LabMeasurementFilingService.executeWithFiling under a per-content lock stripe",
                    List.of("lab.service.CmlLabImportService.store",
                            "lab.service.LabFileImportService.importFile",
                            "lab.service.ManualLabEntryService.store",
                            "lab.service.PathNetLabImportService$Batch.store",
                            "lab.service.SignedLabImportService.store")));

    /** Methods whose work consists of several transactions on purpose, by the reason. A package ends with a dot. */
    private static final Map<String, List<String>> IN_STEPS = Map.ofEntries(
            Map.entry("Others have to see that a batch is taken before it is sent to Teleplan",
                    List.of("billings.ca.bc.service.TeleplanBatchSendService.sendOnce")),
            Map.entry("The claims of each provider are one transaction, so that a failure does not take back what is billed for the others",
                    List.of("billings.ca.on.service.OhipReportGenerationService.generateReport")),
            Map.entry("The bills of the list belong to different patients. One that cannot be saved stays on the list and is named, and the others are saved",
                    List.of("billings.ca.bc.quickbilling.QuickBillingService.save")),
            Map.entry("An import commits each patient, an export each part. Both run for hours and continue where they were interrupted",
                    List.of("demographic.cdsexport.", "demographic.cdsimport.")),
            Map.entry("The note that a save has begun stays when the save fails. The prescriptions themselves are saved in one transaction",
                    List.of("prescript.pageUtil.RxStashSaveService.persistStash")),
            Map.entry("Another system is asked between two steps. No transaction may wait for it, and the record of what was asked"
                    + " stays, whatever the answer is",
                    List.of("managers.EmailManager.sendEmail",
                            "integration.cms.service.ContextManagementService.closeOpenPatient",
                            "integration.cms.service.ContextManagementService.closePatientOfAnotherModule",
                            "integration.cms.service.ContextManagementService.consentTargetChange",
                            "integration.cms.service.ContextManagementService.establishUserContext",
                            "integration.cms.service.ContextManagementService.patientClose",
                            "integration.cms.service.ContextManagementService.patientOpen",
                            "integration.cms.service.ContextManagementService.switchPatient",
                            "integration.dhdr.service.DhdrConsentOverrideService.continueContext",
                            "integration.dhdr.service.DhdrConsentOverrideService.decide",
                            "integration.dhdr.service.DhdrConsentOverrideService.recordOutcome",
                            "integration.dhdr.service.DhdrSearchService.search",
                            "integration.launch.service.ContextualLaunchService.prepareLaunch",
                            "integration.olis.consent.OlisConsentOverrideCoordinator.closeEarlierPatient",
                            "integration.olis.consent.OlisConsentOverrideCoordinator.initiateFhirPcoiOverride",
                            "integration.olis.fhir.OlisFhirQueryClient.executeQuery",
                            "integration.olis.service.OlisQueryGateway.executeFhirPatientQuery",
                            "integration.olis.service.OlisQueryGateway.executeHl7ClinicianQuery",
                            "integration.olis.service.OlisQueryGateway.executeSystemPollQuery",
                            "integration.olis.service.OlisQueryGateway.withdrawHl7Override",
                            "integration.olis.web.OlisConsentDecisionService.record",
                            "integration.olis.web.OlisPatientSearchService.searchOverHl7",
                            "integration.olis.web.OlisPcoiSessionService.end",
                            "integration.olis.web.OlisPcoiSessionService.open",
                            "integration.oneid.gateway.OneAccessGatewayClient.execute",
                            "integration.oneid.service.OneIdAuthorizationFlowService.handleCallback",
                            "integration.oneid.service.OneIdAuthorizationFlowService.handleFormPostContinuation",
                            "integration.oneid.service.OneIdLogoutService.disconnect",
                            "integration.oneid.service.OneIdLogoutService.handleBackchannelLogout",
                            "integration.oneid.service.OneIdLogoutService.handleFullCarlosLogout",
                            "integration.oneid.service.OneIdTokenCleanupService.revokeGrantTokensNow")),
            Map.entry("Each report is taken over by itself, so that a bad one does not hold up the others",
                    List.of("integration.hrm.service.HrmSftpPollingOrchestrator.fetchReports",
                            "integration.hrm.service.HrmSftpPollingOrchestrator.retrySkippedFiles",
                            "integration.hrm.service.HrmSftpPollingOrchestrator.triggerManualPoll",
                            "integration.olis.ingest.OlisInboxIngestionService.ingestResponsePage",
                            "integration.olis.service.OlisPollingOrchestrator.runManualPoll",
                            "integration.olis.web.OlisResultImportService.store")),
            Map.entry("Each provider's booking in a group add is its own transaction, so a failure in one row leaves the earlier bookings stored",
                    List.of("appointment.service.AppointmentGroupService.add")),
            Map.entry("Each ticked message is updated in its own transaction, so a failure in one leaves the others updated and is counted as unchanged",
                    List.of("managers.MessagingManagerImpl.setStatusOfMessages")),
            Map.entry("Notifies SMART and ONE ID for each affected provider after commit; one failed revocation must not stop the others",
                    List.of("admin.service.PrivilegeChangeNotificationService.privilegesChanged",
                            "admin.service.PrivilegeChangeNotificationService.providerChanged")),
            Map.entry("Each ticked tickler is updated in its own transaction, so one failure leaves the others updated and reports how many failed",
                    List.of("tickler.service.TicklerStatusService.setStatus")),
            Map.entry("Measurements commit before the best-effort chart note so a note failure never discards recorded readings",
                    List.of("encounter.oscarMeasurements.healthtracker.HealthTrackerSubmissionService.submit")),
            Map.entry("The flowsheet toggle or upload commits before reloading definitions and compiling rules outside the transaction",
                    List.of("encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.disableFlowsheet",
                            "encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.enableFlowsheet",
                            "encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.saveUpload")),
            Map.entry("Batch measurement import retries each flowsheet in its own transaction when a combined batch fails, so one bad definition cannot discard healthy flowsheets",
                    List.of("encounter.oscarMeasurements.service.MeasurementTypeImportService.importMeasurementsIsolatingFailures")),
            Map.entry("Chart flowsheet lookup cascades patient, provider, then clinic scope and imports the winning definition in its own transaction so a failing override falls through to the next scope",
                    List.of("encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig.getFlowSheet")),
            Map.entry("Commits the new custom flowsheet row in its own transaction before loading its indicators, compiling rules, and registering it in memory under the naming lock",
                    List.of("commn.service.FlowsheetCreationService.create")),
            Map.entry("ProviderRecordPersister.update commits the full provider record change in one transaction before post-commit audit logging and PrivilegeChangeNotificationService.providerChanged notifications",
                    List.of("admin.service.ProviderRecordService.update")),
            Map.entry("Each BG remittance claim runs in its own TransactionTemplate so a claim missing its invoice is skipped without rolling back the others",
                    List.of("billings.ca.bc.service.BgClaimSettlementService.settleAll")),
            Map.entry("Declared NOT_SUPPORTED and retries disk-name allocation up to 3 times, each attempt in a REQUIRES_NEW TransactionTemplate so duplicate-key collisions roll back cleanly before advancing",
                    List.of("billings.ca.on.service.BillingDiskCreationService.createNewGrpDiskName",
                            "billings.ca.on.service.BillingDiskCreationService.createNewSoloDiskName")),
            Map.entry("Coordinates per-disk REQUIRES_NEW allocation, file I/O with backup/retirement on failure, and separate finalization transactions under BillingOutputLock so DB locks are never held across file I/O",
                    List.of("billings.ca.on.service.BillingOnDiskService.generateNewDisk",
                            "billings.ca.on.service.BillingOnDiskService.regenerateDisk")),
            Map.entry("Writes the file first, commits metadata via UploadedDocumentPersister.store (deleting the orphan file on failure), then routes via UploadedDocumentPersister.route separately so a routing failure keeps the stored document instead of inviting a duplicate upload",
                    List.of("documentManager.upload.DocumentUploadService.storeUpload")),
            Map.entry("Acquires and commits the note lock under its per-patient stripe lock before writing a legacy note's initial history and link in a separate transaction",
                    List.of("casemgmt.web.EncounterDraftService.takeLockOnFirstEdit")),
            Map.entry("Resumes any pending post-rotation session lock handoff (REQUIRES_NEW) before checking and renewing the owned lock row in its own transaction",
                    List.of("casemgmt.web.EncounterDraftService.ownedNoteLock")),
            Map.entry("Runs takeLockOnFirstEdit and then ownedNoteLock so first-edit lock acquisition, legacy history initialization, session handoff, and lease renewal remain distinct steps",
                    List.of("casemgmt.web.EncounterDraftService.editingNoteLock")),
            Map.entry("Resolves, renews, or acquires the editing lock via editingNoteLock before returning the draft-storage lambda that callers execute inside their own transaction",
                    List.of("casemgmt.web.EncounterDraftService.authorizedDraftWriter")),
            Map.entry("FileUploadCheck commits the checksum and parsed report rows in one REQUIRES_NEW READ_COMMITTED transaction via LabMeasurementFilingService.executeWithFiling, then dispatches queued measurement-filing callbacks in separate post-commit transactions so a measurement failure cannot undo the uploaded report",
                    List.of("lab.service.CmlLabImportService.receive",
                            "lab.service.LabFileImportService.importFile",
                            "lab.service.ManualLabEntryService.submit",
                            "lab.service.PathNetLabImportService.receive",
                            "lab.service.SignedLabImportService.receive")),
            Map.entry("Each matching macro acknowledges the report and creates its tickler in separate transactions so each committed step can audit independently without a later failure undoing an earlier commit",
                    List.of("lab.service.LabMacroService.run")),
            Map.entry("Files each selected report, document, or hospital report in its own READ_COMMITTED transaction (REQUIRES_NEW for DOC and HRM) so a later failure preserves earlier committed items and reports accepted=true in FilingFailure",
                    List.of("lab.service.CommonLabResultWriteService.fileLabs")));

    private static CompiledClasses classes;
    private static WriteBoundaries examples;

    @BeforeAll
    static void readClasses() {
        classes = new CompiledClasses(ControllerWritesUnitTest.class);
        examples = new WriteBoundaries(classes, Stream.of(NoteDaoImpl.class, NoteLoader.class, NoteService.class, OneNoteService.class, NoteTemplateService.class,
                        NoteSteps.class).map(CompiledClasses::name).collect(Collectors.toSet())::contains,
                Stream.of(WritingController.class, InheritingController.class, HelpedController.class, ServedController.class, SteppingController.class,
                        LoggingController.class).map(CompiledClasses::name).toList());
    }

    @AfterAll
    static void clearClasses() {
        classes = null;
        examples = null;
    }

    @Test
    @DisplayName("should find no write outside a service beyond the recorded ones")
    void shouldFindNothingNew_inTheApplication() throws IOException {
        List<String> controllers = PageControllers.all().stream().map(CompiledClasses::name).toList();
        Set<String> beans = ApplicationBeans.read(ControllerWritesUnitTest.class).types().stream().map(CompiledClasses::name).collect(Collectors.toSet());
        assertThat(beans).hasSizeGreaterThan(1_000);
        WriteBoundaries application = new WriteBoundaries(classes, beans::contains, controllers);
        assertThat(application.writes().all()).as("What controllers can reach").hasSizeGreaterThan(60_000);

        Set<String> found = new TreeSet<>();
        without(COVERED_OTHERWISE, application.withoutTransaction()).forEach(line -> found.add("no transaction: " + line));
        without(IN_STEPS, application.inSeveralTransactions()).forEach(line -> found.add("several transactions: " + line));
        application.pastTheProxy().forEach(line -> found.add("no proxy: " + line));
        LIST.compare(found);
    }

    private static Set<String> without(Map<String, List<String>> exceptions, Set<String> lines) {
        List<String> named = exceptions.values().stream().flatMap(List::stream).toList();
        assertThat(named).as("Exceptions that are still needed").allMatch(one -> lines.stream().anyMatch(line -> isNamed(one, line)));
        return lines.stream().filter(line -> named.stream().noneMatch(one -> isNamed(one, line))).collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean isNamed(String exception, String line) {
        return exception.endsWith(".") ? line.startsWith(exception) : (line + " ").startsWith(exception + " ");
    }

    @Test
    @DisplayName("should name each way of storing something that a controller uses itself")
    void shouldNameWrites_ofControllerItself() {
        assertThat(linesOf(WritingController.class)).containsExactlyInAnyOrder(
                "throughDao NoteDao.read",
                "throughEntityManager EntityManager.persist",
                "throughSession Session.merge",
                "throughQuery Query.executeUpdate",
                "throughMutationQuery MutationQuery.executeUpdate",
                "throughJdbc Statement.execute",
                "throughJdbcWithSetting Statement.execute",
                "throughJdbcTemplate JdbcTemplate.execute",
                "throughJdbcTemplate JdbcTemplate.update",
                "throughSimpleInsert SimpleJdbcInsert.execute",
                "throughSqlUpdate SqlUpdate.update",
                "throughStoredProcedure StoredProcedureQuery.execute",
                "hidden NoteDao.read",
                "inLambda NoteDao.read",
                "inOwnTransaction NoteDao.read");
    }

    @Test
    @DisplayName("should not take a log message for a setting of the connection")
    void shouldNameWrites_besideLogMessages() {
        assertThat(linesOf(LoggingController.class)).containsExactlyInAnyOrder(
                "throughStoredProcedure StoredProcedureQuery.execute",
                "throughSimpleInsert SimpleJdbcInsert.execute",
                "throughSimpleCall SimpleJdbcCall.execute");
    }

    @Test
    @DisplayName("should look at handlers that a controller inherits")
    void shouldNameWrites_ofInheritedHandlers() {
        assertThat(linesOf(NoteHandlers.class)).containsExactly("inherited NoteDao.read");
    }

    @Test
    @DisplayName("should count what a helper stores for the one that calls it")
    void shouldNameHelpers_thatNoBeanCovers() {
        assertThat(linesOf(HelpedController.class)).containsExactlyInAnyOrder(
                "throughObject NoteText.keep",
                "throughStaticMethod NoteText.keepAll",
                "throughAnotherHelper NoteTexts.keepBoth");
        assertThat(linesOf(NoteLoader.class)).containsExactly("first NoteDao.read");
    }

    @Test
    @DisplayName("should accept what a transactional service stores")
    void shouldAcceptWrites_ofTransactionalServices() {
        assertThat(linesOf(ServedController.class)).isEmpty();
        assertThat(linesOf(NoteService.class)).containsExactlyInAnyOrder("unprotected NoteDao.read", "onlyLooking NoteDao.read");
        assertThat(linesOf(NoteTemplateService.class)).isEmpty();
    }

    @Test
    @DisplayName("should name services that store in several transactions")
    void shouldNameServices_thatStoreInSteps() {
        assertThat(cut(NoteTemplateService.class, examples.inSeveralTransactions())).isEmpty();
        assertThat(cut(NoteSteps.class, examples.inSeveralTransactions())).containsExactlyInAnyOrder("two", "each", "eachOfStream", "again", "toItself");
    }

    @Test
    @DisplayName("should name calls that go past the proxy of a service")
    void shouldNameCalls_thatMissTheProxy() {
        assertThat(cut(NoteSteps.class, examples.pastTheProxy())).containsExactly("toItself NoteSteps.together");
        assertThat(cut(NoteService.class, examples.pastTheProxy())).containsExactly("separate NoteService.alone");
        assertThat(cut(SteppingController.class, examples.pastTheProxy())).containsExactly("madeHere OneNoteService.keep");
    }

    private static Set<String> linesOf(Class<?> type) {
        return cut(type, examples.withoutTransaction());
    }

    private static Set<String> cut(Class<?> type, Set<String> lines) {
        String start = "app.mvc." + type.getSimpleName() + ".";
        return lines.stream().map(line -> line.replace(ControllerWritesUnitTest.class.getSimpleName() + "$", "")).filter(line -> line.startsWith(start))
                .map(line -> line.substring(start.length())).collect(Collectors.toCollection(TreeSet::new));
    }

    /** The names say the opposite of what the methods do. */
    private interface NoteDao {
        void read(String note);

        List<String> save();
    }

    private record NoteDaoImpl(EntityManager entities) implements NoteDao {
        @Override
        public void read(String note) {
            entities.createQuery("update Note n set n.text = ?1").setParameter(1, note).executeUpdate();
        }

        @Override
        public List<String> save() {
            return entities.createQuery("select n.text from Note n", String.class).getResultList();
        }
    }

    private static class WritingController {
        private NoteDao notes;
        private EntityManager entities;
        private Session session;
        private Connection connection;
        private JdbcTemplate jdbc;
        private TransactionTemplate transaction;

        void throughDao() {
            notes.read("FAKE");
        }

        void throughEntityManager() {
            entities.persist("FAKE");
        }

        void throughSession() {
            session.merge("FAKE");
        }

        void throughQuery() {
            entities.createNativeQuery("delete from note").executeUpdate();
        }

        void throughMutationQuery() {
            session.createMutationQuery("delete from Note").executeUpdate();
        }

        void throughJdbc() throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute("delete from note");
            }
        }

        void throughJdbcWithSetting() throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET SESSION max_statement_time = 5");
                statement.execute("SET STATEMENT sql_mode = '' FOR INSERT INTO note VALUES ('FAKE')");
            }
        }

        void throughJdbcTemplate() {
            jdbc.update("delete from note");
            jdbc.execute("truncate table note");
        }

        void throughSimpleInsert(SimpleJdbcInsert insert) {
            insert.execute(Map.of("text", "FAKE"));
        }

        void throughSqlUpdate(SqlUpdate update) {
            update.update("FAKE");
        }

        void throughStoredProcedure() {
            entities.createStoredProcedureQuery("clean_notes").execute();
        }

        void throughPrivateMethod() {
            hidden();
        }

        private void hidden() {
            notes.read("FAKE");
        }

        void inLambda(Collection<String> texts) {
            texts.forEach(text -> notes.read(text));
        }

        void inOwnTransaction() {
            transaction.executeWithoutResult(status -> notes.read("FAKE"));
        }

        List<String> onlyReading() throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET SESSION max_statement_time = 5");
            }
            return notes.save();
        }

        void onlyLocking() {
            jdbc.execute("LOCK TABLES note READ");
        }
    }

    /** What it logs begins like a setting of the connection. */
    private static class LoggingController {
        private Logger log;
        private EntityManager entities;

        void throughStoredProcedure() {
            entities.createStoredProcedureQuery("clean_notes").execute();
            log.info("Set of FAKE notes is clean");
        }

        void throughSimpleInsert(SimpleJdbcInsert insert) {
            insert.execute(Map.of("text", "FAKE"));
            log.info("Lock on the FAKE note is kept");
        }

        void throughSimpleCall(SimpleJdbcCall call) {
            call.execute(Map.of("text", "FAKE"));
            log.info("Unlock the FAKE note");
        }
    }

    private abstract static class NoteHandlers {
        private NoteDao notes;

        void inherited() {
            notes.read("FAKE");
        }

        void replaced() {
            notes.read("FAKE");
        }
    }

    private static class InheritingController extends NoteHandlers {
        @Override
        void replaced() {
            // Stores nothing.
        }
    }

    private static class NoteText {
        private final NoteDao notes;

        NoteText(NoteDao notes) {
            this.notes = notes;
        }

        void keep() {
            notes.read("FAKE");
        }

        static void keepAll(NoteDao notes) {
            notes.read("FAKE");
        }
    }

    private static class NoteTexts {
        void keepBoth(NoteDao notes) {
            new NoteText(notes).keep();
        }
    }

    /** A bean of the web layer that does more than it says. */
    private static class NoteLoader {
        private NoteDao notes;

        public String first() {
            notes.read("FAKE");
            return notes.save().getFirst();
        }
    }

    private static class HelpedController {
        private NoteDao notes;
        private NoteLoader loader;

        void throughObject() {
            new NoteText(notes).keep();
        }

        void throughStaticMethod() {
            NoteText.keepAll(notes);
        }

        void throughAnotherHelper() {
            new NoteTexts().keepBoth(notes);
        }

        String throughBean() {
            return loader.first();
        }
    }

    private static class NoteService {
        private NoteDao notes;

        @Transactional
        public void two() {
            notes.read("FAKE one");
            write();
        }

        private void write() {
            new NoteText(notes).keep();
        }

        public void unprotected() {
            notes.read("FAKE");
        }

        @Transactional(readOnly = true)
        public void onlyLooking() {
            notes.read("FAKE");
        }

        @Transactional
        public void separate() {
            joined();
            alone();
        }

        @Transactional
        public void joined() {
            notes.read("FAKE");
        }

        @Transactional(propagation = Propagation.REQUIRES_NEW)
        public void alone() {
            notes.read("FAKE");
        }
    }

    @Transactional
    private static class OneNoteService {
        private NoteDao notes;

        public void keep() {
            notes.read("FAKE");
        }
    }

    private static class NoteTemplateService {
        private NoteDao notes;
        private TransactionTemplate transaction;

        public void direct() {
            transaction.executeWithoutResult(status -> notes.read("FAKE"));
        }

        public String handedOn() {
            return together(status -> {
                notes.read("FAKE");
                return "FAKE";
            });
        }

        private String together(Function<TransactionStatus, String> work) {
            return transaction.execute(work::apply);
        }

        public String onceMore() {
            try {
                return transaction.execute(status -> {
                    notes.read("FAKE");
                    return "FAKE";
                });
            } catch (IllegalStateException _) {
                return transaction.execute(status -> {
                    notes.read("FAKE");
                    return "FAKE";
                });
            }
        }

        public void withClass() {
            transaction.execute(new TransactionCallback<String>() {
                @Override
                public String doInTransaction(TransactionStatus status) {
                    notes.read("FAKE");
                    return null;
                }
            });
        }
    }

    private static class ServedController {
        private NoteService service;
        private OneNoteService one;
        private NoteTemplateService templates;

        void save(boolean first) {
            if (first) {
                service.two();
                service.separate();
            } else {
                service.unprotected();
                service.onlyLooking();
                service.joined();
                one.keep();
            }
            templates.direct();
            templates.handedOn();
            templates.withClass();
            templates.onceMore();
        }
    }

    private static class NoteSteps {
        private OneNoteService notes;

        public void two() {
            notes.keep();
            notes.keep();
        }

        public void each(List<String> texts) {
            for (String _ : texts) {
                notes.keep();
            }
        }

        public void eachOfStream(List<String> texts) {
            texts.stream().filter(String::isBlank).forEach(text -> notes.keep());
        }

        public void again() {
            try {
                notes.keep();
                notes.notify();
            } catch (IllegalStateException _) {
                notes.keep();
            }
        }

        public void either(boolean first) {
            if (first) {
                notes.keep();
            } else {
                notes.keep();
            }
        }

        public void instead() {
            try {
                notes.keep();
            } catch (IllegalStateException _) {
                notes.keep();
            }
        }

        public void toItself() {
            together();
        }

        @Transactional
        public void together() {
            notes.keep();
            notes.keep();
        }
    }

    private static class SteppingController {
        private NoteSteps steps;

        void all(List<String> texts) {
            steps.two();
            steps.each(texts);
            steps.eachOfStream(texts);
            steps.again();
            steps.either(texts.isEmpty());
            steps.instead();
            steps.toItself();
            steps.together();
        }

        void madeHere() {
            new OneNoteService().keep();
        }
    }
}
