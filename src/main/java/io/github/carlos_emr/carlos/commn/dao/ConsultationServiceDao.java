/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ConsultationServices;

public interface ConsultationServiceDao extends AbstractDao<ConsultationServices> {
    public String REFERRING_DOCTOR = "Referring Doctor";
    public String ACTIVE = "1";
    public String INACTIVE = "02";
    public boolean ACTIVE_ONLY = true;
    public boolean WITH_INACTIVE = false;

    public List<ConsultationServices> findAll();

    public List<ConsultationServices> findActive();

    /**
     * Loads active services and their complete specialist lists for detached REST conversion.
     *
     * @return a {@code List<ConsultationServices>} ordered by description, including services without specialists
     */
    List<ConsultationServices> findActiveWithSpecialists();

    public List<ConsultationServices> findActiveNames();

    public ConsultationServices findByDescription(String description);

    /**
     * Loads the active service with the lowest service ID when several share the same description.
     *
     * @param description the service name as a {@code String}
     * @return the matching {@code ConsultationServices} with its full specialist list, or {@code null} if absent
     */
    ConsultationServices findByDescriptionWithSpecialists(String description);

    public ConsultationServices findReferringDoctorService(boolean activeOnly);

    /**
     * The service with its row locked until the end of the caller's transaction, null if there is none. Whoever changes
     * the service or its specialists takes this lock first.
     */
    ConsultationServices findForUpdate(int id);
}
