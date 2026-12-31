/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

/**
 * The texts of a patient's history on the tabs Client History and Reminders. Each tab sends all of them, those of the
 * other tab in hidden fields. Whose history it is does not come with them.
 */
public record ClientHistoryForm(String primaryPhysician, String primaryCounsellor, String otherFileNumber,
        String socialHistory, String familyHistory, String medicalHistory, String pastMedications,
        String otherSupportSystems, String reminders, String ongoingConcerns) {
}
