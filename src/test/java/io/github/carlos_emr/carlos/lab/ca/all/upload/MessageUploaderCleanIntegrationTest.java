/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.HibernateSessionAssertions;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.nio.charset.StandardCharsets;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.UnexpectedRollbackException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link MessageUploader#clean(int)} against real Hibernate sessions and real Spring transactions (#4436).
 *
 * <p>Lab handlers call {@code clean} from their {@code catch} blocks, inside the transaction that
 * {@code FileUploadCheck.storeIfNew} opened. When the failure was a rejected insert, Hibernate has
 * already marked that transaction rollback-only and left the failed entity half-registered in the
 * session, so the first query {@code clean} ran threw {@code AssertionFailure} (HHH000099). That
 * exception left the handler before it logged the original cause, so the ERROR log named a Hibernate
 * assertion instead of the database error.</p>
 *
 * @since 2026-10-08
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MessageUploaderCleanIntegrationTest extends CarlosTestBase {
    private static final int CHECKSUM = 9843600;
    private static final String SYNTHETIC_MESSAGE = "U1lOVEhFVElD";
    // clean() copies each removed row into the recycle bin; these find this test's copies by content.
    private static final String SYNTHETIC_LAST_NAME = "Synth4436";

    @Autowired private PlatformTransactionManager transactions;
    @Autowired private Hl7TextMessageDao messages;
    @Autowired private Hl7TextInfoDao infos;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    private final java.util.Set<Integer> checksums = new java.util.HashSet<>();
    private TransactionTemplate tx;

    @BeforeEach
    void setUp() throws Exception {
        // Same shape as FileUploadCheck.storeIfNew: an independent READ_COMMITTED transaction.
        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        purge();
    }

    @AfterEach
    void tearDown() throws Exception {
        purge();
    }

    private MessageUploader uploader() {
        return uploader(
                applicationContext.getBean(FileUploadCheckDao.class),
                messages);
    }

    private MessageUploader uploader(FileUploadCheckDao fileUploadCheckDao, Hl7TextMessageDao hl7TextMessageDao) {
        return new MessageUploader(
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.RecycleBinDao.class),
                infos,
                hl7TextMessageDao,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                fileUploadCheckDao,
                applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.lab.service.MrpRoutingService.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                transactions,
                new io.github.carlos_emr.carlos.utility.OscarAuditLogger(
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class)));
    }

    private void purge() {
        tx.executeWithoutResult(status -> {
            // Provider routing takes a MySQL-only advisory-lock row that the H2 schema does not create.
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)").executeUpdate();
            if (!checksums.isEmpty()) {
                var labs = em.createQuery("select m.id from Hl7TextMessage m where m.fileUploadCheckId in :checksums", Integer.class)
                        .setParameter("checksums", checksums).getResultList();
                if (!labs.isEmpty()) {
                    em.createQuery("delete from ProviderLabRoutingModel p where p.labType = 'HL7' and p.labNo in :labs")
                            .setParameter("labs", labs).executeUpdate();
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:labs)")
                            .setParameter("labs", labs).executeUpdate();
                }
                em.createQuery("delete from Hl7TextMessage m where m.fileUploadCheckId in :checksums")
                        .setParameter("checksums", checksums).executeUpdate();
                em.createQuery("delete from FileUploadCheck f where f.id in :checksums")
                        .setParameter("checksums", checksums).executeUpdate();
            }
            em.createQuery("delete from Hl7TextInfo i where i.lastName = :name")
                    .setParameter("name", SYNTHETIC_LAST_NAME).executeUpdate();
            em.createQuery("delete from Hl7TextMessage m where m.fileUploadCheckId = :checksum")
                    .setParameter("checksum", CHECKSUM).executeUpdate();
            em.createQuery("delete from RecycleBin r where r.providerNo = '0' and "
                    + "((r.tableName = 'hl7TextMessage' and r.tableContent like :message) "
                    + "or (r.tableName = 'hl7TextInfo' and r.tableContent like :info))")
                    .setParameter("message", "%" + SYNTHETIC_MESSAGE + "%")
                    .setParameter("info", "%" + SYNTHETIC_LAST_NAME + "%").executeUpdate();
        });
    }

    private Hl7TextMessage persistMessage() {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setFileUploadCheckId(CHECKSUM);
        message.setType("CML");
        message.setServiceName("synthetic");
        message.setBase64EncodedeMessage(SYNTHETIC_MESSAGE);
        messages.persist(message);
        return message;
    }

    private Hl7TextInfo infoFor(Hl7TextMessage message, String sex) {
        Hl7TextInfo info = new Hl7TextInfo();
        info.setLabNumber(message.getId());
        info.setLastName(SYNTHETIC_LAST_NAME);
        info.setSex(sex);
        return info;
    }

    private long countMessages() {
        return tx.execute(status -> em.createQuery(
                "select count(m) from Hl7TextMessage m where m.fileUploadCheckId = :checksum", Long.class)
                .setParameter("checksum", CHECKSUM).getSingleResult());
    }

    // By the synthetic last name, not through the message: clean() deletes the message, and a count that
    // joins through it would read zero even when clean left the info row behind.
    private long countInfos() {
        return tx.execute(status -> em.createQuery(
                "select count(i) from Hl7TextInfo i where i.lastName = :name", Long.class)
                .setParameter("name", SYNTHETIC_LAST_NAME).getSingleResult());
    }

    private long countRecycled(String table, String marker) {
        return tx.execute(status -> em.createQuery(
                "select count(r) from RecycleBin r where r.tableName = :table and r.tableContent like :marker",
                Long.class).setParameter("table", table).setParameter("marker", "%" + marker + "%").getSingleResult());
    }

    private long countRecycledMessages() {
        return countRecycled("hl7TextMessage", SYNTHETIC_MESSAGE);
    }

    private long countRecycledInfos() {
        return countRecycled("hl7TextInfo", SYNTHETIC_LAST_NAME);
    }

    @Test
    void shouldReturnNormally_whenTransactionWasDoomedByRejectedInsert() {
        try (LogCapture hibernateCore = HibernateSessionAssertions.capture()) {
            tx.executeWithoutResult(status -> {
                Hl7TextMessage message = persistMessage();
                // A value longer than the column is rejected by the database like the trigger in the
                // lab-upload-rollback probe: IDENTITY ids make persist insert immediately, so it throws here.
                Hl7TextInfo oversized = infoFor(message, "x".repeat(400));
                assertThatThrownBy(() -> infos.persist(oversized))
                        .as("the insert the database rejects")
                        .isInstanceOf(RuntimeException.class);

                // What every handler's catch block does next.
                assertThatCode(() -> uploader().clean(CHECKSUM))
                        .as("clean must not throw out of a handler's catch block").doesNotThrowAnyException();
                assertThat(HibernateSessionAssertions.in(hibernateCore))
                        .as("clean must not run a query that makes Hibernate log HHH000099 at ERROR").isEmpty();

                // Control: the session really is unusable, and this capture does see Hibernate's assertion,
                // so the check above cannot pass because the capture listens on the wrong logger.
                TypedQuery<Long> count = em.createQuery("select count(m) from Hl7TextMessage m", Long.class);
                assertThatThrownBy(count::getSingleResult)
                        .as("a query in the failed session").isInstanceOf(RuntimeException.class);
                assertThat(HibernateSessionAssertions.in(hibernateCore))
                        .as("the capture records HHH000099 when a query does run in the failed session").isNotEmpty();

                status.setRollbackOnly();
            });
        }

        assertThat(countMessages()).as("the doomed transaction rolled back").isZero();
        assertThat(countRecycledMessages() + countRecycledInfos()).as("nothing was recycled by a skipped clean").isZero();
    }

    @Test
    void shouldSkipCleanup_whenManagerFailsEarlyOnRollbackOnlyTransaction() {
        // A transaction manager set to fail early completes a participant in a rollback-only transaction by
        // throwing UnexpectedRollbackException. clean joins the transaction as a participant to read its
        // state, so that exception must still read as "doomed" rather than "unknown, try the cleanup".
        AbstractPlatformTransactionManager manager =
                (AbstractPlatformTransactionManager) SpringUtils.getBean(PlatformTransactionManager.class);
        boolean failEarly = manager.isFailEarlyOnGlobalRollbackOnly();
        manager.setFailEarlyOnGlobalRollbackOnly(true);
        try (LogCapture hibernateCore = HibernateSessionAssertions.capture()) {
            tx.executeWithoutResult(status -> {
                Hl7TextMessage message = persistMessage();
                Hl7TextInfo oversized = infoFor(message, "x".repeat(400));
                assertThatThrownBy(() -> infos.persist(oversized))
                        .as("the insert the database rejects")
                        .isInstanceOf(RuntimeException.class);

                assertThatCode(() -> uploader().clean(CHECKSUM))
                        .as("clean must not throw out of a handler's catch block").doesNotThrowAnyException();
                assertThat(HibernateSessionAssertions.in(hibernateCore))
                        .as("clean must not query the failed session when the manager fails early").isEmpty();

                status.setRollbackOnly();
            });
        } finally {
            manager.setFailEarlyOnGlobalRollbackOnly(failEarly);
        }

        assertThat(countMessages()).as("the doomed transaction rolled back").isZero();
    }

    @Test
    void shouldMoveRowsToRecycleBin_whenTransactionIsStillHealthy() {
        // IHAPOIHandler reports per-message failures in its result string, returns it (non-null) and
        // relies on clean to undo what it stored before the surrounding transaction commits.
        tx.executeWithoutResult(status -> {
            Hl7TextMessage message = persistMessage();
            infos.persist(infoFor(message, "F"));

            uploader().clean(CHECKSUM);
        });

        assertThat(countMessages()).isZero();
        assertThat(countInfos()).isZero();
        assertThat(countRecycledMessages()).isEqualTo(1);
        assertThat(countRecycledInfos()).isEqualTo(1);
    }

    @Test
    void shouldRecycleCommittedRows_whenNoTransactionIsActive() {
        tx.executeWithoutResult(status -> infos.persist(infoFor(persistMessage(), "F")));
        assertThat(countMessages()).as("the rows are committed before clean runs").isEqualTo(1);

        uploader().clean(CHECKSUM);

        assertThat(countMessages()).isZero();
        assertThat(countInfos()).isZero();
        assertThat(countRecycledMessages()).isEqualTo(1);
        assertThat(countRecycledInfos()).isEqualTo(1);
    }

    @Test
    void shouldRollBackPartialCleanup_whenNoTransactionIsActiveAndCleanupFails() throws Exception {
        tx.executeWithoutResult(status -> infos.persist(infoFor(persistMessage(), "F")));
        assertThat(countMessages()).as("the rows are committed before clean runs").isEqualTo(1);

        // The last step of the cleanup fails, after the message and info rows have been recycled and removed.
        FileUploadCheckDao failing = mock(FileUploadCheckDao.class);
        when(failing.find(anyInt())).thenThrow(new IllegalStateException("synthetic late cleanup failure"));
        MessageUploader uploader = uploader(failing, messages);

        assertThatCode(() -> uploader.clean(CHECKSUM))
                .as("with no transaction to doom, the failure is logged and not thrown").doesNotThrowAnyException();

        // Without a caller transaction every DAO call commits on its own, so a cleanup that is not made
        // atomic would leave the rows removed and recycled even though it reported failure.
        assertThat(countMessages()).as("the message is still stored").isEqualTo(1);
        assertThat(countInfos()).as("the info row is still stored").isEqualTo(1);
        assertThat(countRecycledMessages() + countRecycledInfos()).as("nothing was recycled").isZero();
    }

    @Test
    void shouldDoomTransactionAndReturn_whenCleanupItselfFails() throws Exception {
        Hl7TextMessageDao failing = mock(Hl7TextMessageDao.class);
        when(failing.findByFileUploadCheckId(anyInt())).thenThrow(new IllegalStateException("synthetic cleanup failure"));
        MessageUploader uploader = uploader(applicationContext.getBean(FileUploadCheckDao.class), failing);

        try (LogCapture uploaderLog = LogCapture.forLogger(MessageUploader.class)) {
            // IHAPOIHandler returns its per-message failure string after clean, and the caller commits
            // whatever the transaction holds. A failed cleanup must therefore doom the transaction, or
            // the half-removed rows and the checksum would be committed.
            assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
                infos.persist(infoFor(persistMessage(), "F"));

                assertThatCode(() -> uploader.clean(CHECKSUM))
                        .as("clean must not replace the failure that sent the handler here").doesNotThrowAnyException();

                assertThat(status.isRollbackOnly()).as("a failed cleanup dooms the transaction").isTrue();
            })).as("the doomed transaction cannot commit").isInstanceOf(UnexpectedRollbackException.class);

            assertThat(uploaderLog.events())
                    .filteredOn(event -> event.getLevel() == Level.WARN)
                    .as("the failed cleanup is reported once, by type and location only").hasSize(1)
                    .allSatisfy(event -> {
                        assertThat(event.getMessage().getFormattedMessage())
                                .contains(Integer.toString(CHECKSUM), "java.lang.IllegalStateException")
                                .doesNotContain("synthetic cleanup failure");
                        assertThat(event.getThrown()).as("no throwable that could carry row content").isNull();
                    });
        }

        assertThat(countMessages()).as("nothing the upload stored was committed").isZero();
        assertThat(countInfos()).isZero();
    }

    /**
     * Uploads one file the way every entry point does: the checksum and the report are one transaction,
     * and a type's handler answers a failure by cleaning up and rejecting the file.
     */
    private FileUploadCheck.StoreOutcome upload(String type, String report) throws Exception {
        MessageUploader uploader = uploader();
        return FileUploadCheck.storeIfNew("FAKE.hl7",
                () -> new java.io.ByteArrayInputStream(report.getBytes(StandardCharsets.UTF_8)), "999998",
                applicationContext.getBean(FileUploadCheckDao.class), transactions, checksum -> {
                    checksums.add(checksum);
                    try {
                        uploader.routeReport(AuthUtils.initLoginContext(), "synthetic", type, report, checksum);
                        return true;
                    } catch (Exception refused) {
                        uploader.clean(checksum);
                        return false;
                    }
                });
    }

    private Hl7TextInfo storedReport() {
        return tx.execute(status -> em.createQuery("select i from Hl7TextInfo i where i.lastName = :name", Hl7TextInfo.class)
                .setParameter("name", SYNTHETIC_LAST_NAME).getSingleResult());
    }

    private static String report(String version, String results) {
        return "MSH|^~\\&|FAKELAB|TEST|CARLOS|TEST|20260310120000||ORU^R01|FAKE-1|P|" + version + "\r"
                + "PID|1||9999999998||" + SYNTHETIC_LAST_NAME + "^FAKE||19800102|F\r"
                + "ORC|RE||FAKEACC\r"
                + "OBR|1||FAKEACC|CHEM^Chemistry|||20260310080000||||||||||||||||||F\r"
                + results;
    }

    private static final String TWO_CRITICAL_RESULTS =
            "OBX|1|NM|CRE^Creatinine||611|umol/L|60-110|HH|||F\rOBX|2|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F\r";

    @ParameterizedTest(name = "{0} report in HL7 {1}")
    @CsvSource({"CML,2.2", "CML,2.3.1", "CML,2.5", "CML,2.5.1", "InsideLabUploadController,2.3"})
    void shouldStoreEveryResult_whenNoOwnReaderCanReadTheMessage(String type, String version) throws Exception {
        assertThat(upload(type, report(version, TWO_CRITICAL_RESULTS))).isEqualTo(FileUploadCheck.StoreOutcome.STORED);

        Hl7TextInfo stored = storedReport();
        assertThat(stored.getResultStatus()).as("marked abnormal in the inbox").isEqualTo("A");
        assertThat(stored.getFinalResultCount()).isPositive();
        var shown = Factory.getHandler(type, report(version, TWO_CRITICAL_RESULTS));
        assertThat(shown.getOBXCount(0)).isEqualTo(2);
        assertThat(shown.getOBXResult(0, 0)).isEqualTo("611");
    }

    @Test
    void shouldRefuseTheReportAndAcceptItAgain_whenItsReaderFindsNoResults() throws Exception {
        // The MDS reader finds its orders through segments of its own, which this report does not have.
        String report = report("2.5", TWO_CRITICAL_RESULTS);
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            try {
                uploader().routeReport(AuthUtils.initLoginContext(), "synthetic", "MDS", report, CHECKSUM);
            } catch (Exception refused) {
                throw new IllegalStateException(refused);
            }
        })).hasRootCauseInstanceOf(IllegalArgumentException.class).rootCause()
                .hasMessageContaining("none of the results").hasMessageNotContaining(SYNTHETIC_LAST_NAME);

        assertThat(upload("MDS", report)).isEqualTo(FileUploadCheck.StoreOutcome.REJECTED);
        assertThat(countInfos()).as("nothing is stored").isZero();

        // The refused file is not remembered: sent again under the right type it is stored, once.
        assertThat(upload("CML", report)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        assertThat(upload("CML", report)).isEqualTo(FileUploadCheck.StoreOutcome.ALREADY_RECORDED);
        assertThat(countInfos()).isEqualTo(1);
    }

    /** OBX-3.1 is optional, so the reader of Excelleris must not take a result without a code for an empty order. */
    @Test
    void shouldStoreAndMarkTheReport_whenItsOnlyResultHasNoCode() throws Exception {
        String report = report("2.3", "OBX|1|NM|^FAKE Troponin||99.9|ng/L|0-14|HH|||F\r");

        assertThat(upload("PATHL7", report)).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        assertThat(storedReport().getResultStatus()).as("marked abnormal in the inbox").isEqualTo("A");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "NTE|1||Specimen received, no result yet\\r", "OBX|1|NM|K^Potassium|||mmol/L|3.5-5.0||||I\\r"})
    void shouldStoreTheReport_whenItHasNoResultYet(String pending) throws Exception {
        for (String type : new String[]{"ALPHA", "CML"}) {
            assertThat(upload(type, report("2.3", pending.replace("\\r", "\r")).replace("FAKE-1", type)))
                    .as(type).isEqualTo(FileUploadCheck.StoreOutcome.STORED);
        }
        assertThat(countInfos()).isEqualTo(2);
    }
}
