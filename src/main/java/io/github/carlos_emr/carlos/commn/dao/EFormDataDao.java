/**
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

import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import io.github.carlos_emr.carlos.commn.model.EFormData;

public interface EFormDataDao extends AbstractDao<EFormData> {

    /**
     * Saved copies in ascending chart order. As in MariaDB, a missing date or time
     * precedes a known one. The saved id breaks ties, including two null timestamps.
     */
    Comparator<EFormData> CHART_ORDER = Comparator
            .comparing(EFormData::getFormDate, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(EFormData::getFormTime, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(EFormData::getId);

    List<EFormListingRow> findLegacyPatientFormsInGroup(Boolean current, int demographicNo, String group, String sort);

    public static final String SORT_NAME = "form_name";
    public static final String SORT_SUBJECT = "subject";

    public List<EFormData> findByDemographicId(Integer demographicId);

    public List<EFormData> findByDemographicIdSinceLastDate(Integer demographicId, Date lastDate);

    public List<Integer> findDemographicIdSinceLastDate(Date lastDate);

    public EFormData findByFormDataId(Integer formDataId);

    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current);

    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current, int startIndex,
                                                      int numToReturn);

    public List<EFormData> findByDemographicIdCurrentAttachedToConsult(String consultationId);

    public List<EFormData> findByDemographicIdCurrentAttachedToEForm(String fdid);

    public List<EFormData> findByDemographicIdCurrent(Integer demographicId, Boolean current, int startIndex,
                                                      int numToReturn, String sortBy);

    public List<Map<String, Object>> findByDemographicIdCurrentNoData(Integer demographicId, Boolean current);

    public List<EFormData> findPatientIndependent(Boolean current);

    public List<EFormData> findByFormId(Integer formId);

    public List<Integer> findDemographicNosByFormId(Integer formId);

    public List<Integer> findAllFdidByFormId(Integer formId);

    /**
     * The id, patient, date, time and provider of every current instance of an eForm, for the EForm Report Tool.
     * Instances deleted from the chart are left out.
     */
    public List<Object[]> findMetaFieldsByFormId(Integer formId);

    public List<Integer> findAllCurrentFdidByFormId(Integer formId);

    public List<EFormData> findByFormIdProviderNo(List<String> providerNo, Integer formId);

    public List<EFormData> findByDemographicIdAndFormName(Integer demographicNo, String formName);

    public List<EFormData> findByDemographicIdAndFormId(Integer demographicNo, Integer fid);

    public List<EFormData> findByFidsAndDates(TreeSet<Integer> fids, Date dateStart, Date dateEnd);

    /**
     * Finds current field-note IDs for one resident without loading other residents' values.
     *
     * @param fids selected field-note template IDs
     * @param dateStart inclusive start of the report interval
     * @param dateEnd exclusive end of the report interval
     * @param residentId resident recorded in the note's residentId value
     * @return distinct matching IDs; empty for missing/empty templates, a null/blank resident,
     *         or no matches; never null
     */
    List<Integer> findFieldNoteIdsForResident(TreeSet<Integer> fids, Date dateStart, Date dateEnd, String residentId);

    public List<EFormData> findByFdids(List<Integer> ids);

    public boolean isLatestShowLatestFormOnlyPatientForm(Integer fdid);

    /**
     * Returns the set of latest current {@code fdid} values (one per template {@code fid},
     * ordered by {@link #CHART_ORDER}) for all {@code showLatestFormOnly} eForms of the given
     * patient, using a metadata-only projection that avoids loading {@code formData} HTML CLOBs.
     * Like the chart's own list ({@link #findByDemographicIdCurrent(Integer, Boolean)}), it leaves out
     * patient-independent copies: a newer one must not hide the copy the chart does list.
     *
     * @param demographicId Integer patient demographic number
     * @return Set of latest winning {@code fdid} values
     */
    java.util.Set<Integer> findLatestShowLatestFormOnlyIds(Integer demographicId);

    public List<EFormData> getFormsSameFidSamePatient(Integer fdid);

    public List<Integer> findemographicIdSinceLastDate(Date lastDate);

    public List<EFormData> findInGroups(Boolean status, int demographicNo, String groupName, String sortBy, int offset,
                                        int numToReturn, List<String> eformPerms);

    public Integer getLatestFdid(Integer fid, Integer demographicNo);

    public List<Integer> getDemographicNosMissingVarName(int fid, String varName);

    public List<String> getProvidersForEforms(Collection<Integer> fdidList);

    public Date getLatestFormDateAndTimeForEforms(Collection<Integer> fdidList);

    /**
     * Returns the subset of {@code fdids} whose {@code eform_data.demographic_no} is the given
     * patient. Used as an ownership check before a browser-supplied eForm id is attached to, or
     * sent out with, that patient's referral.
     *
     * @param demographicNo the patient that must own the eForms; {@code null} yields an empty list
     * @param fdids candidate eForm data ids; {@code null} or empty yields an empty list without querying
     * @return the owned fdids; never {@code null}
     * @since 2026-09-24
     */
    public List<Integer> findFdidsForDemographic(Integer demographicNo, Collection<Integer> fdids);

    /** Locks the patient row until the caller's write transaction completes the browser or REST save.
     * @param demographicNo patient whose form is being saved */
    void lockPatientForSave(int demographicNo);

    /** Locks the source patient before the instance, throughout the caller's revision transaction.
     * @param fdid saved instance to revise */
    void lockPatientForRevision(int fdid);

    /** Reads the latest current instance in chart order while holding the patient lock in the same write transaction.
     * @param demographicNo patient whose chart is locked
     * @param fid template identifier
     * @return latest current instance id, or null when there are no current rows */
    Integer latestCurrentIdForUpdate(int demographicNo, int fid);

    EFormData lockForAttachmentSync(Integer id);

    /** Retires only the current row, leaving a concurrent revision and its predecessor intact.
     * @param fdid instance shown in the browser
     * @return false if the row is missing or already retired */
    boolean retireCurrent(int fdid);

    /** Restores a soft deletion under the same row lock as revision and attachment changes.
     * @param fdid requested instance
     * @return false if absent, replaced or linked to an invalid eForm revision chain */
    boolean restoreDeleted(int fdid);

}
