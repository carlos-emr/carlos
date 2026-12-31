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

import java.util.Collection;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DemographicSets;

public interface DemographicSetsDao extends AbstractDao<DemographicSets> {

    /**
     * Adds missing active members atomically, preserving archived rows and existing eligibility.
     * An empty selection makes no changes. Duplicate IDs are applied once.
     *
     * @param setName name of the patient set to update
     * @param demographicNos selected patient IDs
     * @throws IllegalArgumentException if any selected patient no longer exists, rejecting the whole batch
     */
    void addActiveMembers(String setName, Collection<Integer> demographicNos);

    public List<DemographicSets> findBySetName(String setName);

    default List<DemographicSets> findBySetNamePage(String name, int offset, int limit) {
        throw new UnsupportedOperationException("Paged demographic sets are not implemented");
    }

    public List<DemographicSets> findBySetNames(Collection<String> setNameList);

    public List<DemographicSets> findBySetNameAndEligibility(String setName, String eligibility);

    /** The names of the sets that the patient is in now, without those the patient was taken out of. */
    public List<String> findSetNamesByDemographicNo(Integer demographicNo);

    public List<String> findSetNames();

    public List<DemographicSets> findBySetNameAndDemographicNo(String setName, int demographicNo);

    /** Marks these patients of the set as not eligible, and leaves everything else about them as it is stored. */
    void markNotEligible(String setName, Collection<Integer> demographicNos);

    /** Takes these patients out of the set, and leaves everything else about them as it is stored. */
    void archiveMembers(String setName, Collection<Integer> demographicNos);
}
