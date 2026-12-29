/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.form.model.clinical;

import java.util.Date;

/**
 * Common header contract implemented by every single-table clinical form JPA entity
 * (issue #5693).
 *
 * <p>Clinical form tables share append-only versioning on {@code formCreated} and
 * {@code formEdited}, while differing across four physical header layouts: standard
 * {@code ID}/{@code demographic_no}/{@code provider_no} ({@code int(10)}), provider-less
 * ({@code formPositionHazard}), lowercase {@code id} with {@code bigint(11)}
 * {@code demographic_no} ({@code formMentalHealthForm1/14/42}), and all-{@code bigint(11)}
 * keys ({@code formDischargeSummary}). This contract lets the DAO, service and Properties
 * mapper work uniformly across all four without reflection.</p>
 *
 * @since 2026-12-26
 */
public interface ClinicalFormEntity {

    /** @return the generated version ID as an int, or {@code null} before flush */
    Integer versionId();

    /** @return the stored patient demographic number as an int, or {@code null} */
    Integer demographicNoValue();

    /** @return the stored provider number as an int, or {@code null} when absent or unmapped */
    Integer providerNoValue();

    /** @return whether the physical table declares a {@code provider_no} column */
    boolean hasProviderColumn();

    /** @return whether the entity maps {@code demographic_no} as {@code Long} ({@code bigint}) */
    boolean hasBigIntDemographicNo();

    /** @return whether the entity maps its primary key as {@code Long} ({@code bigint}) */
    default boolean hasBigIntId() {
        return false;
    }

    /** @return the exact physical primary-key column name ({@code "ID"} or {@code "id"}) */
    String idColumnName();

    /** @return the form creation date */
    Date getFormCreated();

    /** @return the form edit timestamp */
    Date getFormEdited();

    /**
     * Binds the trusted header fields before persisting a new version.
     *
     * @param demographicNo positive patient demographic number
     * @param providerNo authenticated provider number (ignored when {@link #hasProviderColumn()} is false)
     * @param formCreated parsed form creation date (may be {@code null})
     * @param formEdited allocated version edit timestamp
     */
    void bindHeader(int demographicNo, Integer providerNo, Date formCreated, Date formEdited);
}
