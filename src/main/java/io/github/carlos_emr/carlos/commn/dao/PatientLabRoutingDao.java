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
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;

public interface PatientLabRoutingDao extends AbstractDao<PatientLabRouting>, CdsExportPatientTableReadDao {

    public static final Integer UNMATCHED = 0;
    public static final String HL7 = "HL7";

    List<PatientLabRouting> findDocRoutesByDocumentNos(Collection<Integer> documentNos);

    /** All stored chart links for a bounded batch of inbox lab identifiers, preserving their types. */
    List<PatientLabRouting> findRoutesByLabNos(Collection<Integer> labNos);

    public PatientLabRouting findDemographics(String labType, Integer labNo);

    public List<PatientLabRouting> findDocByDemographic(Integer docNum);

    public PatientLabRouting findByLabNo(int labNo);

    public List<String> findLabSourcesForPatient(int labNo, int demographicNo);

    public List<PatientLabRouting> findByLabNoAndLabType(int labNo, String labType);

    /**
     * Reads and locks the current patient match. Requires an existing transaction
     * that holds the report's routing lock.
     */
    List<PatientLabRouting> findByLabNoAndLabTypeForUpdate(int labNo, String labType);

    public List<Object[]> findUniqueTestNames(Integer demoId, String labType);

    public List<Object[]> findTests(Integer demoId, String labType);

    public List<Object[]> findUniqueTestNamesForPatientExcelleris(Integer demoNo, String labType);

    public List<PatientLabRouting> findByDemographicAndLabType(Integer demoNo, String labType);

    public List<Object[]> findRoutingsAndTests(Integer demoNo, String labType, String testName);

    public List<Object[]> findRoutingsAndTests(Integer demoNo, String labType);

    public List<Object[]> findMdsRoutings(Integer demoNo, String testName, String labType);

    public List<Object[]> findHl7InfoForRoutingsAndTests(Integer demoNo, String labType, String testName);

    public List<Object[]> findResultsByDemographicAndLabType(Integer demographicNo, String labType);

    public List<Integer> findDemographicIdsSince(Date date);

    /**
     * Returns the subset of {@code labNos} routed to the given patient for one lab type.
     *
     * <p>The lab type is part of the match because lab numbers are only unique per source table:
     * an HL7 segment id and a legacy MDS/CML lab id can share a number while belonging to
     * different patients. Used as an ownership check before a browser-supplied lab id is attached
     * to, or sent out with, that patient's referral.</p>
     *
     * @param demographicNo the patient that must own the labs; {@code null} yields an empty list
     * @param labType the routing lab type to match, e.g. {@link #HL7}; {@code null} yields an empty list
     * @param labNos candidate lab numbers; {@code null} or empty yields an empty list without querying
     * @return the owned lab numbers; never {@code null}
     * @since 2026-09-24
     */
    public List<Integer> findLabNosForDemographic(Integer demographicNo, String labType, Collection<Integer> labNos);

    /**
     * Resolve all distinct owners, including unmatched routes, in bounded batches. Compare the
     * source in the database, as in {@link #findByLabNoAndLabType}, to retain its collation.
     *
     * @param labType String routing source
     * @param labNos {@code Collection<Integer>} of report identifiers in that source
     * @return {@code Map<Integer, Set<Integer>>} of patient numbers by report, omitting reports
     *         without routing rows and preserving null and zero assignments
     * @since 2026-12-29
     */
    Map<Integer, Set<Integer>> findDemographicNosByLabTypeAndLabNos(String labType, Collection<Integer> labNos);

    /**
     * Batch-loads the first routed {@code demographicNo} per lab number for {@code labType},
     * using {@link #findDemographics(String, Integer)} only for reports whose routes disagree.
     * Identical routes and single matches require no entity loading.
     *
     * @param labType String lab type code (e.g. {@link #HL7})
     * @param labNos  Collection of lab numbers to look up
     * @return java.util.Map mapping each found {@code labNo} to its first {@code demographicNo} (may contain {@code 0} or {@code null} values)
     */
    Map<Integer, Integer> findFirstDemographicNosByLabTypeAndLabNos(String labType, Collection<Integer> labNos);

}
