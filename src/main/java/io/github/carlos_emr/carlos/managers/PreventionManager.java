/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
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

package io.github.carlos_emr.carlos.managers;

import java.util.*;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.commn.model.PreventionExt;
import io.github.carlos_emr.carlos.prevention.dto.PreventionListItemDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

public interface PreventionManager {

    public List<Prevention> getUpdatedAfterDate(LoggedInInfo loggedInInfo, Date updatedAfterThisDateExclusive,
                                                int itemsToReturn);

    /** Reads the next visible SOAP sync page, including any tie at its final timestamp. */
    List<Prevention> getUpdatedAfterDateForSync(LoggedInInfo caller, Date after, int limit,
            java.util.function.Function<List<Prevention>, List<Prevention>> visible);

    public List<Prevention> getByDemographicIdUpdatedAfterDate(LoggedInInfo loggedInInfo, Integer demographicId,
                                                               Date updatedAfterThisDateExclusive);

    public Prevention getPrevention(LoggedInInfo loggedInInfo, Integer id);

    public List<PreventionExt> getPreventionExtByPrevention(LoggedInInfo loggedInInfo, Integer preventionId);

    public ArrayList<String> getPreventionTypeList();

    public ArrayList<HashMap<String, String>> getPreventionTypeDescList();

    public boolean hideItem(String item);

    public void addCustomPreventionItems(String items);

    public void addPreventionWithExts(Prevention prevention, HashMap<String, String> exts);

    public List<Prevention> getPreventionsByProgramProviderDemographicDate(LoggedInInfo loggedInInfo, Integer programId,
                                                                           String providerNo, Integer demographicId, Calendar updatedAfterThisDateExclusive, int itemsToReturn);

    public List<Prevention> getPreventionsByDemographicNo(LoggedInInfo loggedInInfo, Integer demographicNo);

    public String getWarnings(LoggedInInfo loggedInInfo, String demo);

    /**
     * The prevention warnings of a patient the caller has already loaded and checked access to, for a
     * page that reads many patients at once. It makes no access check of its own. Unlike the lookup
     * by number, which logs a failure and answers what it has, this throws when the rules cannot be
     * evaluated, so the page can say the warnings are missing.
     *
     * @param demographic the patient
     * @return each warning as {@code [name=message]} on its own line, or an empty string for none
     * @since 2026-12-22
     */
    public String getWarnings(Demographic demographic);

    /**
     * Evaluates warnings for patients the caller has already loaded and authorized.
     * Null patients and non-patient IDs are skipped. Each patient is evaluated once,
     * including those with no prevention records.
     *
     * @param demographics authorized patients, possibly repeated
     * @return warnings keyed by demographic number, with an empty string for no
     *         warnings and {@link Optional#empty()} for an unavailable result
     */
    Map<Integer, Optional<String>> getWarningsForPatients(Collection<Demographic> demographics);

    public String checkNames(String k);

    public boolean isDisabled();

    public boolean isCreated();

    public Set<String> getPreventionStopSigns();

    public boolean isPrevDisabled(String name);

    public List<String> getDisabledPreventions();

    public boolean isHidePrevItemExist();

    public boolean setDisabledPreventions(List<String> newDisabledPreventions);

    /** Replaces the shared settings only if the form still describes the locked rows. */
    boolean updateDisabledPreventions(List<String> names, String revision);

    /** Identifies the effective selection regardless of storage row order. */
    static String selectionRevision(List<String> names) {
        StringBuilder canonical = new StringBuilder();
        names.stream().sorted().forEach(name -> canonical.append(name.length()).append(':').append(name));
        return org.apache.commons.codec.digest.DigestUtils.sha256Hex(canonical.toString());
    }

    public List<Prevention> getImmunizationsByDemographic(LoggedInInfo loggedInInfo, Integer demographicNo);

    public String getCustomPreventionItems();

    /** The prevention types the clinic has hidden, for a caller that would ask {@link #hideItem(String)} for many. */
    Set<String> getHiddenItems();

    /**
     * Returns lightweight prevention DTOs for a demographic, bypassing the EAGER
     * PreventionExt collection. Enforces read privilege check.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param demographicNo Integer the patient demographic number
     * @return List of PreventionListItemDTO for the patient's immunizations
     * @throws SecurityException if the caller lacks {@code _prevention} read privilege
     * @since 2026-04-11
     */
    List<PreventionListItemDTO> getPreventionDTOs(LoggedInInfo loggedInInfo, Integer demographicNo);
}
