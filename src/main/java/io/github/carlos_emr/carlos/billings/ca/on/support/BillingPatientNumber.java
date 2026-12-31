/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.support;

/**
 * The patient that a billing page acts on, written the one way in which the audit trail names a patient.
 *
 * @since 2026-12-29
 */
public final class BillingPatientNumber {

    private BillingPatientNumber() {
    }

    /**
     * Reads the number as the billing pages do. They take {@code demographic_no} for an integer, so {@code 042} and
     * {@code +42} list the bills of patient 42. A stricter reading here would leave such a visit out of the audit
     * trail.
     *
     * @param demographicNo the number as it was sent
     * @return the positive number in plain decimal, or {@code null} if it names no patient
     */
    public static String of(String demographicNo) {
        try {
            int patient = Integer.parseInt(demographicNo == null ? "" : demographicNo.trim());
            return patient > 0 ? Integer.toString(patient) : null;
        } catch (NumberFormatException _) {
            return null;
        }
    }
}
