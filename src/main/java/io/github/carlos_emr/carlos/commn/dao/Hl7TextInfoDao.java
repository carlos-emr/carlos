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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.commn.dao;


import java.util.Collection;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;

public interface Hl7TextInfoDao extends AbstractDao<Hl7TextInfo>, CdsExportPatientTableReadDao {

    /**
     * Most recent lab IDs and statuses, bounded and ordered by lab number descending.
     * @param limit int maximum number of rows
     * @return List&lt;LabStatus&gt; recent lab IDs and trimmed statuses, SQL NULL as empty text
     */
    List<LabStatus> findRecentLabStatuses(int limit);

    /**
     * Preserves MariaDB LOW_PRIORITY update semantics without exposing JDBC to handlers.
     * @param labNumber int lab identifier to update
     * @param status String replacement result status
     */
    void updateResultStatusLowPriority(int labNumber, String status);

    /**
     * Recent lab status projection.
     * @param labNumber int lab identifier
     * @param resultStatus String trimmed status, empty for SQL NULL
     */
    record LabStatus(int labNumber, String resultStatus) { }

    public List<Hl7TextInfo> findAll();

    public Hl7TextInfo findLabId(int labId);

    public List<Hl7TextInfo> findByHealthCardNo(String hin);

    public List<Hl7TextInfo> searchByAccessionNumber(String acc);

    public List<Hl7TextInfo> searchByAccessionNumber(String acc1, String acc2);

    public List<Hl7TextInfo> searchByAccessionNumberOrderByObrDate(String accessionNumber);

    /**
     * Reports of one observation time and patient surname, for a feed without a lasting accession number.
     *
     * @param obrDate the time as it is stored, {@code yyyy-MM-dd HH:mm:ss}
     * @param lastName the surname as the message sent it
     * @return the matching reports of every feed, in no particular order
     */
    List<Hl7TextInfo> findByObrDateAndLastName(String obrDate, String lastName);

    /**
     * The earlier reports whose labels a new report of the same accession inherits.
     *
     * <p>For any feed but ExcellerisON this is every non-Ontario report of the accession, as before.
     * For ExcellerisON only reports of the same feed, sending facility and patient health number
     * qualify (the number compared as {@link LabRoutingLookupDao#hl7HealthNumber} normalizes it, so
     * a version code is ignored): an Ontario accession is unique only within its facility, and a
     * label is never carried to another patient's report.</p>
     *
     * @param accession the accession number; blank or null yields an empty list
     * @param feed the new report's message type, e.g. {@code ExcellerisON}
     * @param facility the sending facility; required for ExcellerisON
     * @param healthNumber the patient's health number as the message sent it; required for ExcellerisON
     * @return the matching reports, newest OBR date first; empty when there is no history or a
     *         required ExcellerisON identity value is missing
     */
    List<Hl7TextInfo> findLabelHistory(String accession, String feed, String facility, String healthNumber);

    public Hl7TextInfo findLatestVersionByAccessionNumberOrFillerNumber(
            String acc, String fillerNumber);

    public List<Hl7TextMessageInfo> getMatchingLabs(String hl7msg);

    public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo(String accession);

    record GdmlDelivery(String encodedMessage, String observationDate) { }

    /** Stored parts of one patient's report, oldest delivery first. A later part can have an earlier collection time. */
    List<GdmlDelivery> findGdmlHistory(String accession, String facility, String healthNumber, Integer selectedLab);

    public List<Hl7TextInfo> getAllLabsByLabNumberResultStatus();

    public void updateResultStatusByLabId(String resultStatus, int labNumber);

    public void createUpdateLabelByLabNumber(String label, int lab_no);

    public List<Hl7TextInfo> findByLabId(Integer labNo);

    public List<Object[]> findByLabIdViaMagic(Integer labNo);

    /** Earlier BioTest parts in observation order, restricted to the patient-checked chain. */
    List<String> findEarlierBioTestMessages(int selected, List<Integer> versionIds);

    /** A lightweight history row. The group key uses the database's accession collation. */
    record VersionCandidate(int labNumber, String obrDate, Long accessionGroup,
                            String healthNumber, String sendingFacility) {
        @Override
        public String toString() {
            return "VersionCandidate[labNumber=" + labNumber + "]";
        }
    }

    /**
     * Fetches each candidate once per batch in the same order as findByLabIdViaMagic.
     * Only for ordinary feeds, never those with their own matching rules.
     */
    List<VersionCandidate> findVersionCandidatesByLabIds(Collection<Integer> labNos);

    /** The chart only collapses visible versions. Group by database equality, including collation. */
    record ChartVersion(Hl7TextInfo info, Long feedGroup, Long accessionCount, Long fillerCount) { }

    /**
     * Read chart rows in display chain order. The feed group, accession count and filler
     * count cover only the supplied visible IDs. A count of one says nothing about hidden
     * siblings, so these rows cannot establish a complete history for filing.
     *
     * @param visibleIds {@code Collection<Integer>} of visible HL7 report numbers
     * @return {@code List<ChartVersion>} with one entry per matching information row
     * @since 2026-12-29
     */
    List<ChartVersion> findChartVersions(Collection<Integer> visibleIds);

    /** Reports with multiple nonempty accession rows require the original per-report join. */
    List<Integer> findLabIdsWithMultipleVersionRows(Collection<Integer> labNos);

    public List<Object[]> findByDemographicId(Integer demographicNo);

    /**
     * Returns matching rows in descending lab number order. Null or empty input
     * returns an empty list without querying the database.
     */
    public List<Hl7TextInfo> findByLabIdList(List<Integer> labIds);

    /**
     * Returns pairs of Hl7TextInfo and ProviderLabRoutingModel for the unpaged listing.
     * As in the paged listing, provider -1 and status U mean no filter on that field.
     */
    public List<Object[]> findLabsViaMagic(String status, String providerNo, String patientFirstName,
                                           String patientLastName, String patientHealthNumber);

    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName,
                                                 String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                 Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider,
                                                 boolean patientSearch);

    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName,
                                                 String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                 Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch,
                                                 Date startDate, Date endDate);

    /**
     * As above, additionally keeping only routing rows changed at or after {@code acknowledgedSince}.
     *
     * <p>The bound is the routing row's own {@code timestamp}: acknowledging a lab stamps it, so
     * paired with the acknowledged status it selects what was acknowledged since then, however old
     * the result itself is. The Inbox Hub toolbar uses it to list today's acknowledgements without
     * paging in the provider's whole acknowledged history.
     *
     * <p>{@code updateReportStatus} restamps the row on every write, so a comment saved today on a
     * result acknowledged earlier (or acknowledging it again) also lists it: the bound follows the
     * acknowledgement time the lab display shows. Other routing updates either move the row out
     * of the acknowledged status or write its loaded timestamp back on merge, which keeps the
     * column's {@code ON UPDATE} default from firing.
     *
     * @param acknowledgedSince inclusive lower bound on the routing row's timestamp, or null for none
     */
    public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName,
                                                 String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page,
                                                 Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch,
                                                 Date startDate, Date endDate, Date acknowledgedSince);

    public List<Object> findDisciplines(Integer labid);

    public List<Hl7TextInfo> findByFillerOrderNumber(String fillerOrderNum);

    /** Of the given reports, those stored more than once or sharing their accession with another stored report. */
    List<Integer> findLabIdsWithRelatedRows(Collection<Integer> labNos);
}
