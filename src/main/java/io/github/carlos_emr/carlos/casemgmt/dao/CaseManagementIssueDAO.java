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

package io.github.carlos_emr.carlos.casemgmt.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementIssueListDTO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;

public interface CaseManagementIssueDAO extends io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadDao {

    public List<CaseManagementIssue> getIssuesByDemographic(String demographic_no);

    public List<CaseManagementIssue> getIssuesByDemographicOrderActive(Integer demographic_no, Boolean resolved);

    /**
     * Finds issues linked to a note, optionally filtered by resolution state.
     * Results are ordered by resolution state, with unresolved issues first;
     * ordering within each state is unspecified.
     *
     * @param noteId Integer identifier of the note; must not be null
     * @param resolved Boolean resolution state to match, or null to return issues
     *                 without filtering by resolution
     * @return non-null {@code List<CaseManagementIssue>} of matching issues, or an
     *         empty list if the note does not exist or has no matching linked issues
     * @throws IllegalArgumentException if noteId is null
     * @throws org.springframework.dao.DataAccessException if persistence access fails
     */
    public List<CaseManagementIssue> getIssuesByNote(Integer noteId, Boolean resolved);

    public Issue getIssueByCmnId(Integer cmnIssueId);

    public CaseManagementIssue getIssuebyId(String demo, String id);

    /**
     * Loads the exact patient issue row without conflating duplicate catalog entries.
     *
     * @param id Long primary key of the patient issue row
     * @return CaseManagementIssue the matching row, or null if the identifier is absent
     */
    public CaseManagementIssue findById(Long id);

    /**
     * Locks the listed patient rows in identifier order for the duration of the note save.
     * Deleted rows and rows outside the patient are omitted.
     *
     * @param demographicNo note patient
     * @param ids patient issue row IDs
     * @param diagnoses catalogue IDs of staged selections without patient issue IDs
     * @return current issues with their diagnoses initialized
     */
    List<CaseManagementIssue> lockForNoteSave(int demographicNo, List<Long> ids, List<Long> diagnoses);

    /**
     * Finds at most two patient issues without collapsing duplicate catalogue associations.
     *
     * @param demographicNo patient demographic number
     * @param issueId catalogue issue identifier
     * @return zero, one or two matching patient issues, ordered by identifier
     */
    List<CaseManagementIssue> findCandidatesByDemographicAndIssue(int demographicNo, Long issueId);

    public CaseManagementIssue getIssuebyIssueCode(String demo, String issueCode);

    public void deleteIssueById(CaseManagementIssue issue);

    /**
     * Saves each listed patient issue, as {@link #saveIssue(CaseManagementIssue)} does.
     *
     * <p>Note saves pass every issue the editor lists, changed or not. An issue whose own values
     * are unchanged is not written and keeps its {@code update_date}.</p>
     *
     * @param issuelist issues to insert (no positive identifier) or write
     */
    public void saveAndUpdateCaseIssues(List<CaseManagementIssue> issuelist);

    /**
     * Inserts a new patient issue with {@code update_date} set to now, or writes an existing one.
     *
     * <p>An existing issue's {@code update_date} is the time one of its own persisted values last
     * changed. It moves only when this write changes one of them (for example acute, certain, major,
     * resolved, type, program or catalogue issue); the date a caller's copy carries, including
     * {@code null}, is not written.</p>
     *
     * @param issue issue to insert (no positive identifier) or write
     */
    public void saveIssue(CaseManagementIssue issue);

    /** Inserts a new CDS-restored marker with its source change time; never updates an existing row. */
    void insertCdsMarker(CaseManagementIssue issue);


    public List<CaseManagementIssue> getAllCertainIssues();

    public List<Integer> getIssuesByProgramsSince(Date date, List<Program> programs);

    public List<CaseManagementIssue> getIssuesByDemographicSince(String demographic_no, Date date);

    /**
     * Returns lightweight issue DTOs with pre-joined Issue code/description,
     * eliminating the EAGER Issue entity load (lazy=false in HBM).
     *
     * @param demographicNo String the patient demographic number
     * @return List of CaseManagementIssueListDTO
     * @since 2026-04-11
     */
    public List<CaseManagementIssueListDTO> findIssueDTOsByDemographicNo(String demographicNo);
}
