/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.io.Serializable;

/**
 * JPA entity representing a clinic RMA NBR reference code row in {@code clinic_nbr}.
 *
 * @since 2026-12-19
 */
@Entity
@Table(name = "clinic_nbr")
public class ClinicNbr extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Status flag marking an active clinic NBR entry. */
    public static final String STATUS_ACTIVE = "A";

    /** Status flag marking a soft-deleted clinic NBR entry. */
    public static final String STATUS_DELETED = "D";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "nbr_id")
    private Integer id;

    @Column(name = "nbr_status", length = 1)
    private String nbrStatus = STATUS_ACTIVE;

    @Column(name = "nbr_string", columnDefinition = "TEXT")
    private String nbrString;

    @Column(name = "nbr_value", length = 11, nullable = false)
    private String nbrValue;

    /**
     * Default JPA constructor initializing an active empty {@code ClinicNbr}.
     */
    public ClinicNbr() {
    }

    /**
     * Creates a new active clinic NBR entry with trimmed and blank-coalesced fields.
     *
     * @param nbrValue String clinic RMA NBR code value
     * @param nbrString String human-readable clinic description
     */
    public ClinicNbr(String nbrValue, String nbrString) {
        this.nbrStatus = STATUS_ACTIVE;
        setNbrValue(nbrValue);
        setNbrString(nbrString);
    }

    /**
     * Returns the primary identifier ({@code nbr_id}).
     *
     * @return Integer the entity identifier, or {@code null} before persistence
     */
    @Override
    public Integer getId() {
        return id;
    }

    /**
     * Sets the primary identifier ({@code nbr_id}).
     *
     * @param id Integer the entity identifier
     */
    public void setId(Integer id) {
        this.id = id;
    }

    /**
     * Returns the row lifecycle status flag ({@code "A"} active, {@code "D"} soft-deleted, or {@code null}).
     *
     * @return String status flag
     */
    public String getNbrStatus() {
        return nbrStatus;
    }

    /**
     * Sets the row lifecycle status flag.
     *
     * @param nbrStatus String status flag
     */
    public void setNbrStatus(String nbrStatus) {
        this.nbrStatus = normalizeText(nbrStatus);
    }

    /**
     * Returns the human-readable clinic NBR description ({@code nbr_string}).
     *
     * @return String description, or {@code null}
     */
    public String getNbrString() {
        return nbrString;
    }

    /**
     * Sets the clinic NBR description, trimming leading/trailing whitespace and coalescing blank
     * strings to {@code null}.
     *
     * @param nbrString String clinic description
     */
    public void setNbrString(String nbrString) {
        this.nbrString = normalizeText(nbrString);
    }

    /**
     * Returns the clinic RMA NBR code value ({@code nbr_value}).
     *
     * @return String NBR code value, or {@code null}
     */
    public String getNbrValue() {
        return nbrValue;
    }

    /**
     * Sets the clinic RMA NBR code value, trimming leading/trailing whitespace and coalescing
     * blank strings to {@code null}.
     *
     * @param nbrValue String NBR code value
     */
    public void setNbrValue(String nbrValue) {
        this.nbrValue = normalizeText(nbrValue);
    }

    private static String normalizeText(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
