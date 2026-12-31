/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDeletedDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.MeasurementTypeDeleted;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Adds and deletes types of measurements. A type has one row for each of its measuring instructions.
 *
 * <p>The table does not refuse a second equal row. So whoever adds or deletes one first waits for everybody else who is
 * doing that, and only then looks what is there.</p>
 */
@Service
@Transactional
public class MeasurementTypePersister {

    /** What came of adding a measuring instruction. Only {@link #ADDED} wrote anything. */
    public enum Outcome {
        ADDED,
        EXISTS,
        NO_SUCH_TYPE
    }

    private final MeasurementTypeDao types;
    private final MeasurementGroupDao groups;
    private final MeasurementTypeDeletedDao deletedTypes;

    public MeasurementTypePersister(MeasurementTypeDao types, MeasurementGroupDao groups,
            MeasurementTypeDeletedDao deletedTypes) {
        this.types = types;
        this.groups = groups;
        this.deletedTypes = deletedTypes;
    }

    /** @return false if there is a type with this code already; then nothing is stored */
    public boolean add(MeasurementType added) {
        types.lockForAddition();
        if (!types.findByType(added.getType()).isEmpty()) {
            return false;
        }
        types.persist(added);
        return true;
    }

    /** Adds one more measuring instruction to the type with this display name. */
    public Outcome addInstruction(String displayName, String instruction, String rule) {
        types.lockForAddition();
        if (!types.findByMeasuringInstructionAndTypeDisplayName(instruction, displayName).isEmpty()) {
            return Outcome.EXISTS;
        }
        List<MeasurementType> present = types.findByTypeDisplayName(displayName);
        if (present.isEmpty()) {
            return Outcome.NO_SUCH_TYPE;
        }
        MeasurementType added = new MeasurementType();
        added.setType(present.getFirst().getType());
        added.setTypeDisplayName(displayName);
        added.setTypeDescription(present.getFirst().getTypeDescription());
        added.setMeasuringInstruction(instruction);
        added.setValidation(rule);
        types.persist(added);
        return Outcome.ADDED;
    }

    /**
     * Deletes the rows and keeps a copy of each. One that is gone already is passed over. A type leaves the groups with
     * the last of its measuring instructions.
     */
    public void delete(Collection<Integer> ids) {
        if (ids.isEmpty()) {
            return;
        }
        types.lockForAddition();
        Set<String> names = new LinkedHashSet<>();
        for (Integer id : ids) {
            MeasurementType type = types.find(id);
            if (type != null) {
                names.add(type.getTypeDisplayName());
                deletedTypes.persist(copyOf(type));
                types.remove(id);
            }
        }
        for (String name : names) {
            if (types.findByTypeDisplayName(name).isEmpty()) {
                groups.findByTypeDisplayName(name).forEach(member -> groups.remove(member.getId()));
            }
        }
    }

    private static MeasurementTypeDeleted copyOf(MeasurementType type) {
        MeasurementTypeDeleted copy = new MeasurementTypeDeleted();
        copy.setType(type.getType());
        copy.setTypeDisplayName(type.getTypeDisplayName());
        copy.setTypeDescription(type.getTypeDescription());
        copy.setMeasuringInstruction(type.getMeasuringInstruction());
        copy.setValidation(type.getValidation());
        copy.setDateDeleted(new Date());
        return copy;
    }
}
