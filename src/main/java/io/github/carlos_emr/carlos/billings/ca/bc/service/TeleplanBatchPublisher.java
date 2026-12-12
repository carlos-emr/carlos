/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Publishes one generated claim file and its report under the Teleplan generation lock. */
@Service
public class TeleplanBatchPublisher {
    private final TransactionTemplate transactions;
    @PersistenceContext private EntityManager entityManager;

    public TeleplanBatchPublisher(PlatformTransactionManager manager) {
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** The activity is written only after both output names have passed the collision check. */
    public record Batch(String name, String claim, String report, IntSupplier recordBatch) { }

    /**
     * Render inside the publishing transaction so invoice, detail and form locks survive until
     * the activity, statuses, log, links and sequence commit. Keep journal recovery outside
     * that transaction so a lost acknowledgement can be checked against committed activity.
     */
    public void publish(String home, Supplier<Batch> render) throws IOException {
        var directory = PathValidationUtils.validateConfiguredDirectory(home, "Teleplan output directory");
        var files = new TeleplanBatchFiles(directory.toPath());
        files.recover(this::hasCommittedActivity);
        try {
            transactions.executeWithoutResult(status -> {
                Batch batch = render.get();
                String name = batch.name();
                String html = name + ".html";
                try {
                    if (files.exists(name) || files.exists(html)) {
                        throw new IOException("Teleplan output filename is already in use");
                    }
                    requireSequenceForExistingClinic();
                    int activity = batch.recordBatch().getAsInt();
                    entityManager.flush();
                    Path staged = files.stage(Map.of(name, batch.claim(), html, batch.report()),
                            Map.of(name, activity, html, activity));
                    files.publish(staged);
                } catch (IOException failure) {
                    throw new UncheckedIOException(failure);
                }
            });
        } catch (RuntimeException failure) {
            try {
                files.recover(this::hasCommittedActivity);
            } catch (IOException | RuntimeException recoveryFailure) {
                failure.addSuppressed(recoveryFailure);
            }
            throw failure;
        }
        files.recover(this::hasCommittedActivity);
    }

    // Old group exports used log IDs. Only a clinic with no transmission history can start at 1
    // without first synchronizing with Teleplan. Previews never publish or update the sequence.
    private void requireSequenceForExistingClinic() {
        if (entityManager.createNativeQuery("SELECT id FROM property WHERE name='teleplan_sequence'")
                .setMaxResults(1).getResultList().isEmpty()
                && !entityManager.createNativeQuery("SELECT log_no FROM log_teleplantx WHERE SUBSTRING(claim,1,3)='C02'")
                        .setMaxResults(1).getResultList().isEmpty()) {
            throw new IllegalStateException(TeleplanExportErrors.SEQUENCE_REQUIRED);
        }
    }

    private boolean hasCommittedActivity(Integer activityId, String filename) {
        // A retired activity is still evidence that the batch committed.
        return Boolean.TRUE.equals(transactions.execute(status -> ((Number) entityManager.createNativeQuery(
                "SELECT COUNT(*) FROM billactivity WHERE id=?1 AND (ohipfilename=?2 OR htmlfilename=?2)")
                .setParameter(1, activityId).setParameter(2, filename).getSingleResult()).longValue() > 0));
    }
}
