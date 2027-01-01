/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementNoteProgramResolver;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.Objects;

/**
 * Transactional service persisting a tickler note revision, its tickler link, and its
 * system {@code TicklerNote} issue association atomically under {@code READ_COMMITTED} isolation.
 *
 * @since 2026-12-31
 */
@Service
public class TicklerNotePersister {

    private static final Logger logger = MiscUtils.getLogger();

    private final TicklerDao ticklerDao;
    private final CaseManagementNoteLinkDAO caseManagementNoteLinkDao;
    private final CaseManagementNoteDAO caseManagementNoteDao;
    private final IssueDAO issueDao;
    private final CaseManagementIssueDAO caseManagementIssueDao;
    private final CaseManagementManager caseManagementMgr;
    private final EncounterDraftService encounterDrafts;
    private final CaseManagementNoteProgramResolver noteProgramResolver;
    private final PlatformTransactionManager transactionManager;

    /**
     * Creates the tickler note persister.
     *
     * @param ticklerDao TicklerDao row locking for tickler revisions
     * @param caseManagementNoteLinkDao CaseManagementNoteLinkDAO tickler-note link queries
     * @param caseManagementNoteDao CaseManagementNoteDAO note persistence
     * @param issueDao IssueDAO system issue lookup
     * @param caseManagementIssueDao CaseManagementIssueDAO issue persistence
     * @param caseManagementMgr CaseManagementManager note-link save orchestration
     * @param encounterDrafts EncounterDraftService note read authorization
     * @param noteProgramResolver CaseManagementNoteProgramResolver reporter role resolution
     * @param transactionManager PlatformTransactionManager transaction boundary manager
     */
    public TicklerNotePersister(TicklerDao ticklerDao,
                                CaseManagementNoteLinkDAO caseManagementNoteLinkDao,
                                @Qualifier("caseManagementNoteDAO") CaseManagementNoteDAO caseManagementNoteDao,
                                IssueDAO issueDao,
                                @Qualifier("caseManagementIssueDAO") CaseManagementIssueDAO caseManagementIssueDao,
                                CaseManagementManager caseManagementMgr,
                                EncounterDraftService encounterDrafts,
                                CaseManagementNoteProgramResolver noteProgramResolver,
                                PlatformTransactionManager transactionManager) {
        this.ticklerDao = ticklerDao;
        this.caseManagementNoteLinkDao = caseManagementNoteLinkDao;
        this.caseManagementNoteDao = caseManagementNoteDao;
        this.issueDao = issueDao;
        this.caseManagementIssueDao = caseManagementIssueDao;
        this.caseManagementMgr = caseManagementMgr;
        this.encounterDrafts = encounterDrafts;
        this.noteProgramResolver = noteProgramResolver;
        this.transactionManager = transactionManager;
    }

    /**
     * Persists a tickler note revision and its system issue association in one {@code READ_COMMITTED} transaction.
     *
     * @param login LoggedInInfo the authenticated provider
     * @param ticklerId int the tickler primary key
     * @param ticklerDemographicNo int the authorized patient demographic ID of the tickler
     * @param program String the authorized chart program ID
     * @param strNote String the note text to save
     * @param existingNoteId Long the existing note ID being revised, or null for a new tickler note
     * @return int HTTP status code (200 on commit, 403/409/500 on refusal or missing system issue)
     */
    public int persist(LoggedInInfo login, int ticklerId, int ticklerDemographicNo,
                       String program, String strNote, Long existingNoteId) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        Integer status = transactions.execute(txStatus -> persistInTransaction(
                login, ticklerId, ticklerDemographicNo, program, strNote, existingNoteId));
        return status == null ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : status;
    }

    private int persistInTransaction(LoggedInInfo login, int ticklerId, int ticklerDemographicNo,
                                     String program, String strNote, Long existingNoteId) {
        String demographicNo = Integer.toString(ticklerDemographicNo);
        Tickler locked = ticklerDao.findForUpdate(ticklerId);
        if (locked == null || !Integer.valueOf(ticklerDemographicNo).equals(locked.getDemographicNo())) {
            return HttpServletResponse.SC_CONFLICT;
        }
        CaseManagementNoteLink latest = caseManagementNoteLinkDao.getLastLinkByTableId(
                CaseManagementNoteLink.TICKLER, (long) ticklerId);
        int revisionStatus = ticklerNoteLinkStatus(ticklerId, existingNoteId, latest, caseManagementNoteLinkDao);
        CaseManagementNote existingNote = null;
        if (existingNoteId != null && revisionStatus != HttpServletResponse.SC_FORBIDDEN) {
            existingNote = caseManagementNoteDao.getNote(existingNoteId);
            if (!encounterDrafts.canReadAutosaveNote(login, demographicNo, program, existingNote)) {
                revisionStatus = HttpServletResponse.SC_FORBIDDEN;
            }
        }
        if (revisionStatus != HttpServletResponse.SC_OK) {
            return revisionStatus;
        }

        Issue issue = issueDao.findIssueByTypeAndCode("system", "TicklerNote");
        if (issue == null) {
            logger.error("missing TicklerNote issue, please run all database updates");
            return HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
        }

        Date creationDate = new Date();
        String provider = login.getLoggedInProviderNo();
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setAppointmentNo(0);
        cmn.setArchived(false);
        cmn.setCreate_date(creationDate);
        cmn.setDemographic_no(demographicNo);
        cmn.setEncounter_type(EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue());
        cmn.setNote(strNote);
        cmn.setObservation_date(creationDate);
        cmn.setProviderNo(provider);
        cmn.setRevision(existingNote == null ? "1" : nextRevision(existingNote.getRevision()));
        cmn.setSigned(true);
        cmn.setSigning_provider_no(provider);
        cmn.setUpdate_date(creationDate);
        cmn.setHistory(combineHistory(strNote, existingNote == null ? null : existingNote.getHistory()));
        cmn.setReporter_program_team("null");
        if (existingNote == null) {
            cmn.setProgram_no(program);
            noteProgramResolver.determineNoteRole(cmn, provider, demographicNo);
        } else {
            cmn.setUuid(existingNote.getUuid());
            cmn.setProgram_no(StringUtils.defaultIfBlank(existingNote.getProgram_no(), "0"));
            cmn.setReporter_caisi_role(existingNote.getReporter_caisi_role());
        }

        caseManagementMgr.saveTicklerNote(cmn, ticklerId);

        CaseManagementIssue cmi = caseManagementMgr.getIssueById(demographicNo, issue.getId().toString());
        if (cmi == null) {
            // Save issue so it renders as a CPP-style issue in the eChart.
            cmi = new CaseManagementIssue();
            cmi.setAcute(false);
            cmi.setCertain(false);
            cmi.setDemographic_no(Integer.valueOf(demographicNo));
            cmi.setIssue_id(issue.getId());
            cmi.setMajor(false);
            cmi.setProgram_id(Integer.parseInt(cmn.getProgram_no()));
            cmi.setResolved(false);
            cmi.setType(issue.getRole());
            cmi.setUpdate_date(creationDate);
            caseManagementIssueDao.saveIssue(cmi);
        }

        cmn.getIssues().add(cmi);
        caseManagementNoteDao.updateNote(cmn);
        return HttpServletResponse.SC_OK;
    }

    private static int ticklerNoteLinkStatus(int ticklerId, Long submittedNoteId,
                                             CaseManagementNoteLink latest,
                                             CaseManagementNoteLinkDAO links) {
        if (submittedNoteId == null) {
            return latest == null ? HttpServletResponse.SC_OK : HttpServletResponse.SC_CONFLICT;
        }
        if (latest == null) {
            return HttpServletResponse.SC_FORBIDDEN;
        }
        if (submittedNoteId.equals(latest.getNoteId())) {
            return HttpServletResponse.SC_OK;
        }
        boolean historical = links.getLinkByNote(submittedNoteId).stream()
                .anyMatch(link -> Objects.equals(link.getTableName(), CaseManagementNoteLink.TICKLER)
                        && Objects.equals(link.getTableId(), (long) ticklerId));
        return historical ? HttpServletResponse.SC_CONFLICT : HttpServletResponse.SC_FORBIDDEN;
    }

    /**
     * Parses a tickler-note {@code noteId} parameter into an existing note primary key,
     * or {@code null} when there is no valid existing note to revise.
     *
     * @param noteId String raw request parameter
     * @return Long positive note ID, or null when missing/zero/malformed
     */
    static Long parseExistingNoteId(String noteId) {
        if (noteId == null || !noteId.matches("\\d+") || noteId.equals("0")) {
            return null;
        }
        try {
            return Long.valueOf(noteId);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Computes the next revision number from a prior note's stored revision string.
     *
     * @param priorRevision String the prior revision number
     * @return String incremented revision, or {@code "1"} when unparseable
     */
    static String nextRevision(String priorRevision) {
        try {
            return String.valueOf(Integer.parseInt(priorRevision) + 1);
        } catch (NumberFormatException e) {
            return "1";
        }
    }

    /**
     * Prepends new note text to prior history without introducing literal {@code "null"}.
     *
     * @param newNote String the new note text
     * @param priorHistory String the prior history text, possibly null or empty
     * @return String combined history text
     */
    static String combineHistory(String newNote, String priorHistory) {
        return (priorHistory == null || priorHistory.isEmpty())
                ? newNote
                : newNote + "\n" + priorHistory;
    }
}
