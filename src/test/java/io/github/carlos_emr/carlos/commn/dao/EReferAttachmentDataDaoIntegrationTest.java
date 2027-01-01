/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.EReferAttachment;
import io.github.carlos_emr.carlos.commn.model.EReferAttachmentData;
import io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil.OceanEReferralAttachmentUtil;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Removing attachments from the batches that wait for Ocean, on a real database.
 *
 * <p>Runs on H2 in the ordinary suite and, through its {@code *Dao*IntegrationTest} name, on MariaDB
 * with the packaged dialect in the {@code mariadb-dao-tests} CI lane. The dialect matters: it wraps a
 * correlated sub-query of a bulk delete in a derived table, which MariaDB refuses and H2 accepts.</p>
 *
 * @since 2026-12-25
 */
@DisplayName("EReferAttachmentDataDao removal from waiting Ocean batches")
@Tag("integration")
@Tag("dao")
@Tag("delete")
class EReferAttachmentDataDaoIntegrationTest extends CarlosTestBase {

    private static final int PATIENT = 971501;
    private static final int OTHER_PATIENT = 971502;
    private static final int DOCUMENT = 98050;
    private static final int OTHER_DOCUMENT = 98060;
    private static final long MINUTE = 60_000L;

    @PersistenceContext
    private EntityManager entityManager;

    @Autowired
    private EReferAttachmentDataDao dao;

    @Autowired
    private EReferAttachmentDao batches;

    @Test
    void shouldKeepTheRemainingItems_whenOneOfTwoIsRemoved() {
        int batch = batch(PATIENT, 5, false, "D" + DOCUMENT, "D" + OTHER_DOCUMENT);

        dao.removeFromPendingQueue(dao.getRecentByDocumentId(DOCUMENT, "D", PATIENT, hourAgo()));

        assertThat(items(batch)).containsExactly("D" + OTHER_DOCUMENT);
    }

    @Test
    void shouldDeleteTheBatch_whenItsLastItemIsRemoved() {
        int batch = batch(PATIENT, 5, false, "D" + DOCUMENT);

        dao.removeFromPendingQueue(dao.getRecentByDocumentId(DOCUMENT, "D", PATIENT, hourAgo()));

        assertThat(exists(batch)).isFalse();
    }

    @Test
    void shouldLeaveACollectedBatchAlone_whenItsItemIsRemoved() {
        int batch = batch(PATIENT, 5, false, "D" + DOCUMENT);
        EReferAttachmentData found = dao.getRecentByDocumentId(DOCUMENT, "D", PATIENT, hourAgo());
        entityManager.createQuery("UPDATE EReferAttachment a SET a.archived = true WHERE a.id = :id")
                .setParameter("id", batch).executeUpdate();
        entityManager.clear();

        dao.removeFromPendingQueue(found);

        assertThat(items(batch)).containsExactly("D" + DOCUMENT);
    }

    @Test
    void shouldRemoveTheDocumentFromEveryWaitingBatch_whenItIsDetached() {
        int older = batch(PATIENT, 30, false, "D" + DOCUMENT, "D" + OTHER_DOCUMENT);
        int newer = batch(PATIENT, 5, false, "D" + DOCUMENT, "L" + DOCUMENT);
        int onlyThisDocument = batch(PATIENT, 2, false, "D" + DOCUMENT);
        int collected = batch(PATIENT, 5, true, "D" + DOCUMENT);
        int expired = batch(PATIENT, 90, false, "D" + DOCUMENT);
        int ofAnotherPatient = batch(OTHER_PATIENT, 5, false, "D" + DOCUMENT);

        OceanEReferralAttachmentUtil.detachOceanEReferralConsult(String.valueOf(DOCUMENT), PATIENT, "D", dao);

        assertThat(items(older)).containsExactly("D" + OTHER_DOCUMENT);
        assertThat(items(newer)).containsExactly("L" + DOCUMENT);
        assertThat(exists(onlyThisDocument)).isFalse();
        assertThat(items(collected)).containsExactly("D" + DOCUMENT);
        assertThat(items(expired)).containsExactly("D" + DOCUMENT);
        assertThat(items(ofAnotherPatient)).containsExactly("D" + DOCUMENT);
    }

    @Test
    void shouldGiveTheNextReferralTheFilledBatch_whenAnEarlierOneWasEmptied() {
        int emptied = batch(PATIENT, 30, false, "H" + DOCUMENT);
        int filled = batch(PATIENT, 5, false, "D" + OTHER_DOCUMENT);

        assertThat(dao.removeRecentByDocumentId(DOCUMENT, "H", PATIENT, hourAgo())).isEqualTo(1);

        assertThat(exists(emptied)).isFalse();
        assertThat(batches.lockOldestByDemographic(PATIENT, hourAgo()).getId()).isEqualTo(filled);
    }

    @Test
    void shouldQueueAgain_whenDetachEmptiedTheOnlyBatch() {
        batch(PATIENT, 5, false, "D" + DOCUMENT);

        OceanEReferralAttachmentUtil.detachOceanEReferralConsult(String.valueOf(DOCUMENT), PATIENT, "D", dao);
        OceanEReferralAttachmentUtil.attachOceanEReferralConsult(String.valueOf(OTHER_DOCUMENT), PATIENT, "D", batches);
        entityManager.flush();
        entityManager.clear();

        EReferAttachment waiting = batches.lockOldestByDemographic(PATIENT, hourAgo());
        assertThat(items(waiting.getId())).containsExactly("D" + OTHER_DOCUMENT);
    }

    @Test
    void shouldKeepTheRestOfTheBatch_whenOneItemIsReplacedInOneTransaction() {
        int batch = batch(PATIENT, 5, false, "D" + DOCUMENT, "L" + DOCUMENT);

        OceanEReferralAttachmentUtil.attachOceanEReferralConsult(String.valueOf(OTHER_DOCUMENT), PATIENT, "D", batches);
        OceanEReferralAttachmentUtil.detachOceanEReferralConsult(String.valueOf(DOCUMENT), PATIENT, "D", dao);
        OceanEReferralAttachmentUtil.attachOceanEReferralConsult(String.valueOf(OTHER_DOCUMENT), PATIENT, "H", batches);

        assertThat(items(batch)).containsExactly("D" + OTHER_DOCUMENT, "H" + OTHER_DOCUMENT, "L" + DOCUMENT);
    }

    private int batch(int patient, int minutesOld, boolean archived, String... items) {
        EReferAttachment batch = new EReferAttachment(patient);
        batch.setCreated(new Date(System.currentTimeMillis() - minutesOld * MINUTE));
        batch.setArchived(archived);
        entityManager.persist(batch);
        entityManager.flush();
        for (String item : items) {
            entityManager.persist(new EReferAttachmentData(
                    batch, Integer.valueOf(item.substring(1)), item.substring(0, 1)));
        }
        entityManager.flush();
        entityManager.clear();
        return batch.getId();
    }

    private List<String> items(int batch) {
        entityManager.flush();
        entityManager.clear();
        assertThat(exists(batch)).as("batch %s", batch).isTrue();
        return entityManager.createQuery(
                        "SELECT d FROM EReferAttachmentData d WHERE d.eReferAttachment.id = :id", EReferAttachmentData.class)
                .setParameter("id", batch).getResultStream()
                .map(item -> item.getLabType() + item.getLabId()).sorted().toList();
    }

    private boolean exists(int batch) {
        return entityManager.createQuery("SELECT COUNT(a) FROM EReferAttachment a WHERE a.id = :id", Long.class)
                .setParameter("id", batch).getSingleResult() == 1L;
    }

    private static Date hourAgo() {
        return new Date(System.currentTimeMillis() - 60 * MINUTE);
    }
}
