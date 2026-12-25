/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.FaxClientLogDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.FaxJobDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.fax.core.FaxRecipient;
import io.github.carlos_emr.carlos.fax.dto.FaxJobParams;
import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Real-transaction integration coverage for {@link FaxManagerImpl#createAndSaveFaxJob}: the
 * per-recipient {@code faxJobDao.persist} loop must commit atomically, so a mid-batch persist
 * failure rolls back recipients 1..N-1 instead of leaving orphaned WAITING rows that
 * {@code FaxSender} could transmit while the user only sees an error page.
 *
 * <p>The test method suspends the surrounding {@code CarlosTestBase} test transaction
 * ({@code Propagation.NOT_SUPPORTED}) so the manager's own {@code REQUIRED} transaction genuinely
 * commits or rolls back — inside a joined transaction, "manager rolled back" and "test rolled
 * back" are indistinguishable. Seeding and cleanup therefore run in their own committed
 * transactions via {@link TransactionTemplate}.</p>
 *
 * <p>Filesystem side effects (the temp-to-document promotion) are deliberately OUTSIDE the
 * transaction (see the manager's Javadoc); this test asserts database rows only.</p>
 */
@DisplayName("FaxManagerImpl transactional integration tests")
@Tag("integration")
@Tag("manager")
class FaxManagerImplTransactionIntegrationTest extends CarlosTestBase {

    private static final String SENDER_FAX_LINE = "5559990001";
    private static final int LOGGED_RECORD = 987_654;

    @Autowired
    private FaxManager faxManager;
    @Autowired
    private FaxJobDao faxJobDao;
    @Autowired
    private FaxConfigDao faxConfigDao;
    @Autowired
    private ClinicDAO clinicDAO;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transactionTemplate;
    private String originalDocumentDir;
    private Path documentDir;
    private Path tempWorkspace;
    private Integer seededConfigId;
    private Integer seededClinicId;
    private Integer seededFaxId;
    @Autowired
    private FaxClientLogDao faxClientLogDao;
    @Autowired
    private javax.sql.DataSource dataSource;

    @BeforeEach
    void setUpFixtures() throws IOException {
        transactionTemplate = new TransactionTemplate(transactionManager);

        // Promotion target: point DOCUMENT_DIR at a scratch directory so the real
        // copyFileToOscarDocuments succeeds; restored in tearDown (CarlosProperties is a
        // JVM-wide singleton shared with other tests in this fork).
        documentDir = Files.createTempDirectory("fax-tx-test-docdir-");
        originalDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir.toString());

        // Source PDF must live under the CARLOS-owned temp root for validateFilePath, and must be
        // a real PDF because createFaxJob counts its pages with PDFBox after promotion.
        tempWorkspace = Files.createTempDirectory(
                Files.createDirectories(Paths.get(System.getProperty("java.io.tmpdir"), "carlos-temp")),
                "tempPDF-tx-test-");
    }

    @AfterEach
    void tearDownFixtures() throws IOException {
        transactionTemplate.executeWithoutResult(status -> {
            // The manager's rollback removes the FaxJob rows; the committed seed rows are ours.
            faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE).forEach(faxJobDao::remove);
            faxClientLogDao.findClientLogbyRequestId(LOGGED_RECORD)
                    .forEach(log -> faxClientLogDao.remove((Object) log.getId()));
            if (seededFaxId != null) faxJobDao.remove((Object) seededFaxId);
            if (seededConfigId != null) {
                faxConfigDao.remove((Object) seededConfigId);
            }
            if (seededClinicId != null) {
                clinicDAO.remove((Object) seededClinicId);
            }
        });

        if (originalDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", originalDocumentDir);
        }
        deleteRecursively(documentDir);
        deleteRecursively(tempWorkspace);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should roll back every recipient row when a mid-batch persist fails")
    void shouldRollBackAllRecipients_whenMidBatchPersistFails() throws IOException {
        transactionTemplate.executeWithoutResult(status -> {
            FaxConfig config = new FaxConfig();
            config.setProviderType(FaxConfig.ProviderType.SRFAX);
            config.setFaxNumber(SENDER_FAX_LINE);
            config.setFaxUser("tx-test-user");
            config.setActive(true);
            faxConfigDao.persist(config);
            seededConfigId = config.getId();

            Clinic clinic = new Clinic();
            clinic.setClinicName("Tx Test Clinic");
            clinic.setClinicAddress("1 Test Way");
            clinicDAO.persist(clinic);
            seededClinicId = clinic.getId();
        });

        Path sourcePdf = tempWorkspace.resolve("tx-test-fax.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(sourcePdf.toFile());
        }

        Map<String, Object> faxJobMap = new HashMap<>();
        faxJobMap.put("faxFilePath", sourcePdf.toString());
        faxJobMap.put("recipient", "Primary Recipient");
        faxJobMap.put("recipientFaxNumber", "4165550100");
        faxJobMap.put("senderFaxNumber", SENDER_FAX_LINE);
        faxJobMap.put("demographicNo", 1);
        faxJobMap.put("coverpage", "false");
        // Keep every number provider-valid so the batch reaches persistence. The final
        // recipient's name exceeds VARCHAR(255), injecting a failure AFTER earlier rows
        // persist; an overlong fax number now correctly fails before any file publication.
        faxJobMap.put("copyToRecipients", new String[] {
                "\"name\":\"Valid Copy\",\"fax\":\"4165550101\"",
                "\"name\":\"" + "Overflow Copy ".repeat(30) + "\",\"fax\":\"4165550102\""});

        assertThatThrownBy(() -> faxManager.createAndSaveFaxJob(loggedInProvider(), faxJobMap))
                .isInstanceOf(RuntimeException.class);

        // The manager's own REQUIRED transaction rolled back: neither the primary job nor the
        // valid copy-to recipient may survive as a WAITING row FaxSender would transmit.
        assertThat(faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE))
                .as("no WAITING FaxJob rows may survive the rolled-back batch")
                .isEmpty();
    }

    private void seedFailedInternationalFax() {
        transactionTemplate.executeWithoutResult(status -> {
            FaxConfig config = new FaxConfig();
            config.setProviderType(FaxConfig.ProviderType.SRFAX);
            config.setFaxNumber(SENDER_FAX_LINE);
            config.setFaxUser("tx-test-user");
            config.setProviderType(FaxConfig.ProviderType.SRFAX);
            config.setActive(true);
            faxConfigDao.persist(config);
            seededConfigId = config.getId();
            FaxJob source = new FaxJob();
            source.setFax_line(SENDER_FAX_LINE);
            source.setDestination("+442079460100");
            source.setStatus(FaxJob.STATUS.ERROR);
            source.setDirection(FaxJob.Direction.OUT);
            source.setFile_name("resend-fixture.pdf");
            faxJobDao.persist(source);
            seededFaxId = source.getId();
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRecordVerificationOnlyOnce_withoutQueuingAnotherFax(boolean delivered) {
        seedFailedInternationalFax();
        transactionTemplate.executeWithoutResult(status ->
                faxJobDao.findForUpdate(seededFaxId).setStatus(FaxJob.STATUS.UNKNOWN));
        var actor = loggedInProvider();
        String id = seededFaxId.toString();
        assertThat(faxManager.resendFax(actor, id, null)).isFalse();
        assertThat(faxManager.verifyOutboundFax(actor, seededFaxId, delivered)).isTrue();
        assertThat(faxManager.verifyOutboundFax(actor, seededFaxId, !delivered)).isFalse();
        assertThat(faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE)).isEmpty();
        FaxJob verified = faxJobDao.find(seededFaxId);
        assertThat(verified.getStatus()).isEqualTo(delivered ? FaxJob.STATUS.COMPLETE : FaxJob.STATUS.ERROR);
        assertThat(verified.getStatusString()).contains("999998");
        if (!delivered) {
            assertThat(faxManager.resendFax(actor, id, null)).isTrue();
            assertThat(faxManager.resendFax(actor, id, null)).isFalse();
            var copy = faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE);
            assertThat(copy).hasSize(1);
            assertThat(faxJobDao.find(seededFaxId).getStatusString()).contains(copy.getFirst().getId().toString());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldQueueEachBaseOnce_forTypedPrimaryAndCopies() throws IOException {
        seedFailedInternationalFax();
        transactionTemplate.executeWithoutResult(status -> {
            Clinic clinic = new Clinic();
            clinic.setClinicName("Fixture Clinic");
            clinic.setClinicAddress("Test Street");
            clinicDAO.persist(clinic);
            seededClinicId = clinic.getId();
        });
        Path pdf = tempWorkspace.resolve("typed-recipients.pdf");
        try (PDDocument document = new PDDocument()) {
            document.addPage(new PDPage());
            document.save(pdf.toFile());
        }
        var params = FaxJobParams.builder().faxFilePath(pdf.toString()).senderFaxNumber(SENDER_FAX_LINE)
                .recipient("Primary").recipientFaxNumber(FaxDestination.readTyped("604=555-0101 x22"))
                .demographicNo(1).copyToRecipients(new FaxRecipient[] {
                        FaxRecipient.typed("Same fax", FaxDestination.readTyped("+1 604 555 0101 x33")),
                        FaxRecipient.typed("Copy", FaxDestination.readTyped("604.555.0102 x44"))
                }).build();
        faxManager.createAndSaveFaxJob(loggedInProvider(), params.toMap());
        assertThat(faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE)).extracting(FaxJob::getDestination)
                .containsExactlyInAnyOrder("16045550101", "16045550102");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should queue exactly one clone when two resend requests race")
    void shouldSerializeResends_whenRequestsRace() throws Exception {
        seedFailedInternationalFax();
        var ready = new java.util.concurrent.CyclicBarrier(2);
        var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Callable<Boolean> resend = () -> {
                ready.await(10, java.util.concurrent.TimeUnit.SECONDS);
                return faxManager.resendFax(loggedInProvider(), seededFaxId.toString(), "+44 20 7946 0100");
            };
            var first = workers.submit(resend);
            var second = workers.submit(resend);
            assertThat(java.util.List.of(first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(20, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
            assertThat(faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE)).singleElement()
                    .extracting(FaxJob::getDestination).isEqualTo("+442079460100");
            assertThat(faxJobDao.find(seededFaxId).getStatus()).isEqualTo(FaxJob.STATUS.RESENT);
        } finally {
            workers.shutdownNow();
            workers.awaitTermination(20, java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    private void seedLog(String type) {
        transactionTemplate.executeWithoutResult(status -> {
            FaxClientLog log = new FaxClientLog();
            log.setFaxId(seededFaxId);
            log.setProviderNo("111111");
            log.setRequestId(LOGGED_RECORD);
            log.setTransactionType(type);
            log.setStartTime(new java.util.Date(0));
            log.setEndTime(new java.util.Date(1000));
            log.setResult("ERROR");
            faxClientLogDao.persist(log);
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should log the resent copy under the type and record of the fax it repeats")
    void shouldLogResentCopy_withTypeAndRecordOfTheOriginal() {
        seedFailedInternationalFax();
        seedLog("DOCUMENT");

        assertThat(faxManager.resendFax(loggedInProvider(), seededFaxId.toString(), null)).isTrue();

        Integer copy = faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE).getFirst().getId();
        FaxClientLog copied = faxClientLogDao.findClientLogbyFaxId(copy);
        assertThat(copied).isNotNull();
        assertThat(copied.getTransactionType()).isEqualTo("DOCUMENT");
        assertThat(copied.getRequestId()).isEqualTo(LOGGED_RECORD);
        // Who sent it, when and with which result belong to the copy, not to the first attempt.
        assertThat(copied.getProviderNo()).isEqualTo("999998");
        assertThat(copied.getStartTime()).isAfter(new java.util.Date(1000));
        assertThat(copied.getEndTime()).isNull();
        assertThat(copied.getResult()).isNull();
        FaxClientLog original = faxClientLogDao.findClientLogbyFaxId(seededFaxId);
        assertThat(original.getProviderNo()).isEqualTo("111111");
        assertThat(original.getResult()).isEqualTo("ERROR");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should list a resent consultation fax, with its new number, in the consultation's fax history")
    void shouldListTheResentFax_inTheConsultationHistory() {
        seedFailedInternationalFax();
        seedLog("CONSULTATION");

        assertThat(faxManager.resendFax(loggedInProvider(), seededFaxId.toString(), "+44 20 7946 0101")).isTrue();

        assertThat(faxClientLogDao.findConsultationFaxRows(LOGGED_RECORD))
                .extracting(row -> row.status(), row -> row.destination())
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple(FaxJob.STATUS.WAITING, "+442079460101"),
                        org.assertj.core.groups.Tuple.tuple(FaxJob.STATUS.RESENT, "+442079460100"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should roll back the cloned fax and its log when recording the source resend state fails")
    void shouldRollbackResendClone_whenSourceUpdateFails() {
        seedFailedInternationalFax();
        seedLog("DOCUMENT");
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        // Test-only H2 constraint injects a failure on the second write, not input validation.
        jdbc.execute("ALTER TABLE faxes ADD CONSTRAINT test_resend_source_failure CHECK(status <> 'RESENT')");
        try {
            assertThatThrownBy(() -> faxManager.resendFax(loggedInProvider(), seededFaxId.toString(), null))
                    .isInstanceOf(RuntimeException.class);
            assertThat(faxJobDao.getReadyToSendFaxes(SENDER_FAX_LINE)).isEmpty();
            assertThat(faxJobDao.find(seededFaxId).getStatus()).isEqualTo(FaxJob.STATUS.ERROR);
            assertThat(faxClientLogDao.findClientLogbyRequestId(LOGGED_RECORD)).hasSize(1);
        } finally {
            jdbc.execute("ALTER TABLE faxes DROP CONSTRAINT test_resend_source_failure");
        }
    }

    private static LoggedInInfo loggedInProvider() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        Security security = new Security();
        security.setProviderNo("999998");
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(security);
        return loggedInInfo;
    }

    private static void deleteRecursively(Path root) throws IOException {
        if (root == null || !Files.exists(root)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    // best-effort test cleanup
                }
            });
        }
    }
}
