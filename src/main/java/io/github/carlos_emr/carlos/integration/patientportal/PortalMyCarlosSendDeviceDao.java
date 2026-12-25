/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Checks;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeviceApprovalService.Jdbc;
import jakarta.persistence.EntityManagerFactory;
import java.util.Objects;
import java.util.Optional;
import org.hibernate.jdbc.ReturningWork;

/**
 * What the upload-sync job needs to know about a sending device (issue #282, slice 1e): whether CARLOS
 * accepted it, for which patient, and the recipient its answers are signed to. Read through the device's
 * patient binding, in this clinic only, inside the caller's myCarlos transaction.
 *
 * <p>A row of {@code mycarlos_accepted_device} is an accepted device until staff remove it
 * ({@code removed_at}). A removed device's sends are refused before they are opened; the recipient it
 * belonged to still names who a stored answer is signed to.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendDeviceDao {
    private static final String ACCEPTED = """
            SELECT d.id AS device_id, d.ed25519_public_key, b.demographic_no, b.recipient_id
            FROM mycarlos_accepted_device d JOIN mycarlos_patient_binding b ON b.id=d.binding_id
            WHERE BINARY d.device_key_id=BINARY ? AND BINARY b.clinic_id=BINARY ? AND d.removed_at IS NULL""";
    private static final String RECIPIENT = """
            SELECT b.recipient_id
            FROM mycarlos_accepted_device d JOIN mycarlos_patient_binding b ON b.id=d.binding_id
            WHERE BINARY d.device_key_id=BINARY ? AND BINARY b.clinic_id=BINARY ?""";

    private final EntityManagerFactory factory;

    PortalMyCarlosSendDeviceDao(EntityManagerFactory factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    private <T> T owned(ReturningWork<T> work) {
        return Jdbc.owned(factory, work);
    }

    /** The device, if CARLOS accepted it for a patient of this clinic and staff have not removed it. */
    Optional<PortalMyCarlosSendOpener.Device> accepted(String clinicId, String deviceKeyId) {
        return owned(c -> {
            try (var q = c.prepareStatement(ACCEPTED)) {
                q.setString(1, deviceKeyId);
                q.setString(2, clinicId);
                try (var rows = q.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    byte[] ed25519 = rows.getBytes("ed25519_public_key");
                    var device = new PortalMyCarlosSendOpener.Device(rows.getLong("device_id"),
                            rows.getInt("demographic_no"), rows.getString("recipient_id"), ed25519);
                    Checks.require(ed25519 != null && ed25519.length == 32 && !rows.next());
                    return Optional.of(device);
                }
            }
        });
    }

    /**
     * The recipient a device of this clinic belongs to, removed or not; empty for a device CARLOS never
     * accepted.
     */
    Optional<String> recipient(String clinicId, String deviceKeyId) {
        return owned(c -> {
            try (var q = c.prepareStatement(RECIPIENT)) {
                q.setString(1, deviceKeyId);
                q.setString(2, clinicId);
                try (var rows = q.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    String recipient = rows.getString("recipient_id");
                    Checks.require(recipient != null && !recipient.isEmpty() && !rows.next());
                    return Optional.of(recipient);
                }
            }
        });
    }
}
