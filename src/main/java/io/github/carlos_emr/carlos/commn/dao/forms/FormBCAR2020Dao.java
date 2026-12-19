/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao.forms;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;

public class FormBCAR2020Dao extends AbstractDaoImpl<FormBCAR2020> {
    private static final String PATIENT_PARAMETER = "patient";

    public FormBCAR2020Dao() {
        super(FormBCAR2020.class);
    }

    /**
     * Copy an unchanged answer whose original timestamp cannot round-trip through JDBC.
     * MariaDB exposes a zero timestamp to Hibernate as null. Passing it to the entity
     * constructor would cause @PrePersist to replace it with today's timestamp.
     * Keep the exact stored value in the database and require both headers on this chart.
     * The caller must include this copy in the revision transaction and propagate any failure
     * so that the insert and header are rolled back together.
     *
     * @param patient int demographic number shared by the two headers
     * @param source int original form revision ID
     * @param destination int newly inserted revision ID, greater than the source ID
     * @param page int legacy page number that qualifies the field name
     * @param field String stored answer name on that page
     * @param longText boolean selecting the long text table when true and the data table otherwise
     * @throws IllegalArgumentException when chart or revision identifiers are invalid
     * @throws IllegalStateException when the insert did not copy exactly one field
     */
    public void copyUndatedField(int patient, int source, int destination, int page, String field, boolean longText) {
        if (source <= 0 || destination <= source || patient <= 0) {
            throw new IllegalArgumentException("Invalid BC-AR copy identity");
        }
        var copy = entityManager.createNativeQuery(longText
                ? """
                    INSERT INTO formBCAR2020Text (form_id, provider_no, page_no, field, val, field_edited)
                    SELECT dst.id, answer.provider_no, answer.page_no, answer.field, answer.val, answer.field_edited
                    FROM formBCAR2020Text answer
                    JOIN formBCAR2020 src ON src.id = answer.form_id
                    JOIN formBCAR2020 dst ON dst.demographic_no = src.demographic_no
                    WHERE src.demographic_no = :patient AND src.id = :source AND dst.id = :destination
                      AND answer.page_no = :page AND answer.field = :field
                    """
                : """
                    INSERT INTO formBCAR2020Data (form_id, provider_no, page_no, field, val, field_edited)
                    SELECT dst.id, answer.provider_no, answer.page_no, answer.field, answer.val, answer.field_edited
                    FROM formBCAR2020Data answer
                    JOIN formBCAR2020 src ON src.id = answer.form_id
                    JOIN formBCAR2020 dst ON dst.demographic_no = src.demographic_no
                    WHERE src.demographic_no = :patient AND src.id = :source AND dst.id = :destination
                      AND answer.page_no = :page AND answer.field = :field
                    """);
        int count = copy
                .setParameter(PATIENT_PARAMETER, patient).setParameter("source", source)
                .setParameter("destination", destination).setParameter("page", page)
                .setParameter("field", field).executeUpdate();
        if (count != 1) throw new IllegalStateException("Missing or ambiguous BC-AR answer");
    }

    /**
     * Serializes legacy appends on the same chart row as the native ledger. Both queries are
     * locking reads so a transaction that waited for another save sees its committed header.
     *
     * @param demographicNo int patient identifier
     * @return int newest revision identifier, or zero when this patient has none
     * @throws SecurityException if the patient no longer exists
     */
    public int lockLatestRevision(int demographicNo) {
        var patient = entityManager.createNativeQuery(
                "SELECT demographic_no FROM demographic WHERE demographic_no = :patient FOR UPDATE")
                .setParameter(PATIENT_PARAMETER, demographicNo).getResultList();
        if (patient.size() != 1) throw new SecurityException("Unknown BC-AR patient");
        var latest = entityManager.createNativeQuery("""
                SELECT id FROM formBCAR2020 WHERE demographic_no = :patient ORDER BY id DESC LIMIT 1 FOR UPDATE
                """).setParameter(PATIENT_PARAMETER, demographicNo).getResultList();
        return latest.isEmpty() ? 0 : ((Number) latest.getFirst()).intValue();
    }

    /**
     * Gets the latest immutable header for a patient. Neither native schema has an active column.
     *
     * @param demographicNo Integer patient identifier
     * @return Integer highest revision ID, or {@code null} if the patient has no BC-AR revisions
     */
    public Integer getLatestActiveFormIdByDemographic(Integer demographicNo) {
        return entityManager.createQuery(
                "select max(frm.formId) from FormBCAR2020 frm where frm.demographicNo = ?1", Integer.class)
                .setParameter(1, demographicNo)
                .getSingleResult();
    }
}
