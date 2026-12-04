/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryMariaIntegrationTest.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The patient's "stop sending" on the real outbox: the portal's 409 {@code sending_stopped} fences the one
 * copy it refused, and the feed's stop fences every queued copy of that patient and refuses new sends until
 * the patient's resume. Runs on the same owned, isolated MariaDB schema as
 * {@link PortalMyCarlosDeliveryMariaIntegrationTest} (and is skipped without its credentials), reusing its
 * fixture; it lives in its own class because that file's table-name helper trips the SQL-safety edit hook.
 * FAKE identifiers only.
 *
 * @since 2026-12-04
 */
@Tag("integration")
class PortalMyCarlosStopSendingMariaIntegrationTest {

    @BeforeAll static void open() throws Exception { start(); }
    @AfterAll static void shut() { close(); }

    @Test void shouldFenceOnlyThatCopy_whenPortalRefusesUploadBecauseThePatientStoppedSending() throws Exception {
        var pair = pair();
        var exchange = new Exchange(pair.snapshot());
        exchange.responseStatus = 409;
        exchange.errorCode = "sending_stopped";
        var service = service(exchange);
        long id = service.stage(staff(), pair.copy(), pair.snapshot());
        assertEquals(PortalMyCarlosDeliveryOutboxService.SendResult.FENCED, service.send(id));
        assertEquals("sending_stopped", failureCode(pair.snapshot().deliveryId()));
        // The refusal does not record the stop: only the feed's event does, so it cannot outlive a resume.
        assertFalse(tx.withApprovalState(() -> dao.sendingStopped("clinic-a", pair.snapshot().recipientId())));
    }

    @Test void shouldFenceQueuedCopiesAndRefuseNewSends_untilThePatientResumes() throws Exception {
        String recipient = pair().snapshot().recipientId();
        try {
            var queued = pair();
            var service = service(new Exchange(queued.snapshot()));
            long queuedId = service.stage(staff(), queued.copy(), queued.snapshot());
            tx.withApprovalState(() -> { dao.stopSending("clinic-a", recipient, 123, "patient", 7, 1_796_000_000L);
                return null; });
            assertTrue(tx.withApprovalState(() -> dao.sendingStopped("clinic-a", recipient)));
            assertEquals(new PortalMyCarlosDeliveryOutboxDao.SendingChoice(true, "patient", 1_796_000_000L),
                    tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow());
            assertEquals("sending_stopped", failureCode(queued.snapshot().deliveryId()));
            assertEquals(PortalMyCarlosDeliveryOutboxService.SendResult.NOT_CLAIMED, service.send(queuedId));
            // A repeated stop keeps the one record, and the first stop's source and date.
            tx.withApprovalState(() -> { dao.stopSending("clinic-a", recipient, 123, "device", 8, 1_796_000_100L);
                return null; });
            assertEquals(1, stopRows(recipient));
            assertEquals(new PortalMyCarlosDeliveryOutboxDao.SendingChoice(true, "patient", 1_796_000_000L),
                    tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow());

            // A new copy for the stopped patient is refused before anything is stored or sent.
            var during = pair();
            var duringExchange = new Exchange(during.snapshot());
            var duringService = service(duringExchange);
            assertThrows(IllegalStateException.class, () -> duringService.stage(staff(), during.copy(), during.snapshot()));
            assertEquals(0, count("mycarlos_delivery_outbox", during.snapshot().deliveryId()));
            assertTrue(duringExchange.sent.isEmpty());

            tx.withApprovalState(() -> { dao.resumeSending("clinic-a", recipient, "device", 9, 1_796_000_200L);
                return null; });
            assertFalse(tx.withApprovalState(() -> dao.sendingStopped("clinic-a", recipient)));
            // The resume is kept, with who resumed and when, for the staff screens.
            assertEquals(1, stopRows(recipient));
            assertEquals(new PortalMyCarlosDeliveryOutboxDao.SendingChoice(false, "device", 1_796_000_200L),
                    tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow());
            // Nothing fenced is sent again by itself; a new send after the resume goes out.
            assertEquals(PortalMyCarlosDeliveryOutboxService.DeliveryStatus.FENCED,
                    service.status(staff(), 123, queued.snapshot().deliveryId(), queued.snapshot().device().kid()));
            var after = pair();
            var afterService = service(new Exchange(after.snapshot()));
            long afterId = afterService.stage(staff(), after.copy(), after.snapshot());
            assertEquals(PortalMyCarlosDeliveryOutboxService.SendResult.WAITING, afterService.send(afterId));
            // A second resume changes nothing.
            tx.withApprovalState(() -> { dao.resumeSending("clinic-a", recipient, "patient", 10, 1_796_000_300L);
                return null; });
            assertEquals(new PortalMyCarlosDeliveryOutboxDao.SendingChoice(false, "device", 1_796_000_200L),
                    tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow());
            // A stop after a resume stops again, with its own source and date.
            tx.withApprovalState(() -> { dao.stopSending("clinic-a", recipient, 123, "patient", 11, 1_796_000_400L);
                return null; });
            assertEquals(new PortalMyCarlosDeliveryOutboxDao.SendingChoice(true, "patient", 1_796_000_400L),
                    tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow());
            assertEquals(1, stopRows(recipient));
        } finally {
            removeStopRow(recipient);
        }
    }

    @Test void shouldChangeNothing_whenAResumeHasNoStopBeforeIt() throws Exception {
        String recipient = pair().snapshot().recipientId();
        try {
            tx.withApprovalState(() -> { dao.resumeSending("clinic-a", recipient, "patient", 3, 1_796_000_000L);
                return null; });
            assertEquals(0, stopRows(recipient));
            assertTrue(tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).isEmpty());
        } finally {
            removeStopRow(recipient);
        }
    }

    /** Test cleanup only: the application never deletes a patient's stop record. */
    private static void removeStopRow(String recipient) throws Exception {
        try (var c = source.getConnection(); var q = c.prepareStatement("DELETE FROM property WHERE name=?")) {
            q.setString(1, PortalMyCarlosDeliveryOutboxDao.stopProperty("clinic-a", recipient));
            q.executeUpdate();
        }
    }

    private static String failureCode(String delivery) throws Exception {
        try (var c = source.getConnection();
                var q = c.prepareStatement("SELECT failure_code FROM mycarlos_delivery_outbox WHERE delivery_id=?")) {
            q.setString(1, delivery);
            try (var r = q.executeQuery()) {
                assertTrue(r.next());
                String code = r.getString(1);
                assertFalse(r.next());
                return code;
            }
        }
    }

    private static long stopRows(String recipient) throws Exception {
        try (var c = source.getConnection(); var q = c.prepareStatement("SELECT COUNT(*) FROM property WHERE name=?")) {
            q.setString(1, PortalMyCarlosDeliveryOutboxDao.stopProperty("clinic-a", recipient));
            try (var r = q.executeQuery()) {
                assertTrue(r.next());
                return r.getLong(1);
            }
        }
    }
}
