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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;
import java.util.ArrayList;

/**
 * Data access contract for clinic RMA NBR reference codes in {@code clinic_nbr}.
 *
 * @since 2026-12-19
 */
public interface ClinicNbrDao extends AbstractDao<ClinicNbr> {

    /**
     * Persists a new active clinic NBR reference code entry.
     *
     * @param nbrValue String clinic RMA NBR code value
     * @param nbrString String human-readable clinic description
     * @return int generated {@code nbr_id}, or {@code 0} on validation or persistence failure
     */
    int addEntry(String nbrValue, String nbrString);

    /**
     * Returns all non-deleted clinic NBR entries (including rows with {@code NULL} status),
     * ordered deterministically by {@code nbr_value} ascending and {@code nbr_id} ascending.
     *
     * @return ArrayList&lt;ClinicNbr&gt; active clinic NBR entries
     */
    ArrayList<ClinicNbr> findAll();

    /**
     * Soft-deletes the clinic NBR entry identified by {@code id} by setting {@code nbr_status}
     * to {@code "D"}.
     *
     * @param id Integer primary key ({@code nbr_id})
     * @return Integer the removed entry ID, or {@code 0} when absent or on persistence failure
     */
    Integer removeEntry(Integer id);
}
