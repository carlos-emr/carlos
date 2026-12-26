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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ServiceSpecialists;

public interface ServiceSpecialistsDao extends AbstractDao<ServiceSpecialists> {
    List<ServiceSpecialists> findByServiceId(int serviceId);

    /**
     * Returns the specialists of one service that a new referral may name: not deleted, and not hidden
     * from the search in the specialist's own settings.
     *
     * @param servId the consultation service
     * @return List of Object[] tuples of [ServiceSpecialists, ProfessionalSpecialist], by last name
     */
    List<Object[]> findSpecialists(Integer servId);

    /**
     * Returns all specialists across all services in use, joined with service metadata. Deleted
     * specialists, those hidden from the search, and services that are no longer in use are left out.
     * Each row is an Object[] of [ServiceSpecialists, ProfessionalSpecialist, ConsultationServices].
     * A specialist belonging to multiple services appears once per service.
     *
     * @param savedServiceId the service of a saved request, whose specialists are listed even when the service
     *                       is no longer in use, so that the request can still be given one; or {@code null}
     * @return List of Object[] tuples ordered by specialist last name then service description
     */
    List<Object[]> findAllSpecialistsWithService(Integer savedServiceId);

    /**
     * Searches specialists joined with their service metadata where the specialist name or
     * service description matches the given keyword. Excludes deleted and hidden specialists.
     * A specialist belonging to multiple services appears once per matching service.
     * Results are ordered by specialist last name then service description.
     *
     * @param keyword search term matched case-insensitively against last name, first name, or service description
     * @param maxResults maximum number of rows to return
     * @return List of Object[] tuples {@code [ProfessionalSpecialist, String serviceDesc]}. Only
     *         the two values the caller reads are projected: {@code ServiceSpecialists} was never
     *         referenced, and selecting the {@code ConsultationServices} entity issued an extra
     *         select per row that hydrated the whole specialist roster of every matched service.
     *         Callers must index {@code row[0]} as the specialist and {@code row[1]} as the
     *         service description.
     */
    List<Object[]> searchSpecialistsWithService(String keyword, int maxResults);
}
