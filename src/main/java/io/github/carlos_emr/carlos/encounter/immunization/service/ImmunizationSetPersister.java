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
package io.github.carlos_emr.carlos.encounter.immunization.service;

import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.util.UtilXML;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;
import java.util.List;
import java.util.Objects;

/** Changes the immunization sets of the clinic. The copies in the schedules of patients stay as they are. */
@Service
@Transactional
public class ImmunizationSetPersister {

    /** What {@link ConfigImmunization#getArchived()} says of a deleted set; a set in use has 0. */
    public static final int DELETED = 2;

    private final ConfigImmunizationDao sets;

    public ImmunizationSetPersister(ConfigImmunizationDao sets) {
        this.sets = sets;
    }

    /** @param author the provider who made the set */
    public void create(String name, String author, ImmunizationSetGrid grid) {
        ConfigImmunization set = new ConfigImmunization();
        set.setName(name);
        set.setXmlDoc(UtilXML.toXML(grid.toXml(name)));
        set.setCreateDate(new Date());
        set.setProviderNo(author);
        sets.persist(set);
    }

    /** Takes the sets out of use or back into use. A number without a set changes nothing. */
    public void setDeleted(List<Integer> ids, boolean deleted) {
        ids.stream().map(sets::find).filter(Objects::nonNull).forEach(set -> {
            set.setArchived(deleted ? DELETED : 0);
            sets.merge(set);
        });
    }
}
