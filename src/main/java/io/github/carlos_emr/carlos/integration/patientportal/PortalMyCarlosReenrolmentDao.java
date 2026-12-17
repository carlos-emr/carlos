/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Checks;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The two reads that decide a re-enrolment (a patient whose devices are all gone is given a new one,
 * issue #6475 item 7.4): which devices of a binding CARLOS still holds as current, and how many
 * devices were re-enrolled by emailed code lately. Prepared statements only, run in the caller's
 * approval transaction like {@link PortalMyCarlosAcceptedDeviceDao}; neither changes anything.
 */
final class PortalMyCarlosReenrolmentDao {
    private final EntityManagerFactory factory;

    PortalMyCarlosReenrolmentDao(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    /**
     * The key ids of the binding's devices that have not been removed in CARLOS, locked for the
     * caller's transaction. A device the patient removed in the portal is still here (CARLOS learns of
     * it by the delivery sync and fences it, see {@code PortalMyCarlosDeliveryOutboxDao.deviceFenced}),
     * so a caller must also ask whether each is fenced.
     */
    List<String> currentKeyIdsForUpdate(long binding) {
        return Jdbc.owned(factory, c -> {
            Checks.positive(binding);
            var result = new ArrayList<String>();
            try (var q = c.prepareStatement("SELECT device_key_id FROM mycarlos_accepted_device WHERE binding_id=? AND removed_at IS NULL ORDER BY id FOR UPDATE")) {
                q.setLong(1, binding);
                try (var rows = q.executeQuery()) {
                    while (rows.next()) result.add(rows.getString(1));
                }
            }
            return List.copyOf(result);
        });
    }

    /**
     * How many devices were re-enrolled by emailed code for this patient after {@code since}: devices
     * approved by code that are not the binding's first one (its root key). Counted from rows that
     * already exist, so the limit on them needs no column of its own.
     */
    long codeReenrolmentsSince(String clinic, int patient, Instant since) {
        return Jdbc.owned(factory, c -> {
            Checks.text(clinic, 128);
            Checks.positive(patient);
            Objects.requireNonNull(since);
            try (var q = c.prepareStatement("SELECT COUNT(*) FROM mycarlos_accepted_device d JOIN mycarlos_patient_binding b ON b.id=d.binding_id WHERE BINARY b.clinic_id=BINARY ? AND b.demographic_no=? AND d.approval_kind='code' AND BINARY d.device_key_id<>BINARY b.root_device_key_id AND d.accepted_at>?")) {
                q.setString(1, clinic);
                q.setInt(2, patient);
                Jdbc.timestamp(q, 3, since);
                try (var rows = q.executeQuery()) {
                    return rows.next() ? rows.getLong(1) : 0L;
                }
            }
        });
    }
}
