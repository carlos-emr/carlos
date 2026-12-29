/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic;

import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.commn.model.Demographic;

/**
 * The {@code demographic.family_doctor} column, which holds the referral doctor as
 * {@code <rdohip>} (number) and {@code <rd>} (name) and the family doctor as {@code <family_doc>}.
 *
 * <p>The writers that replace the referral doctor, the Master Record save and a PHS/STAR HL7
 * patient update, have no family doctor of their own to write. The REST API, a CDS import and
 * older data record one, and the chart and the labels read it back, so those writers carry the
 * stored element over by the one rule here rather than drop it.
 *
 * @since 2026-12-19
 */
public final class FamilyDoctorColumn {

    private static final String FAMILY_DOC = "family_doc";
    private static final String OPEN = "<" + FAMILY_DOC + ">";
    private static final String CLOSE = "</" + FAMILY_DOC + ">";

    private FamilyDoctorColumn() {
    }

    /**
     * The stored {@code <family_doc>} element to write after the referral doctor elements being
     * written.
     *
     * <p>The column holds {@link Demographic#FAMILY_DOCTOR_MAX_LENGTH} characters, counted in code
     * points. A stored element that no longer fits beside the referral doctor being written is left
     * out, as these writers always left it out, rather than refusing the write over a value its
     * writer neither shows nor can change.
     *
     * @param stored the column as stored, or {@code null}
     * @param referralDoctor the {@code <rdohip>} and {@code <rd>} elements being written
     * @return the stored element, or {@code ""} when the column has none or it does not fit
     */
    public static String storedFamilyDoctorElement(String stored, String referralDoctor) {
        if (stored == null || !stored.contains(OPEN)) {
            return "";
        }
        String kept = OPEN + SxmlMisc.getXmlContent(stored, FAMILY_DOC) + CLOSE;
        return fits(referralDoctor + kept) ? kept : "";
    }

    /**
     * Whether a value fits the column, whose {@link Demographic#FAMILY_DOCTOR_MAX_LENGTH}
     * characters the database counts as code points, not as Java's UTF-16 units.
     *
     * @param column the whole value to be written, not {@code null}
     * @return {@code true} when the database will store it whole
     */
    public static boolean fits(String column) {
        return column.codePointCount(0, column.length()) <= Demographic.FAMILY_DOCTOR_MAX_LENGTH;
    }
}
