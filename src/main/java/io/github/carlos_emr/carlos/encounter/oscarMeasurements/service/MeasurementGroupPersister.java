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
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementGroupStyleDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroup;
import io.github.carlos_emr.carlos.commn.model.MeasurementGroupStyle;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/** Changes and deletes a group of measurements. {@link MeasurementGroupCreationService} stores a new one. */
@Service
@Transactional
public class MeasurementGroupPersister {

    private final MeasurementGroupStyleDao groups;
    private final MeasurementGroupDao members;

    public MeasurementGroupPersister(MeasurementGroupStyleDao groups, MeasurementGroupDao members) {
        this.groups = groups;
        this.members = members;
    }

    /** Adds each type once; one that the group already has stays as it is. */
    public void addTypes(String groupName, Collection<String> typeNames) {
        Set<String> missing = new LinkedHashSet<>(typeNames);
        members.findByName(groupName).forEach(member -> missing.remove(member.getTypeDisplayName()));
        for (String typeName : missing) {
            MeasurementGroup member = new MeasurementGroup();
            member.setName(groupName);
            member.setTypeDisplayName(typeName);
            members.persist(member);
        }
    }

    /** A type that is stored several times goes as a whole: the pages show it by its name only. */
    public void removeTypes(String groupName, Collection<String> typeNames) {
        for (String typeName : typeNames) {
            for (MeasurementGroup member : members.findByNameAndTypeDisplayName(groupName, typeName)) {
                // The database finds "BP" for "bp" as well, and those can be two types.
                if (typeName.equals(member.getTypeDisplayName())) {
                    members.remove(member.getId());
                }
            }
        }
    }

    /** Deletes the group with its members and the choice of its style sheet. */
    public void delete(String groupName) {
        for (MeasurementGroupStyle group : groups.findByGroupName(groupName)) {
            groups.remove(group.getId());
        }
        for (MeasurementGroup member : members.findByName(groupName)) {
            members.remove(member.getId());
        }
    }
}
