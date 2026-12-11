/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.PMmodule.web.formbean.ClientSearchFormBean;
import io.github.carlos_emr.carlos.commn.Gender;
import io.github.carlos_emr.carlos.commn.dao.projection.FluReportDemographicRow;
import io.github.carlos_emr.carlos.commn.dao.projection.DemographicName;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeSearch;
import io.github.carlos_emr.carlos.demographic.data.DemographicListSearch;
import io.github.carlos_emr.carlos.demographic.dto.DemographicHeaderDTO;
import io.github.carlos_emr.carlos.demographic.dto.DemographicListItemDTO;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchRequest;
import io.github.carlos_emr.carlos.webserv.rest.to.model.DemographicSearchResult;
import org.springframework.context.ApplicationEventPublisher;

/**
 *
 */
public interface DemographicDao {

    record LabPatientChoice(String id, String firstName, String lastName, String rosterStatus,
            String patientStatus, String sex, String chartNo, String year, String month, String day, String providerNo) { }

    List<LabPatientChoice> findLabPatientChoices(String mode, String keyword, String sort, int offset, int limit);
    /** Read-only export projection; caller owns a bounded consistent transaction and current access checks. */
    List<io.github.carlos_emr.carlos.commn.dto.CdsExportSelectionRowDto> findCdsExportRosterAfter(
            List<String> physicianNos, Integer afterDemographicNo, int limit);

    /** Exact selected-patient projection; missing IDs remain visible as a short result, never a substitute patient. */
    List<io.github.carlos_emr.carlos.commn.dto.CdsExportSelectionRowDto> findCdsExportSelectedPatients(
            List<Integer> demographicNos);

    /** Raw scalar row, without model/UI defaults. Caller supplies current authorization and the patient read snapshot. */
    io.github.carlos_emr.carlos.commn.dto.CdsExportDemographicRowDto findCdsExportRawDemographic(int demographicNo);

    /** Ordered actual JDBC column recipe for reproducing an existing native receipt; empty means unavailable. */
    default java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() { return java.util.List.of(); }

    /** Exact source metadata under the same read-only patient transaction, pinned until its completion. */
    io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportDemographicSchema();

    /** Maximum number of patient search results returned in one request. */
    int MAX_SEARCH_RESULT_SIZE = 500;

    public List<Integer> getMergedDemographics(Integer demographicNo);

    public Demographic getDemographic(String demographic_no);

    public List getDemographics();

    public List<Demographic> getDemographics(List<Integer> demographicIds);

    public Long getActiveDemographicCount();

    public List<Demographic> getActiveDemographics(final int offset, final int limit);

    /** Bounded identifier-only scan used to count authorized active patients. */
    default List<Integer> getActiveDemographicIds(int offset, int limit) {
        return getActiveDemographics(offset, limit).stream().map(Demographic::getDemographicNo).toList();
    }

    public Demographic getDemographicById(Integer demographic_id);

    /** Reads only ID and name columns, in batches of at most 500 distinct IDs. */
    List<DemographicName> getDemographicNames(Collection<Integer> demographicIds);

    public List<Demographic> getDemographicByProvider(String providerNo);

    public List<Demographic> getDemographicByProvider(String providerNo, boolean onlyActive);

    public List<Integer> getDemographicNosByProvider(String providerNo, boolean onlyActive);


    public List getActiveDemographicByProgram(int programId, Date dt, Date defdt);

    public List<Demographic> getActiveDemosByHealthCardNo(String hcn, String hcnType);

    public Set getArchiveDemographicByProgramOptimized(int programId, Date dt, Date defdt);

    public List getProgramIdByDemoNo(Integer demoNo);

    public void clear();

    public List getDemoProgram(Integer demoNo);

    public List getDemoProgramCurrent(Integer demoNo);

    public List<Integer> getDemographicIdsAdmittedIntoFacility(int facilityId);

    public List<Demographic> searchDemographic(String searchStr);

    public List<Demographic> searchDemographicByNameString(String searchString, int startIndex, int itemsToReturn);

    public List<Demographic> searchDemographicByName(String searchStr, int limit, int offset, String providerNo,
                                                     boolean outOfDomain);

    /**
     * Whether one patient's last name begins with the given text, compared as
     * {@link #searchDemographicByName(String, int, int, String, boolean)} compares a last name:
     * {@code lastName LIKE text%} under the column's collation, so case and accents count as
     * they do there. As there, the text is not escaped: a caller passes text without {@code %}
     * or {@code _}.
     *
     * @param demographicNo Integer the patient
     * @param lastNameStart String the start of the last name; surrounding spaces are ignored
     * @return boolean {@code true} when the patient exists and the name begins with the text
     * @since 2026-12-08
     */
    boolean isLastNameStartingWith(Integer demographicNo, String lastNameStart);

    public List<Demographic> searchDemographicByNameAndNotStatus(String searchStr, List<String> statuses, int limit,
                                                                 int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByNameAndStatus(String searchStr, List<String> statuses, int limit,
                                                              int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByName(String searchStr, int limit, int offset, String orderBy,
                                                     String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByNameAndNotStatus(String searchStr, List<String> statuses, int limit,
                                                                 int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByNameAndStatus(String searchStr, List<String> statuses, int limit,
                                                              int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByNameAndStatus(String searchStr, List<String> statuses, int limit,
                                                              int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByNameAndStatus(String searchStr, List<String> statuses, int limit,
                                                              int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses,
                                                              boolean ignoreMerged);

    /** Returns merge-page results with domain filtering and stable ordering before pagination. */
    List<Demographic> searchForMerge(DemographicMergeSearch search, String providerNo, boolean outOfDomain);

    /** Returns current patients in database order, including one possible lookahead row beyond the page limit. */
    List<Demographic> searchForPatientList(DemographicListSearch search, String providerNo, boolean outOfDomain);

    public List<Demographic> searchMergedDemographicByName(String searchStr, int limit, int offset, String providerNo,
                                                           boolean outOfDomain);

    /**
     * Searches demographics by date of birth.
     *
     * <p>All {@code searchDemographicByDOB*} and {@code searchMergedDemographicByDOB} overloads share
     * one keyword grammar, parsed by {@link io.github.carlos_emr.carlos.demographic.data.DobSearchPattern}:
     * {@code YYYY}, {@code YYYY-MM} or {@code YYYY-MM-DD}, with {@code %} allowed as a whole-segment
     * wildcard (for example {@code 1975-%-05}). A keyword outside that grammar returns an empty list,
     * never {@code null}.</p>
     */
    public List<Demographic> searchDemographicByDOB(String dobStr, int limit, int offset, String providerNo,
                                                    boolean outOfDomain);

    public List<Demographic> searchDemographicByDOBWithMerged(String dobStr, int limit, int offset, String providerNo,
                                                              boolean outOfDomain);

    public List<Demographic> getByHinAndGenderAndDobAndLastName(String hin, String gender, String dob, String lastName);

    public List<Demographic> searchDemographicByDOBAndNotStatus(String dobStr, List<String> statuses, int limit,
                                                                int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByDOBAndStatus(String dobStr, List<String> statuses, int limit,
                                                             int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByDOB(String dobStr, int limit, int offset, String orderBy,
                                                    String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByDOBAndNotStatus(String dobStr, List<String> statuses, int limit,
                                                                int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByDOBAndStatus(String dobStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByDOBAndStatus(String dobStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByDOBAndStatus(String dobStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses,
                                                             boolean ignoreMerged);

    public List<Demographic> searchMergedDemographicByDOB(String dobStr, int limit, int offset, String providerNo,
                                                          boolean outOfDomain);

    public List<Demographic> searchDemographicByPhone(String phoneStr, int limit, int offset, String providerNo,
                                                      boolean outOfDomain);

    public List<Demographic> searchDemographicByPhoneAndNotStatus(String phoneStr, List<String> statuses, int limit,
                                                                  int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByPhoneAndStatus(String phoneStr, List<String> statuses, int limit,
                                                               int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByPhone(String phoneStr, int limit, int offset, String orderBy,
                                                      String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByPhoneAndNotStatus(String phoneStr, List<String> statuses, int limit,
                                                                  int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByPhoneAndStatus(String phoneStr, List<String> statuses, int limit,
                                                               int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByPhoneAndStatus(String phoneStr, List<String> statuses, int limit,
                                                               int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByPhoneAndStatus(String phoneStr, List<String> statuses, int limit,
                                                               int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses,
                                                               boolean ignoreMerged);

    public List<Demographic> searchMergedDemographicByPhone(String phoneStr, int limit, int offset, String providerNo,
                                                            boolean outOfDomain);

    public List<Demographic> searchDemographicByHIN(String hinStr);

    public List<Demographic> searchDemographicByHIN(String hinStr, int limit, int offset, String providerNo,
                                                    boolean outOfDomain);

    public List<Demographic> searchDemographicByHINAndNotStatus(String hinStr, List<String> statuses, int limit,
                                                                int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByHINAndStatus(String hinStr, List<String> statuses, int limit,
                                                             int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByHIN(String hinStr, int limit, int offset, String orderBy,
                                                    String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByHINAndNotStatus(String hinStr, List<String> statuses, int limit,
                                                                int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByHINAndStatus(String hinStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByHINAndStatus(String hinStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByHINAndStatus(String hinStr, List<String> statuses, int limit,
                                                             int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses,
                                                             boolean ignoreMerged);

    public List<Demographic> findByAttributes(
            String hin,
            String firstName,
            String lastName,
            Gender gender,
            Calendar dateOfBirth,
            String city,
            String province,
            String phone,
            String email,
            String alias,
            int startIndex,
            int itemsToReturn);

    public List<Demographic> findByAttributes(
            String hin,
            String firstName,
            String lastName,
            Gender gender,
            Calendar dateOfBirth,
            String city,
            String province,
            String phone,
            String email,
            String alias,
            int startIndex,
            int itemsToReturn,
            boolean orderByName);

    public List<Demographic> searchMergedDemographicByHIN(String hinStr, int limit, int offset, String providerNo,
                                                          boolean outOfDomain);

    public List<Demographic> searchDemographicByAddress(String addressStr, int limit, int offset, String providerNo,
                                                        boolean outOfDomain);

    public List<Demographic> searchDemographicByAddressAndStatus(String addressStr, List<String> statuses, int limit,
                                                                 int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByAddressAndNotStatus(String addressStr, List<String> statuses, int limit,
                                                                    int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByAddress(String addressStr, int limit, int offset, String orderBy,
                                                        String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByAddressAndStatus(String addressStr, List<String> statuses, int limit,
                                                                 int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByAddressAndNotStatus(String addressStr, List<String> statuses, int limit,
                                                                    int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByAddressAndStatus(String addressStr, List<String> statuses, int limit,
                                                                 int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByAddressAndStatus(String addressStr, List<String> statuses, int limit,
                                                                 int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses,
                                                                 boolean ignoreMerged);

    public List<Demographic> searchDemographicByExtKeyAndValueLike(DemographicExt.DemographicProperty key, String value,
                                                                   int limit, int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndNotStatus(DemographicExt.DemographicProperty key,
                                                                               String value, List<String> statuses, int limit, int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndStatus(DemographicExt.DemographicProperty key,
                                                                            String value, List<String> statuses, int limit, int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLike(DemographicExt.DemographicProperty key, String value,
                                                                   int limit, int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeWithMerged(DemographicExt.DemographicProperty key,
                                                                             String value, int limit, int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndNotStatus(DemographicExt.DemographicProperty key,
                                                                               String value, List<String> statuses, int limit, int offset, String orderBy, String providerNo,
                                                                               boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndStatus(DemographicExt.DemographicProperty key,
                                                                            String value, List<String> statuses, int limit, int offset, String orderBy, String providerNo,
                                                                            boolean outOfDomain);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndStatus(DemographicExt.DemographicProperty key,
                                                                            String value, List<String> statuses, int limit, int offset, String orderBy, String providerNo,
                                                                            boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> searchDemographicByExtKeyAndValueLikeAndStatus(DemographicExt.DemographicProperty key,
                                                                            String value, List<String> statuses, int limit, int offset, String orderBy, String providerNo,
                                                                            boolean outOfDomain, boolean ignoreStatuses, boolean ignoreMerged);

    public List<Demographic> searchMergedDemographicByAddress(String addressStr, int limit, int offset,
                                                              String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNo(String chartNoStr, int limit, int offset, String providerNo,
                                                      boolean outOfDomain);

    public List<Demographic> findDemographicByChartNoAndStatus(String chartNoStr, List<String> statuses, int limit,
                                                               int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNoAndNotStatus(String chartNoStr, List<String> statuses, int limit,
                                                                  int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNo(String chartNoStr, int limit, int offset, String orderBy,
                                                      String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNoAndStatus(String chartNoStr, List<String> statuses, int limit,
                                                               int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNoAndNotStatus(String chartNoStr, List<String> statuses, int limit,
                                                                  int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByChartNoAndStatus(String chartNoStr, List<String> statuses, int limit,
                                                               int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public List<Demographic> findDemographicByDemographicNo(String demographicNoStr, int limit, int offset,
                                                            String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNoAndStatus(String demographicNoStr, List<String> statuses,
                                                                     int limit, int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNoAndNotStatus(String demographicNoStr, List<String> statuses,
                                                                        int limit, int offset, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNo(String demographicNoStr, int limit, int offset,
                                                            String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNoAndStatus(String demographicNoStr, List<String> statuses,
                                                                     int limit, int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNoAndNotStatus(String demographicNoStr, List<String> statuses,
                                                                        int limit, int offset, String orderBy, String providerNo, boolean outOfDomain);

    public List<Demographic> findDemographicByDemographicNoAndStatus(String demographicNoStr, List<String> statuses,
                                                                     int limit, int offset, String orderBy, String providerNo, boolean outOfDomain, boolean ignoreStatuses);

    public void save(Demographic demographic);

    /**
     * Persists a new historical-import patient in the caller's writable transaction.
     * The importer supplies its own durable audit and checkpoint; this operation
     * does not emit registration events or outbound HL7 messages.
     *
     * @param demographic a new patient without an assigned demographic number
     */
    void persistImportedDemographic(Demographic demographic);

    /**
     * Loads the patient row and locks it for update ({@code SELECT ... FOR UPDATE}) until the
     * caller's transaction ends, so a read-compare-write of the record cannot interleave with
     * another save of the same patient. Must be called inside an active transaction.
     *
     * @param demographicNo the patient number
     * @return the locked, managed patient row, or null when it does not exist
     * @since 2026-10-15
     */
    public Demographic findForUpdate(Integer demographicNo);

    /**
     * Fresh current row under a write lock, including when this context already cached it.
     * Existing extension DAOs remain binary compatible and refuse an unsupported safety guarantee.
     */
    default Demographic findFreshForUpdate(Integer demographicNo) {
        throw new UnsupportedOperationException("Fresh locked patient reads are not supported by this DAO");
    }


    /**
     * Locks an existing participant row for a merge inside the caller's transaction.
     * The core implementation uses a scalar primary-key query to avoid eager relationship
     * locks. The compatibility default may also lock eager relationships; extension DAOs
     * should override it with a scalar lock when using concurrent merge operations.
     *
     * @param demographicNo patient number
     * @return whether the patient exists and is locked
     */
    default boolean lockForMerge(Integer demographicNo) {
        return findForUpdate(demographicNo) != null;
    }

    public String getOrderField(String orderBy, boolean nativeQuery);

    public String getOrderField(String orderBy);

    public List<Integer> getDemographicIdsAlteredSinceTime(Date value);

    public List<Integer> getDemographicIdsOpenedChartSinceTime(String value);

    public List<String> getRosterStatuses();

    public List<String> getAllRosterStatuses();

    public List<String> getAllPatientStatuses();

    public List<String> search_ptstatus();

    public List<String> getAllProviderNumbers();

    public boolean clientExists(Integer demographicNo);

    public boolean clientExistsThenEvict(Integer demographicNo);

    public Demographic getClientByDemographicNo(Integer demographicNo);

    public List<Demographic> getClients();

    public List<Demographic> search(ClientSearchFormBean bean, boolean returnOptinsOnly, boolean excludeMerged);

    public List<Demographic> search(ClientSearchFormBean bean);

    /**
     * Searches the filtered client set in ten-row pages, clamping requests beyond its last page.
     * Equal primary sort values use ascending demographic ID as a stable tie breaker.
     *
     * @param bean ClientSearchFormBean the client filters and domain selection
     * @param page int the nonnegative, zero-based page number
     * @param sort int 0/1 for ID, 2 for name, 3 for birth date, 4 for gender description,
     *     5 for chart number, 6 for current-service admission or 7 for health/safety alert presence;
     *     other values fall back to ID
     * @param descending boolean whether to reverse the primary sort
     * @return QueryPage of Demographic containing at most ten rows and the exact filtered total
     * @throws IllegalArgumentException if the executed page query receives a negative page
     * @throws ArithmeticException if the last page or row offset exceeds int capacity
     */
    QueryPage<Demographic> searchClientPage(ClientSearchFormBean bean, int page, int sort, boolean descending);

    public void saveClient(Demographic client);

    // public Map<String, ClientListsReportResults>
    // findByReportCriteria(ClientListsReportFormBean x);

    public List<Demographic> getClientsByChartNo(String chartNo);

    public List<Demographic> getClientsByHealthCard(String num, String type);

    public List<Demographic> searchByHealthCard(String hin, String hcType);

    public List<Demographic> searchByHealthCard(String hin);

    public Demographic getDemographicByNamePhoneEmail(String firstName, String lastName, String hPhone, String wPhone,
                                                      String email);

    public List<Demographic> getDemographicWithLastFirstDOB(String lastname, String firstname, String year_of_birth,
                                                            String month_of_birth, String date_of_birth);

    public List<Demographic> getDemographicWithLastFirstDOBExact(String lastname, String firstname,
                                                                 String year_of_birth, String month_of_birth, String date_of_birth);

    /**
     * Checks whether a demographic record exists with the given first and last name.
     *
     * @param firstName String the patient's first name (exact match)
     * @param lastName String the patient's last name (exact match)
     * @return boolean true if at least one matching record exists, false otherwise
     */
    public boolean existsByFirstAndLastName(String firstName, String lastName);

    public List<Demographic> getDemographicsByHealthNum(String hin);

    public List<Integer> getActiveDemographicIds();

    public List<Integer> getDemographicIds();

    public List<Demographic> getDemographicWithGreaterThanYearOfBirth(int yearOfBirth);

    public List<Demographic> search_catchment(String rosterStatus, int offset, int limit);

    public List<Demographic> findByField(String fieldName, Object fieldValue, String orderBy, int offset);

    // public List<Demographic> findByCriterion(DemographicCriterion c);

    /**
     * Patients eligible for an influenza (G590A/G591A) recall, for the Flu Billing Report.
     *
     * <p>The typed {@link FluReportDemographicRow} return dates from 2026-08-06;
     * before that this returned positional {@code Object[]} rows. The method
     * itself is considerably older.</p>
     *
     * <p>Selects demographics aged 65 or over whose {@code patient_status} is
     * {@code AC} or {@code UHIP} and whose {@code roster_status} is one of
     * {@code RO}, {@code NR}, {@code FS}, {@code RF}, or {@code PL}, ordered by
     * last name. Age is computed in the database against the current date, so
     * results shift as patients cross the age-65 boundary.</p>
     *
     * @param providerNo the demographic's assigned provider to filter on;
     *                   {@code "-1"}, {@code null}, or blank means all providers.
     *                   Surrounding whitespace is trimmed before matching.
     * @return one row per eligible patient, never {@code null}. Every component
     *         is a non-null String — a NULL column arrives as the empty string,
     *         so callers render blanks rather than the literal text "null".
     *         The projection carries no billing data; the claim date per patient
     *         is resolved separately by the report layer.
     */
    public List<FluReportDemographicRow> findDemographicsForFluReport(String providerNo);

    public List<Integer> getActiveDemographicIdsOlderThan(int age);

    public void setApplicationEventPublisher(ApplicationEventPublisher publisher);

    public List<Integer> getDemographicIdsAddedSince(Date value);

    public List<Demographic> getDemographicByRosterStatus(String rosterStatus, String patientStatus);

    public Integer searchPatientCount(LoggedInInfo loggedInInfo, DemographicSearchRequest searchRequest);

    public List<DemographicSearchResult> searchPatients(LoggedInInfo loggedInInfo,
                                                        DemographicSearchRequest searchRequest, int startIndex, int itemsToReturn);


    public List<Integer> getMissingExtKey(String keyName);


    public List<Demographic> getActiveDemographicAfter(Date afterDatetimeExclusive);

    public List<Demographic> findByLastNameAndDob(String lastName, Calendar dateOfBirth);

    public List<Demographic> findByFirstAndLastName(String name, String start, String end);

    public List<Demographic> findByDob(Calendar dateOfBirth, String start, int numToReturn);

    public List<Demographic> findByPhone(String phone, String start, int numToReturn);

    public List<Demographic> findByHin(String hin, String start, int numToReturn);

    /** Exact PHN lookup for lab matching; wildcard search is unsafe for patient linkage. */
    List<Demographic> findActiveByExactHin(String hin);

    // --- DTO projection methods ---

    /**
     * Returns a demographic header DTO with pre-joined provider name for
     * encounter/chart page display. Uses JPQL constructor expression projection.
     *
     * @param demographicNo Integer the patient demographic number
     * @return DemographicHeaderDTO the header data, or {@code null} if not found or demographicNo is null
     * @since 2026-04-11
     */
    public DemographicHeaderDTO getDemographicHeader(Integer demographicNo);

    /**
     * Searches demographics by name and returns lightweight list item DTOs.
     * Uses JPQL constructor expression projection to avoid loading full entities.
     *
     * @param searchString String the name search string in "lastName" or "lastName,firstName" format
     * @param limit int maximum number of results
     * @param offset int starting position
     * @param providerNo String the logged-in provider number for domain filtering
     * @param outOfDomain boolean whether to include out-of-domain patients
     * @return List of DemographicListItemDTO matching the search criteria, ordered by last name then first name
     * @since 2026-04-11
     */
    public List<DemographicListItemDTO> searchDemographicDTOByName(String searchString, int limit, int offset,
                                                                    String providerNo, boolean outOfDomain);
}
