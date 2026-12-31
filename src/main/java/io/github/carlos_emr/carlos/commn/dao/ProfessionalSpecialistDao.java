/**
 * Modifications by CARLOS Contributors, 2026.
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

import io.github.carlos_emr.carlos.consultation.dto.SpecialistListRow;

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;

public interface ProfessionalSpecialistDao extends AbstractDao<ProfessionalSpecialist> {

    List<ProfessionalSpecialist> findAll();

    /**
     * Finds active specialists in fifteen-row pages ordered by surname, first name and ID ascending.
     * Requests beyond the filtered result window are clamped to its last page.
     *
     * @param referralNo String the referral-number filter, or null/empty to omit it
     * @param lastName String a surname substring, or null to omit it
     * @param firstName String a first-name substring, or null to omit it
     * @param specialty String a specialty substring, or null/empty to omit it
     * @param address String an address substring, or null/empty to omit it
     * @param includeHidden boolean whether hidden directory rows are included
     * @param page int the nonnegative, zero-based page number
     * @return QueryPage of ProfessionalSpecialist with at most fifteen rows and the exact total
     * @throws IllegalArgumentException if page is negative
     * @throws ArithmeticException if the last page or row offset exceeds int capacity
     */
    QueryPage<ProfessionalSpecialist> findDirectoryPage(String referralNo, String lastName, String firstName,
            String specialty, String address, boolean includeHidden, int page);

    /**
     * Returns active directory rows in last-name, first-name order without eager associations.
     *
     * @return {@code List<SpecialistListRow>} of specialists not marked deleted; empty if none match
     */
    List<SpecialistListRow> findListRows();

    /** The specialist with the row locked until the end of the caller's transaction, null if there is none. */
    ProfessionalSpecialist findForUpdate(int id);

    List<ProfessionalSpecialist> findByFullName(String lastName, String firstName);

    List<ProfessionalSpecialist> findByLastName(String lastName);

    List<ProfessionalSpecialist> findBySpecialty(String specialty);

    List<ProfessionalSpecialist> findByReferralNo(String referralNo);

    /** Return at most two active records, enough to distinguish a unique exact match from ambiguity. */
    List<ProfessionalSpecialist> findActiveReferralCandidates(List<String> numbers);

    /**
     * Entries with one of these referral numbers, as they are written, by name. Hidden entries are included, removed ones are not.
     *
     * @param limit most entries to return
     */
    List<ProfessionalSpecialist> findByReferralNumbers(List<String> numbers, int limit);

    /**
     * Visible entries that match everything given, by name. Without any text this is the whole directory.
     *
     * @param lastName part of the last name, or empty
     * @param firstName part of the first name, or empty
     * @param specialty part of the specialty, or empty
     * @param words each of them has to occur in the name, the specialty or the referral number
     * @param limit most entries to return
     */
    List<ProfessionalSpecialist> searchDirectory(String lastName, String firstName, String specialty, List<String> words, int limit);

    /**
     * Finds non-deleted specialists whose referral number starts with the supplied literal prefix
     * (with LIKE metacharacters escaped).
     *
     * @param referralNoPrefix String literal referral number prefix
     * @return List&lt;ProfessionalSpecialist&gt; matching specialists ordered by last name and first name
     */
    List<ProfessionalSpecialist> findByReferralNoPrefix(String referralNoPrefix);

    ProfessionalSpecialist getByReferralNo(String referralNo);

    List<ProfessionalSpecialist> search(String keyword);

    List<ProfessionalSpecialist> findByFullNameAndSpecialtyAndAddress(String lastName, String firstName, String specialty, String address, Boolean showHidden);

    List<ProfessionalSpecialist> findByService(String serviceName);

    List<ProfessionalSpecialist> findByServiceId(Integer serviceId);

    /**
     * Retrieves a list of ProfessionalSpecialist entities whose phone number contains the given fragment.
     * Results are ordered by last name and first name.
     *
     * @param phone String the phone number fragment to search for (matched with LIKE contains)
     * @param maxResults int the maximum number of results to return
     * @return List&lt;ProfessionalSpecialist&gt; list of matching healthcare specialists, empty if none found
     */
    List<ProfessionalSpecialist> findByPhoneContains(String phone, int maxResults);

    /** Prefix lookup on the column corresponding to a combined directory contact field. */
    List<ProfessionalSpecialist> findByContactNumber(String field, String term);
}
