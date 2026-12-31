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
import java.util.List;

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

    public void addTypes(String groupName, Collection<String> typeNames) {
        for (String typeName : typeNames) {
            MeasurementGroup member = new MeasurementGroup();
            member.setName(groupName);
            member.setTypeDisplayName(typeName);
            members.persist(member);
        }
    }

    public void removeTypes(String groupName, Collection<String> typeNames) {
        for (String typeName : typeNames) {
            List<MeasurementGroup> found = members.findByNameAndTypeDisplayName(groupName, typeName);
            if (found.size() == 1) {
                members.remove(found.get(0).getId());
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
