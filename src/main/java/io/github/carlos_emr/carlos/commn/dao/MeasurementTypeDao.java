/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.MeasurementType;

public interface MeasurementTypeDao extends AbstractDao<MeasurementType>, CdsExportPatientTableReadDao {
    /**
     * Returns every measurement type ordered by type code.
     *
     * <p>Served from the shared {@code measurementTypes} cache. Every call returns an unmodifiable list of
     * new detached copies, so changing an element affects only the caller's copy, never another
     * reader or the cache, and writes nothing to the database. Persist changes through
     * {@code merge}/{@code saveEntity}, which evict the cache.</p>
     *
     * @return all measurement types, as detached copies
     */
    List<MeasurementType> findAll();

    /**
     * Returns every measurement type ordered by display name.
     *
     * <p>Served from the shared {@code measurementTypes} cache. Every call returns an unmodifiable list of
     * new detached copies, so changing an element affects only the caller's copy, never another
     * reader or the cache, and writes nothing to the database. Persist changes through
     * {@code merge}/{@code saveEntity}, which evict the cache.</p>
     *
     * @return all measurement types, as detached copies
     */
    List<MeasurementType> findAllOrderByName();

    /**
     * Returns every measurement type ordered by id.
     *
     * <p>Served from the shared {@code measurementTypes} cache. Every call returns an unmodifiable list of
     * new detached copies, so changing an element affects only the caller's copy, never another
     * reader or the cache, and writes nothing to the database. Persist changes through
     * {@code merge}/{@code saveEntity}, which evict the cache.</p>
     *
     * @return all measurement types, as detached copies
     */
    List<MeasurementType> findAllOrderById();

    List<MeasurementType> findByType(String type);

    /** Hold a shared lock until a timestamped REST write commits or rolls back. */
    void lockForMeasurementEntry(Integer typeId);

    /**
     * Waits until no other transaction holds this lock, and keeps it until the end of the caller's transaction. Whoever adds a
     * type that is missing takes it first and then looks again, because the table itself does not refuse a second equal type.
     */
    void lockForAddition();

    /** Existence-only bounded admission check; never loads an unbounded duplicate type list. */
    boolean hasCdsImportType(String type, String expectedInstruction);

    List<MeasurementType> findByMeasuringInstructionAndTypeDisplayName(String measuringInstruction, String typeDisplayName);

    List<MeasurementType> findByTypeDisplayName(String typeDisplayName);

    List<MeasurementType> findByTypeAndMeasuringInstruction(String type, String measuringInstruction);

    List<Object> findUniqueTypeDisplayNames();
}
