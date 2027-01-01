/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import java.util.List;

import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Validates the single patient demographic number accepted by client photo views and uploads.
 *
 * @since 2027-01-01
 */
final class ClientPhotoTarget {

    private ClientPhotoTarget() {
    }

    /**
     * Canonicalizes a demographic number when supplied exactly once.
     *
     * @param values String[] raw request parameter values
     * @return String canonical positive demographic number, or {@code null} if missing, repeated, or invalid
     */
    static String validPatientNo(String[] values) {
        if (values == null || values.length != 1) {
            return null;
        }
        return PatientRecordAccess.canonicalizePositiveDemographicNo(values[0]);
    }

    /**
     * Canonicalizes a demographic number when supplied exactly once.
     *
     * @param values List<String> raw request parameter values
     * @return String canonical positive demographic number, or {@code null} if missing, repeated, or invalid
     */
    static String validPatientNo(List<String> values) {
        if (values == null || values.size() != 1) {
            return null;
        }
        return PatientRecordAccess.canonicalizePositiveDemographicNo(values.getFirst());
    }
}
