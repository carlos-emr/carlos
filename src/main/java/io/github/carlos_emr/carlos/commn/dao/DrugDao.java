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
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.dto.DrugListItemDTO;

public interface DrugDao extends AbstractDao<Drug>, CdsExportPatientTableReadDao {

    /**
     * Scalar discovery for authorized export; callers own a short read-only transaction. One row
     * is a prescription's id, its drug catalogue id and its DIN, for every prescription of the
     * chart: no count of prescriptions holds a patient or stops an export.
     */
    java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportDrugReferenceInputDto>
            readCdsExportDrugReferenceInputs(int patient);

    public boolean addNewDrug(Drug d);

    /**
     * Reads a drug and locks its row until the transaction ends.
     *
     * @return {@code null} if there is no such drug
     */
    Drug findForUpdate(int drugId);

    /** Atomically archives an active drug owned by the patient; returns one only to the winning request. */
    int archiveIfActive(int drugId, int demographicNo, String reason, Date archivedDate);

    /**
     * As {@link #archiveIfActive(int, int, String, Date)}, but records {@code archivedDate} as the
     * archive time and {@code updatedAt} as the row's last update. A replaced prescription is
     * archived at its replacement's creation time (issue #6480), while {@code lastUpdateDate}
     * keeps the real write time because "changed since" sync queries read it as a watermark.
     */
    int archiveIfActive(int drugId, int demographicNo, String reason, Date archivedDate, Date updatedAt);

    /**
     * Shows a drug of the patient in the medications of the chart, or hides it there. Changes this one column.
     *
     * @return one, or zero if the patient has no such drug
     */
    int setHideFromCpp(int drugId, int demographicNo, boolean hide);

    /**
     * Gives a drug of the patient another place in the list. Changes this one column.
     *
     * @param from the place where the list shows it
     * @return one, or zero if the drug is not at that place any more
     */
    int movePosition(int drugId, int demographicNo, int from, int to);

    /**
     * Copies active indications and the precision of unchanged dates in the caller's transaction.
     * Missing rows, different patients, and different products leave the replacement untouched.
     *
     * @param sourceId int identifier of the original prescription
     * @param replacementId int identifier of the newly persisted replacement for the same patient and product
     * @param sameWrittenDate boolean whether to retain the written date's recorded precision
     * @param sameStartDate boolean whether to retain the start date's recorded precision
     */
    void copyVersionDetails(int sourceId, int replacementId, boolean sameWrittenDate, boolean sameStartDate);

    public List<Drug> findByPrescriptionId(Integer prescriptionId);

    public List<Drug> findByDemographicId(Integer demographicId);

    public List<Drug> findByDemographicId(Integer demographicId, Boolean archived);

    public List<Drug> findByScriptNo(Integer scriptNo, Boolean archived);

    public List<Drug> findByDemographicIdOrderByDate(Integer demographicId, Boolean archived);

    public List<Drug> findByDemographicIdOrderByPositionForExport(Integer demographicId, Boolean archived);

    public List<Drug> findByDemographicIdOrderByPosition(Integer demographicId, Boolean archived);

    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName);

    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName, String brandName);

    public List<Drug> findByDemographicIdSimilarDrugOrderByDate(Integer demographicId, String regionalIdentifier,
                                                                String customName, String brandName, String atc);

    public List<Drug> getUniquePrescriptions(String demographic_no);

    public List<Drug> getPrescriptions(String demographic_no);

    public List<Drug> getPrescriptions(String demographic_no, boolean all);

    public int getNumberOfDemographicsWithRxForProvider(String providerNo, Date startDate, Date endDate,
                                                        boolean distinct);

    public List<Drug> findByDemographicIdUpdatedAfterDate(Integer demographicId, Date updatedAfterThisDate);

    public List<Drug> findByAtc(String atc);

    public List<Drug> findByAtc(List<String> atc);

    public List<Drug> findByDemographicIdAndAtc(int demographicNo, String atc);

    public List<Drug> findByDemographicIdAndRegion(int demographicNo, String regionalIdentifier);

    public List<Drug> findByDemographicIdAndDrugId(int demographicNo, Integer drugId);

    /** Selected prescription rows belonging to this patient, including their archived history. */
    List<Drug> findSelectedForPatient(int demographicNo, Collection<Integer> drugIds);

    public List<Object[]> findDrugsAndPrescriptions(int demographicNo);

    public List<Object[]> findDrugsAndPrescriptionsByScriptNumber(int scriptNumber);

    /** Loads a script only when both its prescription and drug rows belong to the patient. */
    public List<Object[]> findDrugsAndPrescriptionsByScriptNumber(int scriptNumber, int demographicNo);

    public int getMaxPosition(int demographicNo);

    public Drug findByEverything(String providerNo, int demographicNo, Date rxDate, Date endDate, Date writtenDate,
                                 String brandName, String gcn_SEQNO, String customName, float takeMin, float takeMax, String frequencyCode,
                                 String duration, String durationUnit, String quantity, String unitName, int repeat, Date lastRefillDate,
                                 boolean nosubs, boolean prn, String escapedSpecial, String outsideProviderName, String outsideProviderOhip,
                                 boolean customInstr, Boolean longTerm, boolean customNote, Boolean pastMed,
                                 Boolean patientCompliance, String specialInstruction, String comment, boolean startDateUnknown);

    public List<Object[]> findByParameter(String parameter, String value, int patient, String provider);

    public List<Drug> findByRegionBrandDemographicAndProvider(String regionalIdentifier, String brandName,
                                                              int demographicNo, String providerNo);

    public Drug findByBrandNameDemographicAndProvider(String brandName, int demographicNo, String providerNo);

    public Drug findByCustomNameDemographicIdAndProviderNo(String customName, int demographicNo, String providerNo);

    public Integer findLastNotArchivedId(String brandName, String genericName, int demographicNo);

    public Drug findByDemographicIdRegionalIdentifierAndAtcCode(String atcCode, String regionalIdentifier,
                                                                int demographicNo);


    public List<Integer> findDemographicIdsUpdatedAfterDate(Date updatedAfterThisDate);

    public List<Drug> findLongTermDrugsByDemographic(Integer demographicId);

    /**
     * Returns lightweight drug DTOs for a demographic, ordered by date descending.
     * Uses JPQL constructor expression projection (20 fields vs 101 on entity).
     *
     * @param demographicId Integer the patient demographic number
     * @return List of DrugListItemDTO for the patient's prescriptions
     * @since 2026-04-11
     */
    public List<DrugListItemDTO> findDrugDTOsByDemographicId(Integer demographicId);
}
