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
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.apache.commons.collections4.SetUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutitionDepartmentDao;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartment;
import io.github.carlos_emr.carlos.commn.model.InstitutionDepartmentPK;

/** Stores which departments an institution of the consultation directory has. */
@Service
public class InstitutionDepartmentPersister {

    private final InstitutionDao institutions;
    private final InstitutitionDepartmentDao links;

    public InstitutionDepartmentPersister(InstitutionDao institutions, InstitutitionDepartmentDao links) {
        this.institutions = institutions;
        this.links = links;
    }

    /**
     * The institution has exactly these departments afterwards.
     *
     * @return false if there is no such institution; nothing is stored then
     */
    @Transactional
    public boolean replace(int institutionId, List<Integer> departmentIds) {
        // The table of links has no key. Only this lock keeps two administrators from storing the same link twice.
        if (institutions.findForUpdate(institutionId) == null) {
            return false;
        }
        Set<Integer> wanted = new LinkedHashSet<>(departmentIds);
        Set<Integer> stored = links.findByInstitutionId(institutionId).stream()
                .map(link -> link.getId().getDepartmentId()).collect(Collectors.toSet());
        for (Integer departmentId : SetUtils.difference(stored, wanted)) {
            links.remove(new InstitutionDepartmentPK(institutionId, departmentId));
        }
        for (Integer departmentId : SetUtils.difference(wanted, stored)) {
            InstitutionDepartment link = new InstitutionDepartment();
            link.setId(new InstitutionDepartmentPK(institutionId, departmentId));
            links.persist(link);
        }
        return true;
    }
}
