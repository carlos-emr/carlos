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

package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.*;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import io.github.carlos_emr.carlos.demographic.dto.DemographicListItemDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult;

import java.util.*;

/**
 * Will provide access to demographic data, as well as closely related data such as
 * extensions (DemographicExt), merge data, archive data, etc.
 * <p>
 * Future Use: Add privacy, sec, and consent profiles
 */

public interface DemographicManager {

    public Demographic getDemographic(LoggedInInfo loggedInInfo, Integer demographicId)
            throws PatientDirectiveException;

    public Demographic getDemographic(LoggedInInfo loggedInInfo, String demographicNo);

    public Demographic getDemographicWithExt(LoggedInInfo loggedInInfo, Integer demographicId);

    public String getDemographicFormattedName(LoggedInInfo loggedInInfo, Integer demographicId);

    /**
     * Checks patient-specific read access before bulk-loading schedule names.
     * Null IDs and blank-slot ID 0 are ignored; missing patients have no map entry.
     * No MRP or next-appointment enrichment is performed.
     */
    Map<Integer, String> getDemographicFormattedNames(LoggedInInfo loggedInInfo,
                                                    Collection<Integer> demographicIds);

    /**
     * Bulk-loads the names of those patients the caller may read, for a list that mixes patients.
     *
     * <p>Each patient's read access is decided separately, with patient-specific privileges taking
     * priority, as {@link #getDemographicFormattedNames} decides it. The difference is the outcome
     * for a patient the caller may not read: that method refuses the whole batch, this one leaves
     * that patient out and reads no name for it. The decision is a discovery check and leaves the
     * session's lock state alone, unlike opening the patient explicitly.</p>
     *
     * @param loggedInInfo current user and session
     * @param demographicIds patient IDs; null IDs and the blank-slot ID 0 are ignored
     * @return an entry for every patient the caller may read: the formatted name, or an empty string
     *     when the patient has no demographic record. A patient the caller may not read has no
     *     entry, so a caller can tell a restricted patient from a missing one
     * @throws RuntimeException when the access policy or the names cannot be read; a failure is
     *     never reported as "no readable patients"
     * @since 2026-11-12
     */
    Map<Integer, String> getReadableDemographicFormattedNames(LoggedInInfo loggedInInfo,
                                                            Collection<Integer> demographicIds);

    /**
     * Bulk-loads the {@link Demographic} entities for those patients the caller may read, without
     * triggering per-patient MRP or next-appointment enrichment queries.
     *
     * <p>Each patient's read access is evaluated via
     * {@link SecurityInfoManager#getReadableDemographicIds(LoggedInInfo, Collection)}. Patients the
     * caller may not read and non-positive / {@code null} IDs are omitted from the returned map.</p>
     *
     * @param loggedInInfo LoggedInInfo current user and session
     * @param demographicIds Collection&lt;Integer&gt; patient IDs; {@code null} and non-positive IDs are ignored
     * @return Map&lt;Integer, Demographic&gt; map keyed by {@code demographicNo} for readable patients that exist
     * @since 2026-12-25
     */
    Map<Integer, Demographic> getReadableDemographicsByIds(LoggedInInfo loggedInInfo,
                                                           Collection<Integer> demographicIds);

    public String getDemographicEmail(LoggedInInfo loggedInInfo, Integer demographicId);


    public List<Demographic> searchDemographicByName(LoggedInInfo loggedInInfo, String searchString, int startIndex,
                                                     int itemsToReturn);

    public List<Demographic> getActiveDemographicAfter(LoggedInInfo loggedInInfo, Date afterDateExclusive);

    public List<DemographicExt> getDemographicExts(LoggedInInfo loggedInInfo, Integer id);

    public DemographicExt getDemographicExt(LoggedInInfo loggedInInfo, Integer demographicNo,
                                            DemographicExt.DemographicProperty key);

    public DemographicExt getDemographicExt(LoggedInInfo loggedInInfo, Integer demographicNo, String key);

    public DemographicCust getDemographicCust(LoggedInInfo loggedInInfo, Integer id);

    /**
     * Saves a patient's custom fields, archiving the stored ones first when they differ, as one
     * transaction. {@code demoCust} must be the caller's own copy, not the row
     * {@link #getDemographicCust} returned changed in place.
     *
     * @param loggedInInfo {@link LoggedInInfo} the acting provider
     * @param demoCust {@link DemographicCust} the custom fields to save
     * @throws IllegalArgumentException if {@code demoCust} is the stored row itself, changed in place
     */
    public void createUpdateDemographicCust(LoggedInInfo loggedInInfo, DemographicCust demoCust);

    public List<DemographicContact> getDemographicContacts(LoggedInInfo loggedInInfo, Integer id, String category);

    public List<DemographicContact> getDemographicContacts(LoggedInInfo loggedInInfo, Integer id);

    public List<Provider> getDemographicMostResponsibleProviders(LoggedInInfo loggedInInfo, int demographicNo);

    public List<Demographic> getDemographicsNameRangeByProvider(LoggedInInfo loggedInInfo, Provider provider,
                                                                String regex);

    public List<Demographic> getDemographicsByProvider(LoggedInInfo loggedInInfo, Provider provider);

    public void createDemographic(LoggedInInfo loggedInInfo, Demographic demographic, Integer admissionProgramId);

    /**
     * Updates a patient as one transaction: the archive copy of the stored row, the patient row,
     * its extensions and their archive copies are saved all together or not at all. Joins the
     * caller's transaction when there is one.
     *
     * <p>Every extension is saved under this patient, and a stored extension (one with an id) must
     * already be this patient's; otherwise the update is refused before anything is written.</p>
     *
     * @param loggedInInfo {@link LoggedInInfo} the acting provider
     * @param demographic {@link Demographic} the patient's new values, with optional extras
     * @throws IllegalArgumentException if the birth date cannot be parsed or the patient does not exist
     * @throws DemographicExtensionNotFoundException if an extension names a stored row that is not this patient's
     */
    public void updateDemographic(LoggedInInfo loggedInInfo, Demographic demographic);

    public Demographic findExactMatchToDemographic(LoggedInInfo loggedInInfo, Demographic demographic);

    public List<Demographic> findFuzzyMatchToDemographic(LoggedInInfo loggedInInfo, Demographic demographic);

    public void addDemographic(LoggedInInfo loggedInInfo, Demographic demographic);

    public void createExtension(LoggedInInfo loggedInInfo, DemographicExt ext);

    public void updateExtension(LoggedInInfo loggedInInfo, DemographicExt ext);

    public void archiveExtension(DemographicExt ext);

    public void createUpdateDemographicContact(LoggedInInfo loggedInInfo, DemographicContact demoContact);

    public void deleteDemographic(LoggedInInfo loggedInInfo, Demographic demographic);

    public void deleteExtension(LoggedInInfo loggedInInfo, DemographicExt ext);

    public void mergeDemographics(LoggedInInfo loggedInInfo, Integer parentId, List<Integer> children);

    public void unmergeDemographics(LoggedInInfo loggedInInfo, Integer parentId, List<Integer> children);

    public Long getActiveDemographicCount(LoggedInInfo loggedInInfo);

    public List<Demographic> getActiveDemographics(LoggedInInfo loggedInInfo, int offset, int limit);

    public List<DemographicMerged> getMergedDemographics(LoggedInInfo loggedInInfo, Integer parentId);


    public String getDemographicWorkPhoneAndExtension(LoggedInInfo loggedInInfo, Integer demographicNo);

    public List<Demographic> searchDemographicsByAttributes(LoggedInInfo loggedInInfo, String hin, String firstName,
                                                            String lastName, Gender gender, Calendar dateOfBirth, String city, String province, String phone,
                                                            String email, String alias, int startIndex, int itemsToReturn);

    public List<String> getPatientStatusList();

    public List<String> getRosterStatusList();

    public List<DemographicSearchResult> searchPatients(LoggedInInfo loggedInInfo,
                                                        DemographicSearchRequest searchRequest, int startIndex, int itemsToReturn);

    public int searchPatientsCount(LoggedInInfo loggedInInfo, DemographicSearchRequest searchRequest);

    public List<Integer> getAdmittedDemographicIdsByProgramAndProvider(LoggedInInfo loggedInInfo, Integer programId,
                                                                       String providerNo);


    public List<Demographic> getDemographics(LoggedInInfo loggedInInfo, List<Integer> demographicIds);

    public List<Demographic> searchDemographic(LoggedInInfo loggedInInfo, String searchStr);

    public List<Demographic> getActiveDemosByHealthCardNo(LoggedInInfo loggedInInfo, String hcn, String hcnType);

    public List<Integer> getMergedDemographicIds(LoggedInInfo loggedInInfo, Integer demographicNo);

    public List<Demographic> getDemosByChartNo(LoggedInInfo loggedInInfo, String chartNo);

    public List<Demographic> searchByHealthCard(LoggedInInfo loggedInInfo, String hin);

    public Demographic getDemographicByNamePhoneEmail(LoggedInInfo loggedInInfo, String firstName, String lastName,
                                                      String hPhone, String wPhone, String email);

    public List<Demographic> getDemographicWithLastFirstDOB(LoggedInInfo loggedInInfo, String lastname,
                                                            String firstname, String year_of_birth, String month_of_birth, String date_of_birth);

    public List<Integer> getDemographicNumbersByMidwifeNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String midwifeNumber,
            final String lastNameRegex);

    public List<Integer> getDemographicNumbersByNurseNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String nurseNumber,
            final String lastNameRegex);

    public List<Integer> getDemographicNumbersByResidentNumberAndDemographicLastNameRegex(
            LoggedInInfo loggedInInfo,
            final String residentNumber,
            final String lastNameRegex);

    public List<DemographicExt> getMultipleMidwifeForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String midwifeNumber);

    public List<DemographicExt> getMultipleNurseForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String nurseNumber);

    public List<DemographicExt> getMultipleResidentForDemographicNumbersByProviderNumber(
            LoggedInInfo loggedInInfo,
            final Collection<Integer> demographicNumbers,
            final String residentNumber);

    public void updatePatientConsent(LoggedInInfo loggedInInfo, int demographic_no, String consentType,
                                     boolean consented);

    public List<DemographicContact> findSDMByDemographicNo(LoggedInInfo loggedInInfo, int demographicNo);

    public boolean isPatientConsented(LoggedInInfo loggedInInfo, int demographic_no, String consentType);

    void checkPrivilege(LoggedInInfo loggedInInfo, String privilege);

    void checkPrivilege(LoggedInInfo loggedInInfo, String privilege, int demographicNo);

    public List<DemographicContact> getHealthCareTeam(LoggedInInfo loggedInInfo, Integer demographicNo);

    public List<Object[]> getArchiveMeta(LoggedInInfo loggedInInfo, Integer demographicNo);

    public DemographicContact getMostResponsibleProviderFromHealthCareTeam(LoggedInInfo loggedInInfo,
                                                                           Integer demographicNo);

    public DemographicContact getHealthCareMemberbyRole(LoggedInInfo loggedInInfo, Integer demographicNo, String role);

    public DemographicContact getHealthCareMemberbyId(LoggedInInfo loggedInInfo, Integer demographicContactId);

    public List<DemographicContact> getPersonalEmergencyContacts(LoggedInInfo loggedInInfo, Integer demographicNo);

    public DemographicContact getPersonalEmergencyContactById(LoggedInInfo loggedInInfo, Integer demographicContactId);

    public List<DemographicContact> getEmergencyContacts(LoggedInInfo loggedInInfo, Integer demographicNo);

    public Provider getMRP(LoggedInInfo loggedInInfo, Integer demographicNo);

    public Provider getMRP(LoggedInInfo loggedInInfo, Demographic demographic);

    public String getNextAppointmentDate(LoggedInInfo loggedInInfo, Integer demographicNo);

    public String getNextAppointmentDate(LoggedInInfo loggedInInfo, Demographic demographic);

    // --- DTO projection methods ---

    /**
     * Returns a lightweight demographic header for encounter/chart display.
     * Includes pre-joined provider name. Enforces read privilege check.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param demographicId Integer the patient demographic number
     * @return DemographicHeaderDTO the header data, or null if not found
     * @throws RuntimeException if the logged-in user lacks read privilege on _demographic
     * @since 2026-04-11
     */
    public DemographicHeaderDTO getDemographicHeader(LoggedInInfo loggedInInfo, Integer demographicId);

    /**
     * Searches demographics by name and returns lightweight list item DTOs.
     * Enforces read privilege check. Results are restricted to the logged-in
     * provider's program domain.
     *
     * @param loggedInInfo LoggedInInfo the logged-in user context
     * @param searchString String the name search string in "lastName" or "lastName,firstName" format
     * @param startIndex int starting position for pagination
     * @param itemsToReturn int maximum number of results to return
     * @return List of DemographicListItemDTO matching the search within the provider's domain
     * @throws RuntimeException if the logged-in user lacks read privilege on _demographic
     * @since 2026-04-11
     */
    public List<DemographicListItemDTO> searchDemographicDTOs(LoggedInInfo loggedInInfo, String searchString,
                                                              int startIndex, int itemsToReturn);
}
