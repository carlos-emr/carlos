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

import java.util.ArrayList;

import io.github.carlos_emr.carlos.commn.model.ClinicNbr;

/**
 * Data access contract for {@link ClinicNbr} entries stored in {@code clinic_nbr}.
 *
 * @since 2026-12-18
 */
public interface ClinicNbrDao extends AbstractDao<ClinicNbr> {

    /**
     * Returns all non-deleted clinic NBR codes ordered by value and primary key.
     *
     * @return ArrayList of active {@link ClinicNbr} records
     */
    ArrayList<ClinicNbr> findAll();

    /**
     * Soft-deletes the clinic NBR entry with the given identifier by marking its status {@code "D"}.
     *
     * @param id Integer row identifier
     * @return Integer the removed identifier, or {@code 0} if not found or on persistence failure
     */
    Integer removeEntry(Integer id);

    /**
     * Inserts a new active clinic NBR record.
     *
     * @param nbrValue String code value
     * @param nbrString String code description
     * @return int generated identifier, or {@code 0} on persistence failure
     */
    int addEntry(String nbrValue, String nbrString);
}
