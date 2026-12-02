/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.model;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A submitted HL7 report awaiting chart filing, scoped to its expected patient match. */
@Entity
@Table(name = "labMeasurementFilingQueue")
public class PendingLabMeasurementFiling extends AbstractModel<Integer> {
    @Id
    @Column(name = "lab_no")
    private Integer labNo;

    /** Zero records an upload with no matched patient. */
    @Column(name = "patient_no", nullable = false)
    private int patientNo;

    @Column(name = "next_attempt_at")
    private Instant nextAttemptAt;

    @Column(name = "lastUpdateUser", length = 100, nullable = false)
    private String lastUpdateUser;

    @Column(name = "lastUpdateDate", nullable = false)
    private Instant lastUpdateDate;

    @Override
    public Integer getId() {
        return labNo;
    }

    public Integer getPatient() {
        return patientNo == 0 ? null : patientNo;
    }

    /** Delays this filing and identifies the first failure of the current enqueue. */
    public boolean deferUntil(Instant now, Instant retryAt) {
        if (nextAttemptAt != null && nextAttemptAt.isAfter(now)) return false;
        boolean firstFailure = nextAttemptAt == null;
        nextAttemptAt = retryAt;
        lastUpdateUser = "system";
        lastUpdateDate = now;
        return firstFailure;
    }
}
