/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.service;

/**
 * The issues of the patient, or the catalogue, are no longer as the user saw them, so the change was not stored. The message names
 * no patient and no issue.
 *
 * @since 2026-12-31
 */
public class PatientIssuesChangedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public PatientIssuesChangedException() {
        super("The issues of the patient have changed since the page was opened. Nothing was stored.");
    }
}
