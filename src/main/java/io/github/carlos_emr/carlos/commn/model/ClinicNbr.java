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

import java.io.Serializable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Clinic RMA NBR reference code entity mapped to the {@code clinic_nbr} table.
 *
 * @since 2026-12-18
 */
@Entity
@Table(name = "clinic_nbr")
public class ClinicNbr extends AbstractModel<Integer> implements Serializable {

    private static final long serialVersionUID = 1L;
    public static final String STATUS_ACTIVE = "A";
    public static final String STATUS_DELETED = "D";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "nbr_id")
    private Integer id;

    @Column(name = "nbr_status", length = 1)
    private String nbrStatus = STATUS_ACTIVE;

    @Column(name = "nbr_string")
    private String nbrString;

    @Column(name = "nbr_value", length = 11, nullable = false)
    private String nbrValue;

    public ClinicNbr() {
    }

    public ClinicNbr(String nbrValue, String nbrString) {
        setNbrValue(nbrValue);
        setNbrString(nbrString);
    }

    @Override
    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getNbrStatus() {
        return nbrStatus;
    }

    public void setNbrStatus(String nbrStatus) {
        this.nbrStatus = normalizeText(nbrStatus);
    }

    public String getNbrString() {
        return nbrString;
    }

    public void setNbrString(String nbrString) {
        this.nbrString = normalizeText(nbrString);
    }

    public String getNbrValue() {
        return nbrValue;
    }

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
