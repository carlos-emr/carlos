/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.webserv.rest;

import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpSession;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Response;

import io.github.carlos_emr.carlos.daos.security.SecroleDao;
import io.github.carlos_emr.carlos.model.security.Secrole;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramAccessDAO;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.model.DefaultRoleAccess;
import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramAccess;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.PMmodule.service.AdmissionManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramManager;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.RoleProgramAccessDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementCPP;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteExt;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionCriteria;
import io.github.carlos_emr.carlos.casemgmt.service.NoteSelectionResult;
import io.github.carlos_emr.carlos.casemgmt.service.NoteService;
import io.github.carlos_emr.carlos.casemgmt.service.StaleNoteRevisionException;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplay;
import io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal;
import io.github.carlos_emr.carlos.commn.dao.AdmissionDao;
import io.github.carlos_emr.carlos.commn.dao.CaseManagementIssueNotesDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDefaultProgramDao;
import io.github.carlos_emr.carlos.commn.model.Admission;
import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderDefaultProgram;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.webserv.rest.conversion.CaseManagementIssueConverter;
import io.github.carlos_emr.carlos.webserv.rest.conversion.IssueConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.AbstractSearchResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.RestResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.TicklerNoteResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.CaseManagementIssueTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.IssueTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteExtTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteIssueTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteSelectionTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.NoteTo1;
import io.github.carlos_emr.carlos.webserv.rest.to.model.TicklerNoteTo1;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;


@Path("/notes")
@Component("notesService")
@Consumes(MediaType.APPLICATION_JSON)
public class NotesService extends AbstractServiceImpl {

    public static String cppCodes[] = {"OMeds", "SocHistory", "MedHistory", "Concerns", "FamHistory", "Reminders", "RiskFactors", "OcularMedication", "TicklerNote"};

    private static Logger logger = MiscUtils.getLogger();

    /** Shared, thread-safe ObjectMapper (safe after configuration). */
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    /**
     * In-memory concurrent editing tracker for clinical notes.
     *
     * <p>Outer key: note UUID. Inner map: provider number to epoch-millis timestamp of
     * last heartbeat. The UI polls {@link #setEditingNoteFlag} every ~5 minutes to
     * renew the flag; {@link #clearDanglingFlags()} evicts entries older than 6 minutes
     * to handle abandoned sessions. This prevents two providers from unknowingly
     * overwriting each other's edits on the same note.</p>
     *
     * <p>Thread-safe: uses ConcurrentHashMap at both levels so concurrent REST calls
     * from different providers do not corrupt the structure.</p>
     */
    private static ConcurrentHashMap<String, ConcurrentHashMap<String, Long>> editList = new ConcurrentHashMap<String, ConcurrentHashMap<String, Long>>();
    private static final int MAX_EDIT_LIST_SIZE = 10000;

    @Autowired
    private NoteService noteService;

    @Autowired
    private ProgramManager2 programManager2;

    @Autowired
    private ProgramManager programMgr;

    @Autowired
    private io.github.carlos_emr.carlos.managers.TicklerManager noteTicklerManager;

    @Autowired
    private CaseManagementManager caseManagementMgr;

    @Autowired
    @Qualifier("caseManagementNoteDAO")
    private CaseManagementNoteDAO caseManagementNoteDao;

    @Autowired
    private io.github.carlos_emr.carlos.commn.dao.DemographicDao demographicDao;

    @Autowired
    private io.github.carlos_emr.carlos.commn.dao.TicklerDao ticklerDao;

    @Autowired
    private ProviderManager providerMgr;

    @Autowired
    private IssueDAO issueDao;

    @Autowired
    private SecurityInfoManager securityInfoManager;

    @Autowired
    private SecUserRoleDao secUserRoleDao;


    @POST
    @Path("/{demographicNo}/all")
    @Produces("application/json")
    @Consumes("application/json")
    public NoteSelectionTo1 getNotesWithFilter(@PathParam("demographicNo") Integer demographicNo, @DefaultValue("20") @QueryParam("numToReturn") Integer numToReturn, @DefaultValue("0") @QueryParam("offset") Integer offset, ObjectNode jsonobject) {
        NoteSelectionTo1 returnResult = new NoteSelectionTo1();
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requireNotePatientAccess(loggedInInfo, demographicNo, "r");
        if (logger.isDebugEnabled()) {
            logger.debug("Note selection configuration received");
        }

        // Resolve live active DB roles for both session-based and OAuth authentication rather than
        // trusting login-frozen session["userrole"] so mid-session role revocations take effect immediately.
        String userRole = "";
        String userName = loggedInInfo.getLoggedInProviderNo();
        if (userName != null && !userName.isBlank()) {
            List<SecUserRole> userRoles = secUserRoleDao.getUserRoles(userName);
            if (userRoles != null && !userRoles.isEmpty()) {
                userRole = SecUserRole.getRoleNameAsCsv(userRoles);
            }
        }

        if (userRole.isEmpty()) {
            logger.error("Unable to determine active user role - neither session nor OAuth active roles available");
            return returnResult;
        }

        String demoNo = "" + demographicNo;

        logger.debug("is client in program");
        // need to check to see if the client is in our program domain
        // if not...don't show this screen!
        if (!caseManagementMgr.isClientInProgramDomain(loggedInInfo.getLoggedInProviderNo(), demoNo) && !caseManagementMgr.isClientReferredInProgramDomain(loggedInInfo.getLoggedInProviderNo(), demoNo)) {
            logger.error("A domain error needs to be added to the returned result, remove this when fixed");
            return returnResult;
        }

        String programId = getProgram(loggedInInfo, userName);

        NoteSelectionCriteria criteria = new NoteSelectionCriteria();

        criteria.setMaxResults(numToReturn);
        criteria.setFirstResult(offset);

        criteria.setDemographicId(demographicNo);
        criteria.setUserRole(userRole);
        criteria.setUserName(userName);

        // Note order is not user selectable in this version yet
        criteria.setNoteSort("observation_date_desc");
        criteria.setSliceFromEndOfList(false);


        if (programId != null && !programId.trim().isEmpty()) {
            criteria.setProgramId(programId);
        }

        processJsonArray(jsonobject, "filterRoles", criteria.getRoles());

        processJsonArray(jsonobject, "filterProviders", criteria.getProviders());

        processJsonArray(jsonobject, "filterIssues", criteria.getIssues());

        if (logger.isDebugEnabled()) {
            logger.debug("Searching notes");
        }

        NoteSelectionResult result = noteService.findNotes(loggedInInfo, criteria);

        if (logger.isDebugEnabled()) {
            logger.debug("Note search returned {} records", result.getNotes().size());
            for (NoteDisplay nd : result.getNotes()) {
                // PHI: do not log note content; log only type, id, and length
                String noteText = nd.getNote();
                logger.debug("   {} id={} length={}", nd.getClass().getSimpleName(), nd.getNoteId(),
                        noteText != null ? noteText.length() : 0);
            }
        }


        returnResult.setMoreNotes(result.isMoreNotes());
        List<NoteTo1> noteList = returnResult.getNotelist();
        for (NoteDisplay nd : result.getNotes()) {
            NoteTo1 note = new NoteTo1();
            note.setNoteId(nd.getNoteId());

            note.setIsSigned(nd.isSigned());
            note.setIsEditable(nd.isEditable());
            note.setObservationDate(nd.getObservationDate());
            note.setRevision(nd.getRevision());
            note.setUpdateDate(nd.getUpdateDate());
            note.setProviderName(nd.getProviderName());
            note.setProviderNo(nd.getProviderNo());
            note.setStatus(nd.getStatus());
            note.setProgramName(nd.getProgramName());
            note.setLocation(nd.getLocation());
            note.setRoleName(nd.getRoleName());
            note.setUuid(nd.getUuid());
            note.setHasHistory(nd.getHasHistory());
            note.setLocked(nd.isLocked());
            note.setNote(nd.getNote());
            note.setDocument(nd.isDocument());
            note.setRxAnnotation(nd.isRxAnnotation());
            note.setEformData(nd.isEformData());
            note.setEncounterForm(nd.isEncounterForm());
            note.setInvoice(nd.isInvoice());
            note.setTicklerNote(nd.isTicklerNote());
            note.setEncounterType(nd.getEncounterType());
            note.setEditorNames(nd.getEditorNames());
            note.setIssueDescriptions(nd.getIssueDescriptions());
            note.setReadOnly(nd.isReadOnly());
            note.setGroupNote(nd.isGroupNote());
            note.setCpp(nd.isCpp());
            note.setEncounterTime(nd.getEncounterTime());
            note.setEncounterTransportationTime(nd.getEncounterTransportationTime());

            noteList.add(note);
        }
        logger.debug("returning note list size {}  numToReturn was {} offset {}", noteList.size(), numToReturn, offset);

        return returnResult;
    }


    @POST
    @Path("/{demographicNo}/tmpSave")
    @Consumes("application/json")
    @Produces("application/json")
    public NoteTo1 tmpSaveNote(@PathParam("demographicNo") Integer demographicNo, NoteTo1 note) {
        // PHI: note may contain clinical content; log only identifier
        if (logger.isDebugEnabled()) {
            logger.debug("autosave noteId={}", note != null ? note.getNoteId() : null);
        }

        if (note == null || note.getNote() == null) {
            throw new WebApplicationException("Missing draft text", Response.Status.BAD_REQUEST);
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo(); //  LoggedInInfo.loggedInInfo.get();
        requireNotePatientAccess(loggedInInfo, demographicNo, "w");
        String providerNo = loggedInInfo.getLoggedInProvider().getProviderNo();


        String programId = getProgram(loggedInInfo, providerNo);
        String noteStr = note.getNote();
        String noteId = note.getNoteId() == null ? "0" : Integer.toString(Math.max(0, note.getNoteId()));
        if (note.getNoteId() != null && note.getNoteId() > 0) {
            CaseManagementNote original = caseManagementMgr.getNote(noteId);
            if (original == null) throw new WebApplicationException("Draft note no longer exists", Response.Status.CONFLICT);
            requireNoteVisibility(loggedInInfo, demographicNo, programId, original);
        }
        requireProgramNoteWriteAccess(loggedInInfo, demographicNo, programId);
		
		/* NOT SURE HOW TO HANDLE LOCKS YET!!
		//compare locks and see if they are the same
		CasemgmtNoteLock casemgmtNoteLockSession = (CasemgmtNoteLock)request.getSession().getAttribute("casemgmtNoteLock"+demographicNo);
		try {
			//if other window has acquired lock don't save
			CasemgmtNoteLock casemgmtNoteLock = casemgmtNoteLockDao.find(casemgmtNoteLockSession.getId());
			if ( !casemgmtNoteLock.getSessionId().equals(casemgmtNoteLockSession.getSessionId()) ) {
				response.setStatus(HttpServletResponse.SC_FORBIDDEN);
				return null;
			}
		}
		catch (Exception e ) {
			//Exception thrown if other window has saved and exited so lock is gone
			response.setStatus(HttpServletResponse.SC_FORBIDDEN);
			return null;

		}		
		*/
        try {
            caseManagementMgr.replaceTmpSave(providerNo, "" + demographicNo, programId, noteId, noteStr);
        } catch (Exception e) {
            // Autosave failed. Do NOT echo the note back with HTTP 200 as if it saved: the client
            // must keep its dirty in-memory copy to retry. The manager rolls back replacement of
            // the previous draft. (Narrowed from
            // Throwable so JVM Errors are not swallowed.)
            logger.error("AutoSave failed for the draft note; returning an error so the client retains its unsaved copy: {}", LogSafe.exceptionTrace(e));
            throw new WebApplicationException("Autosave failed", Response.Status.INTERNAL_SERVER_ERROR);
        }

        return note;
    }

    /** Clinical note reads and writes share the draft workflow's patient access boundary. */
    private void requireNotePatientAccess(LoggedInInfo login, Integer patient, String right) {
        if (patient == null || patient <= 0) {
            throw new WebApplicationException("Invalid note patient", Response.Status.BAD_REQUEST);
        }
        if (login == null || login.getLoggedInProvider() == null
                || !securityInfoManager.hasPrivilege(login, "_eChart", right, patient.toString())
                || !securityInfoManager.hasPrivilege(login, "_casemgmt.notes", right, patient.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(login, patient)) {
            throw new WebApplicationException("Clinical note access denied", Response.Status.FORBIDDEN);
        }
    }

    private void requireProgramNoteWriteAccess(LoggedInInfo login, Integer patient, String program) {
        if (caseManagementMgr.hasAccessRight("note-read-only", "access", login.getLoggedInProviderNo(), patient.toString(), program)) {
            throw new jakarta.ws.rs.ForbiddenException("The chart program allows read-only access to notes");
        }
    }

    /** Preserve permitted cross-program editing while refusing another patient's or hidden note. */
    private void requireNoteVisibility(LoggedInInfo login, Integer patient, String program, CaseManagementNote note) {
        if (!patient.toString().equals(note.getDemographic_no())
                || !isNoteVisible(login, program, note)) {
            throw new WebApplicationException("Clinical note access denied", Response.Status.FORBIDDEN);
        }
    }

    private boolean isNoteVisible(LoggedInInfo login, String program, CaseManagementNote note) {
        return !caseManagementMgr.filterNotes(login, login.getLoggedInProviderNo(), List.of(note), program).isEmpty();
    }

    /** Resolve both supported revision identifiers before any issues, notes, or summary data are changed. */
    private CaseManagementNote authorizeNoteRevision(LoggedInInfo login, Integer patient, String program, NoteTo1 submitted) {
        try {
            return lockVisibleNoteRevision(login, patient, program, submitted);
        } catch (RuntimeException failure) {
            throw translateNoteContention(failure);
        }
    }

    private static RuntimeException translateNoteContention(RuntimeException failure) {
        if (StaleNoteRevisionException.isConflict(failure)) {
            return new WebApplicationException("Note revision changed", failure, Response.Status.CONFLICT);
        }
        return failure;
    }

    private CaseManagementNote lockVisibleNoteRevision(LoggedInInfo login, Integer patient, String program, NoteTo1 submitted) {
        Integer id = submitted.getNoteId();
        String uuid = StringUtils.trimToNull(submitted.getUuid());
        if (id == null || id == 0) {
            CaseManagementNote latest = uuid == null ? null : caseManagementNoteDao.getMostRecentNoteForUpdate(uuid);
            if (latest != null) {
                requireNoteVisibility(login, patient, program, latest);
                if (StringUtils.isNotBlank(submitted.getRevision()) && !submitted.getRevision().equals(latest.getRevision())) {
                    throw new WebApplicationException("Note revision changed", Response.Status.CONFLICT);
                }
            }
            return latest;
        }
        if (id < 0) throw new jakarta.ws.rs.BadRequestException("Invalid note identifier");
        CaseManagementNote stored = caseManagementMgr.getNote(id.toString());
        if (stored == null) throw new jakarta.ws.rs.NotFoundException();
        requireNoteVisibility(login, patient, program, stored);
        if (uuid != null && !uuid.equals(StringUtils.trimToNull(stored.getUuid()))) {
            throw new jakarta.ws.rs.BadRequestException("Note identifiers do not match");
        }
        CaseManagementNote current = StringUtils.isBlank(stored.getUuid())
                ? caseManagementNoteDao.getNoteForUpdate(id.longValue())
                : caseManagementNoteDao.getMostRecentNoteForUpdate(stored.getUuid());
        if (current == null || !Long.valueOf(id.longValue()).equals(current.getId())) {
            throw new WebApplicationException("Note revision changed", Response.Status.CONFLICT);
        }
        requireNoteVisibility(login, patient, program, current);
        return current;
    }

    /** Lookups without a patient parameter derive that scope from the persisted note. */
    private CaseManagementNote requireReadableNote(LoggedInInfo login, Number noteId) {
        if (login == null || login.getLoggedInProvider() == null
                || !securityInfoManager.hasPrivilege(login, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        if (noteId == null || noteId.longValue() <= 0) throw new jakarta.ws.rs.BadRequestException("Invalid note identifier");
        CaseManagementNote note = caseManagementMgr.getNote(noteId.toString());
        if (note == null) throw new jakarta.ws.rs.NotFoundException();
        String owner = PatientRecordAccess.canonicalizePositiveDemographicNo(note.getDemographic_no());
        if (owner == null) throw new jakarta.ws.rs.ForbiddenException("Clinical note access denied");
        Integer patient = Integer.valueOf(owner);
        requireNotePatientAccess(login, patient, "r");
        requireNoteVisibility(login, patient, getProgram(login, login.getLoggedInProviderNo()), note);
        return note;
    }

    private String getProgram(LoggedInInfo loggedInInfo, String providerNo) {
        ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, providerNo);
        if (pp != null && pp.getProgramId() != null && pp.getProgramId() > 0) return pp.getProgramId().toString();
        Integer fallback = programMgr.getProgramIdByProgramName("OSCAR");
        return fallback != null && fallback > 0 ? fallback.toString() : "0";
    }


    /** Saves a note for a writable chart. An edit appends to the visible, current stored revision. */
    @POST
    @Path("/{demographicNo}/save")
    @Consumes("application/json")
    @Produces("application/json")
    @Transactional(rollbackFor = Exception.class)
    public NoteTo1 saveNote(@PathParam("demographicNo") Integer demographicNo, ObjectNode jsonNote) throws Exception {
        ObjectMapper objectMapper = OBJECT_MAPPER;
        NoteTo1 note = null;
        if (jsonNote != null) {
            if (jsonNote.has("encounterNote")) {
                note = objectMapper.readValue(jsonNote.get("encounterNote").toString(), NoteTo1.class);
            } else {
                note = objectMapper.readValue(jsonNote.toString(), NoteTo1.class);
            }
        }

        // PHI: note may contain clinical content; log only identifier
        if (logger.isDebugEnabled()) {
            logger.debug("saveNote noteId={}", note != null ? note.getNoteId() : null);
        }
        // A request without a note body has nothing to save, as a note without text below.
        if (note == null) {
            return null;
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo(); //LoggedInInfo.loggedInInfo.get();
        requireNotePatientAccess(loggedInInfo, demographicNo, "w");
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Provider provider = loggedInInfo.getLoggedInProvider();
        String userName = provider != null ? provider.getFullName() : "";
        String programIdString = getProgram(loggedInInfo, providerNo);
        CaseManagementNote original = authorizeNoteRevision(loggedInInfo, demographicNo, programIdString, note);
        requireProgramNoteWriteAccess(loggedInInfo, demographicNo, programIdString);

        String demo = "" + demographicNo;

        CaseManagementNote caseMangementNote = new CaseManagementNote();

        caseMangementNote.setDemographic_no(demo);
        caseMangementNote.setProvider(provider);
        caseMangementNote.setProviderNo(providerNo);

        if (original != null) {
            caseMangementNote.setId(original.getId());
            caseMangementNote.setUuid(original.getUuid());
            caseMangementNote.setHistory(original.getHistory());
        } else {
            caseMangementNote.setUuid(StringUtils.trimToNull(note.getUuid()));
        }

        String noteTxt = note.getNote();
        noteTxt = org.apache.commons.lang3.StringUtils.trimToNull(noteTxt);
        if (noteTxt == null || noteTxt.equals("")) return null;

        caseMangementNote.setNote(noteTxt);

        CaseManagementCPP cpp = this.caseManagementMgr.getCPP(demo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demo);
        }
        logger.debug("Encounter type supplied");
        caseMangementNote.setEncounter_type(note.getEncounterType());

        //caseMangementNote.setHourOfEncounterTime(note.getEncounterTime());
        logger.debug("Encounter duration supplied");
		/*String hourOfEncounterTime = request.getParameter("hourOfEncounterTime");
		if (hourOfEncounterTime != null && !"".equals(hourOfEncounterTime)) {
			note.setHourOfEncounterTime(Integer.valueOf(hourOfEncounterTime));
		}

		String minuteOfEncounterTime = request.getParameter("minuteOfEncounterTime");
		if (minuteOfEncounterTime != null && !"".equals(minuteOfEncounterTime)) {
			note.setMinuteOfEncounterTime(Integer.valueOf(minuteOfEncounterTime));
		}*/

        logger.debug("Encounter transport duration supplied");
		/*
		String hourOfEncTransportationTime = request.getParameter("hourOfEncTransportationTime");
		if (hourOfEncTransportationTime != null && !"".equals(hourOfEncTransportationTime)) {
			note.setHourOfEncTransportationTime(Integer.valueOf(hourOfEncTransportationTime));
		}

		String minuteOfEncTransportationTime = request.getParameter("minuteOfEncTransportationTime");
		if (minuteOfEncTransportationTime != null && !"".equals(minuteOfEncTransportationTime)) {
			note.setMinuteOfEncTransportationTime(Integer.valueOf(minuteOfEncTransportationTime));
		}
		*/
        //Need to check some how that if a note is signed that it must stay signed, currently this is done in the interface where the save button is not available.
        if (Boolean.TRUE.equals(note.getIsSigned())) {
            caseMangementNote.setSigning_provider_no(providerNo);
            caseMangementNote.setSigned(true);
        } else {
            caseMangementNote.setSigning_provider_no("");
            caseMangementNote.setSigned(false);
        }

        caseMangementNote.setProviderNo(providerNo);
        if (provider != null) caseMangementNote.setProvider(provider);

        //note.getPro
        String noteProgram = revisionProgram(original, programIdString);
        caseMangementNote.setProgram_no(noteProgram);

        List<CaseManagementIssue> issuelist = new ArrayList<CaseManagementIssue>();

        for (CaseManagementIssueTo1 i : note.getAssignedIssues()) {
            if (!i.isUnchecked()) {
                CaseManagementIssue cmi = caseManagementMgr.getIssueByIssueCode(demo, i.getIssue().getCode());
                if (cmi != null) {
                    //update
                } else {
                    //new one
                    cmi = new CaseManagementIssue();
                    Issue is = issueDao.getIssue(i.getIssue_id());
                    cmi.setIssue_id(is.getId());
                    cmi.setIssue(is);
                    cmi.setProgram_id(Integer.valueOf(programIdString));
                    cmi.setType(is.getRole());
                    cmi.setDemographic_no(Integer.valueOf(demo));
                }

                cmi.setAcute(i.isAcute());
                cmi.setCertain(i.isCertain());
                cmi.setMajor(i.isMajor());
                cmi.setResolved(i.isResolved());
                cmi.setUpdate_date(new Date());

                issuelist.add(cmi);
                caseManagementMgr.saveCaseIssue(cmi);
            }
        }

        // note.setIssues(new HashSet<CaseManagementIssue>(issuelist));
        caseMangementNote.setIssues(new HashSet<CaseManagementIssue>(issuelist));


        String ongoing = new String();
        //ongoing = saveCheckedIssues_newCme(request, demo, note, issuelist, checkedlist, issueset, noteSet, ongoing);


        // remove signature and the related issues from note
        // String noteString = note.getNote();
        // noteString = removeSignature(noteString);
        // noteString = removeCurrentIssue(noteString);
        // caseMangementNote.setNote(noteTxt);
		
		/* Not sure how to handle this
		// add issues into notes 
		String includeIssue = request.getParameter("includeIssue");
		if (includeIssue == null || !includeIssue.equals("on")) {
			// set includeissue in note 
			note.setIncludeissue(false);
			sessionFrm.setIncludeIssue("off");
		} else {
			note.setIncludeissue(true);
			// add the related issues to note

			String issueString = new String();
			issueString = createIssueString(issueset);
			// insert the string before signiture

			int index = noteString.indexOf("\n[[");
			if (index >= 0) {
				String begString = noteString.substring(0, index);
				String endString = noteString.substring(index + 1);
				note.setNote(begString + issueString + endString);
			} else {
				note.setNote(noteString + issueString);
			}
		}
		*/

        // update appointment and add verify message to note if verified

        boolean verify = false;
        if (note.getIsVerified() != null && note.getIsVerified()) {
            verify = true;
        }


        Date now = new Date();

        Date observationDate = note.getObservationDate();
        if (observationDate != null && !observationDate.equals("")) {
            if (observationDate.getTime() > now.getTime()) {
                //request.setAttribute("DateError", props.getProperty("encounter.futureDate.Msg"));
                caseMangementNote.setObservation_date(now);
            } else {
                caseMangementNote.setObservation_date(observationDate);
            }
        } else if (note.getObservationDate() == null) {
            caseMangementNote.setObservation_date(now);
        }

        caseMangementNote.setUpdate_date(now);
		
		/* Currently not available from this method
		// Checks whether the user can set the program via the UI - if so, make sure that they can't screw it up if they do
				if (CarlosProperties.getInstance().getBooleanProperty("note_program_ui_enabled", "true")) {
					String noteProgramNo = request.getParameter("_note_program_no");
					String noteRoleId = request.getParameter("_note_role_id");

					if (noteProgramNo != null && noteRoleId != null && noteProgramNo.trim().length() > 0 && noteRoleId.trim().length() > 0) {
						if (noteProgramNo.equalsIgnoreCase("-2") || noteRoleId.equalsIgnoreCase("-2")) {
							throw new Exception("Patient is not admitted to any programs user has access to. [roleId=-2, programNo=-2]");
						} else if (!noteProgramNo.equalsIgnoreCase("-1") && !noteRoleId.equalsIgnoreCase("-1")) {
							note.setProgram_no(noteProgramNo);
							note.setReporter_caisi_role(noteRoleId);
						}
					} else {
								throw new Exception("Missing role id or program number. [roleId=" + noteRoleId + ", programNo=" + noteProgramNo + "]");
					}
				}
		 	*/


        if (note.getAppointmentNo() != null) {
            caseMangementNote.setAppointmentNo(note.getAppointmentNo());
        }


        //String ongoing = null; // figure out this
        String lastSavedNoteString = null;
        String user = loggedInInfo.getLoggedInProvider().getProviderNo();
        String remoteAddr = ""; // Not sure how to get this
        try {
            if (noteProgram.equals(programIdString)) {
                caseMangementNote = caseManagementMgr.saveCaseManagementNote(loggedInInfo, caseMangementNote, issuelist,
                        cpp, ongoing, verify, getLocale(), now, userName, user, remoteAddr, lastSavedNoteString);
            } else {
                caseMangementNote = caseManagementMgr.saveCaseManagementNote(loggedInInfo, caseMangementNote, issuelist,
                        cpp, ongoing, verify, getLocale(), now, userName, user, remoteAddr, lastSavedNoteString, programIdString);
            }
        } catch (RuntimeException failure) {
            throw translateNoteContention(failure);
        }

        caseManagementMgr.getEditors(caseMangementNote);


        note.setNoteId(Integer.parseInt("" + caseMangementNote.getId()));
        note.setUuid(caseMangementNote.getUuid());
        note.setRevision(caseMangementNote.getRevision());
        note.setUpdateDate(caseMangementNote.getUpdate_date());
        note.setObservationDate(caseMangementNote.getObservation_date());
        note.setNote(caseMangementNote.getNote());
        logger.debug("Note prepared");
        return note;
		
		






    }


    /** Appends a CPP note revision and positions visible summary notes in the same chart transaction. */
    @POST
    @Path("/{demographicNo}/saveIssueNote")
    @Consumes("application/json")
    @Produces("application/json")
    @Transactional(rollbackFor = Exception.class, isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Response saveIssueNote(@PathParam("demographicNo") Integer demographicNo, NoteIssueTo1 noteIssue) throws Exception {
        LoggedInInfo loggedInInfo = getLoggedInInfo();
        requireNotePatientAccess(loggedInInfo, demographicNo, "w");
        if (noteIssue == null || noteIssue.getEncounterNote() == null) {
            throw new jakarta.ws.rs.BadRequestException("Missing issue note");
        }
        // The summary can be empty, so existing issue or note rows cannot serialize every insert.
        if (!demographicDao.lockForMerge(demographicNo)) throw new jakarta.ws.rs.NotFoundException();
        NoteTo1 note = noteIssue.getEncounterNote();
        NoteExtTo1 noteExt = noteIssue.getGroupNoteExt();
        List<CaseManagementIssueTo1> assignedCMIssues = noteIssue.getAssignedCMIssues();

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        Provider provider = loggedInInfo.getLoggedInProvider();
        String userName = provider != null ? provider.getFullName() : "";

        String demo = "" + demographicNo;
        String programId = getProgram(loggedInInfo, providerNo);
        CaseManagementNote original = authorizeNoteRevision(loggedInInfo, demographicNo, programId, note);
        requireProgramNoteWriteAccess(loggedInInfo, demographicNo, programId);
        String noteProgram = revisionProgram(original, programId);

        CaseManagementNote caseMangementNote = new CaseManagementNote();
        boolean newNote = original == null;

        caseMangementNote.setDemographic_no(demo);
        caseMangementNote.setRevision(nextRevision(original));

        if (!newNote) {
            caseMangementNote.setHistory(original.getHistory());
            if (note.isArchived()) {
                caseMangementNote.setArchived(true);
            }
        }

        note.setUuid(newNote ? StringUtils.trimToNull(note.getUuid()) : original.getUuid());
        caseMangementNote.setUuid(note.getUuid());

        String noteTxt = note.getNote();
        noteTxt = org.apache.commons.lang3.StringUtils.trimToNull(noteTxt);
        if (noteTxt == null || noteTxt.equals("")) return null;

        caseMangementNote.setNote(noteTxt);

        String issueCode = cppIssueCode(note.getSummaryCode());
        if (StringUtils.isBlank(issueCode)) throw new jakarta.ws.rs.BadRequestException("Missing summary issue");
        Issue cppIssue = caseManagementMgr.getIssueInfoByCode(issueCode);
        if (cppIssue == null) throw new jakarta.ws.rs.BadRequestException("Unknown summary issue");
        Map<CaseManagementNote, Integer> positions = planCppPositions(loggedInInfo, demographicNo, programId,
                cppIssue.getId(), note, original);

        CaseManagementCPP cpp = this.caseManagementMgr.getCPP(demo);
        if (cpp == null) {
            cpp = new CaseManagementCPP();
            cpp.setDemographic_no(demo);
        }

        if (note.isCpp() && note.getSummaryCode() != null) {
            cpp = copyNote2cpp(cpp, note.getNote(), note.getSummaryCode());
        }

        ProgramManager programManager = (ProgramManager) SpringUtils.getBean(ProgramManager.class);
        AdmissionManager admissionManager = (AdmissionManager) SpringUtils.getBean(AdmissionManager.class);

        String role = null;
        String team = null;

        try {
            var membership = programManager.getProgramProvider(providerNo, noteProgram);
            if (membership == null && !noteProgram.equals(programId)) {
                membership = programManager.getProgramProvider(providerNo, programId);
            }
            role = membership == null || membership.getRole() == null ? "0" : String.valueOf(membership.getRole().getId());
        } catch (Exception e) {
            logger.error("Note operation failed: {}", LogSafe.exceptionTrace(e));
            role = "0";
        }

        caseMangementNote.setReporter_caisi_role(role);

        try {
            var admission = admissionManager.getAdmission(noteProgram, demographicNo);
            team = admission == null ? "0" : Objects.toString(admission.getTeamId(), "0");
        } catch (Exception e) {
            logger.error("Note operation failed: {}", LogSafe.exceptionTrace(e));
            team = "0";
        }
        caseMangementNote.setReporter_program_team(team);

        //Need to check some how that if a note is signed that it must stay signed, currently this is done in the interface where the save button is not available.
        if (Boolean.TRUE.equals(note.getIsSigned())) {
            caseMangementNote.setSigning_provider_no(providerNo);
            caseMangementNote.setSigned(true);
        } else {
            caseMangementNote.setSigning_provider_no("");
            caseMangementNote.setSigned(false);
        }

        caseMangementNote.setProviderNo(providerNo);
        if (provider != null) caseMangementNote.setProvider(provider);


        caseMangementNote.setProgram_no(noteProgram);

        //this code basically updates the CPP note with which issues were removed
        if (!newNote) {
            List<String> removedIssueNames = new ArrayList<String>();
            for (CaseManagementIssueTo1 cmit : assignedCMIssues) {
                if (cmit.isUnchecked() && cmit.getId() != null && cmit.getId().longValue() > 0) {
                    //we want to remove this association, and append to the note
                    removedIssueNames.add(cmit.getIssue().getDescription());
                }
            }

            if (!removedIssueNames.isEmpty()) {
                String text = new SimpleDateFormat("dd-MMM-yyyy").format(new Date()) + " " + "Removed following issue(s)" + ":\n" + StringUtils.join(removedIssueNames, ",");
                caseMangementNote.setNote(caseMangementNote.getNote() + "\n" + text);
            }
        }

        //String issue_id = issues.getId().toString();
        //String ongoing = new String();

        List<CaseManagementIssue> issuelist = new ArrayList<CaseManagementIssue>();

        for (CaseManagementIssueTo1 i : assignedCMIssues) {
            if (!i.isUnchecked()) {
                CaseManagementIssue cmi = caseManagementMgr.getIssueByIssueCode(demo, i.getIssue().getCode());
                if (cmi == null) {
                    //new one
                    cmi = new CaseManagementIssue();
                    Issue is = issueDao.getIssue(i.getIssue().getId());
                    cmi.setIssue_id(is.getId());
                    cmi.setIssue(is);
                    cmi.setProgram_id(Integer.valueOf(programId));
                    cmi.setType(is.getRole());
                    cmi.setDemographic_no(Integer.valueOf(demo));
                }
                cmi.setAcute(i.isAcute());
                cmi.setCertain(i.isCertain());
                cmi.setMajor(i.isMajor());
                cmi.setResolved(i.isResolved());

                issuelist.add(cmi);
                caseManagementMgr.saveCaseIssue(cmi);
            }
        }
        //	caseMangementNote.setIssues(new HashSet<CaseManagementIssue>(issuelist));


        CaseManagementIssue cIssue;
        cIssue = caseManagementMgr.getIssueByIssueCode(demo, issueCode);

        //no issue existing for this type of CPP note..create and save it
        if (cIssue == null) {
            Date creationDate = new Date();

            cIssue = new CaseManagementIssue();
            cIssue.setAcute(false);
            cIssue.setCertain(false);
            cIssue.setDemographic_no(Integer.valueOf(demo));
            cIssue.setIssue_id(cppIssue.getId());
            cIssue.setMajor(false);
            cIssue.setProgram_id(Integer.parseInt(programId));
            cIssue.setResolved(false);
            cIssue.setType(cppIssue.getRole());
            cIssue.setUpdate_date(creationDate);

            caseManagementMgr.saveCaseIssue(cIssue);
        }

        //save the associations
        issuelist.add(cIssue);

        note.setIssues(new HashSet<CaseManagementIssue>(issuelist));
        caseMangementNote.setIssues(new HashSet<CaseManagementIssue>(issuelist));

        // remove signature and the related issues from note
        //String noteString = note.getNote();
        // noteString = removeSignature(noteString);
        // noteString = removeCurrentIssue(noteString);
        //caseMangementNote.setNote(noteString);


        // update appointment and add verify message to note if verified
        boolean verify = false;

        Date now = new Date();

        Date observationDate = note.getObservationDate();
        if (observationDate != null && !observationDate.equals("")) {
            if (observationDate.getTime() > now.getTime()) {
                //request.setAttribute("DateError", props.getProperty("encounter.futureDate.Msg"));
                caseMangementNote.setObservation_date(now);
            } else {
                caseMangementNote.setObservation_date(observationDate);
            }
        } else if (note.getObservationDate() == null) {
            caseMangementNote.setObservation_date(now);
        }

        caseMangementNote.setUpdate_date(now);
        if (note.getAppointmentNo() != null) {
            caseMangementNote.setAppointmentNo(note.getAppointmentNo());
        }


        for (var change : positions.entrySet()) {
            change.getKey().setPosition(change.getValue());
            caseManagementMgr.updateNote(change.getKey());
        }
        if (!note.isArchived()) caseMangementNote.setPosition(note.getPosition());

        /*
         *
         * update_date, observation_date,
         * demographic_no, provider_no, note, signed,
         * include_issue_innote, signing_provider_no, encounter_type, billing_code,
         * program_no, reporter_caisi_role, reporter_program_team, history,
         *  uuid, password, locked, archived, appointmentNo, hourOfEncounterTime, minuteOfEncounterTime, hourOfEncTransportationTime, minuteOfEncTransportationTime
         *
         */

        //String ongoing = null; // figure out this
        String lastSavedNoteString = null;
        String user = loggedInInfo.getLoggedInProvider().getProviderNo();
        String remoteAddr = ""; // Not sure how to get this

        //caseMangementNote = caseManagementMgr.saveCaseManagementNote(caseMangementNote, issuelist, cpp, ongoing, verify, loggedInInfo.getLocale(), now, userName, user, remoteAddr, lastSavedNoteString);

        caseManagementMgr.saveNote(cpp, caseMangementNote, providerNo, userName, null, note.getRoleName());
        caseManagementMgr.saveCPP(cpp, providerNo);

        caseManagementMgr.getEditors(caseMangementNote);


        note.setNoteId(Integer.parseInt("" + caseMangementNote.getId()));
        note.setUuid(caseMangementNote.getUuid());
        note.setRevision(caseMangementNote.getRevision());
        note.setUpdateDate(caseMangementNote.getUpdate_date());
        note.setObservationDate(caseMangementNote.getObservation_date());
        // PHI: do not log note content; log only id and length
        if (logger.isDebugEnabled()) {
            String noteText = note.getNote();
            logger.debug("note should return like this id={} length={}", note.getNoteId(),
                    noteText != null ? noteText.length() : 0);
        }


        long newNoteId = Long.valueOf(note.getNoteId());

        logger.debug("ISSUES LIST START for note {}", newNoteId);
        CaseManagementIssueNotesDao cmeIssueNotesDao = (CaseManagementIssueNotesDao) SpringUtils.getBean(CaseManagementIssueNotesDao.class);
        List<CaseManagementIssue> issuesList = cmeIssueNotesDao.getNoteIssues(note.getNoteId());
        for (CaseManagementIssue issueItem : issuesList) {
            logger.debug("Preparing issue for note {}", newNoteId);
        }

        if (note.getNoteId() != 0) {
            caseManagementMgr.addNewNoteLink(newNoteId);
        }

        if (noteExt != null) {
            saveDateExtension(newNoteId, NoteExtTo1.STARTDATE, noteExt.getStartDate());
            saveDateExtension(newNoteId, NoteExtTo1.RESOLUTIONDATE, noteExt.getResolutionDate());
            saveDateExtension(newNoteId, NoteExtTo1.PROCEDUREDATE, noteExt.getProcedureDate());
            saveTextExtension(newNoteId, NoteExtTo1.AGEATONSET, noteExt.getAgeAtOnset());
            saveTextExtension(newNoteId, NoteExtTo1.TREATMENT, noteExt.getTreatment());
            saveTextExtension(newNoteId, NoteExtTo1.PROBLEMSTATUS, noteExt.getProblemStatus());
            saveTextExtension(newNoteId, NoteExtTo1.EXPOSUREDETAIL, noteExt.getExposureDetail());
            saveTextExtension(newNoteId, NoteExtTo1.RELATIONSHIP, noteExt.getRelationship());
            saveTextExtension(newNoteId, NoteExtTo1.LIFESTAGE, noteExt.getLifeStage());
            saveTextExtension(newNoteId, NoteExtTo1.HIDECPP, noteExt.getHideCpp());
            saveTextExtension(newNoteId, NoteExtTo1.PROBLEMDESC, noteExt.getProblemDesc());
            saveTextExtension(newNoteId, NoteExtTo1.PROCEDURE, noteExt.getProcedure());
        }

        noteIssue.setEncounterNote(note);
        noteIssue.setGroupNoteExt(noteExt);

        return Response.ok().build();
    }


    /** Check the notes a CPP change will reposition before writing any part of the save. */
    private Map<CaseManagementNote, Integer> planCppPositions(LoggedInInfo login, Integer patient,
            String program, Long issueId, NoteTo1 submitted, CaseManagementNote original) {
        List<CaseManagementNote> active = new ArrayList<>(
                caseManagementMgr.getActiveNotes(patient.toString(), new String[]{issueId.toString()}));
        active.sort(CaseManagementNote.getPositionComparator());
        Map<CaseManagementNote, Integer> changes = new LinkedHashMap<>();
        Integer desired = submitted.getPosition();
        if (!submitted.isArchived() && (desired == null || desired <= 0)) {
            throw new jakarta.ws.rs.BadRequestException("Invalid issue note position");
        }
        int next = 1;
        for (CaseManagementNote peer : active) {
            int position;
            if (original != null && (Objects.equals(original.getId(), peer.getId())
                    || (original.getUuid() != null && original.getUuid().equals(peer.getUuid())))) {
                position = 0;
            } else {
                if (!submitted.isArchived() && next == desired) next++;
                position = next++;
            }
            if (peer.getPosition() != position) {
                requireNoteVisibility(login, patient, program, peer);
                changes.put(peer, position);
            }
        }
        if (!submitted.isArchived() && desired > next) {
            throw new jakarta.ws.rs.BadRequestException("Invalid issue note position");
        }
        return changes;
    }

    private void saveDateExtension(long noteId, String key, String value) {
        if (value == null) return;
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setNoteId(noteId);
        extension.setKeyVal(key);
        extension.setDateValue(value);
        caseManagementMgr.saveNoteExt(extension);
    }

    private void saveTextExtension(long noteId, String key, String value) {
        if (value == null) return;
        CaseManagementNoteExt extension = new CaseManagementNoteExt();
        extension.setNoteId(noteId);
        extension.setKeyVal(key);
        extension.setValue(value);
        caseManagementMgr.saveNoteExt(extension);
    }

    private static String cppIssueCode(String code) {
        return switch (code) {
            case null -> null;
            case "ongoingconcerns" -> "Concerns";
            case "medhx" -> "MedHistory";
            case "reminders" -> "Reminders";
            case "othermeds" -> "OMeds";
            case "sochx" -> "SocHistory";
            case "famhx" -> "FamHistory";
            case "riskfactors" -> "RiskFactors";
            default -> code;
        };
    }

    private static String revisionProgram(CaseManagementNote original, String currentProgram) {
        if (original == null || StringUtils.isBlank(original.getProgram_no())) return currentProgram;
        return original.getProgram_no();
    }

    private static String nextRevision(CaseManagementNote original) {
        if (original == null) return "1";
        int prior = org.apache.commons.lang3.math.NumberUtils.toInt(original.getRevision(), 0);
        return Integer.toString(Math.incrementExact(Math.max(0, prior)));
    }

    protected CaseManagementCPP copyNote2cpp(CaseManagementCPP cpp, String note, String code) {
        //TODO: change this back to a loop
        StringBuilder text = new StringBuilder();
        Date d = new Date();
        String separator = "\n-----[[" + d + "]]-----\n";

        if (code.equals("othermeds")) {
            text.append(cpp.getFamilyHistory());
            text.append(separator);
            text.append(note);
            cpp.setFamilyHistory(text.toString());

        } else if (code.equals("sochx")) {
            text.append(cpp.getSocialHistory());
            text.append(separator);
            text.append(note);
            cpp.setSocialHistory(text.toString());

        } else if (code.equals("medhx")) {
            text.append(cpp.getMedicalHistory());
            text.append(separator);
            text.append(note);
            cpp.setMedicalHistory(text.toString());

        } else if (code.equals("ongoingconcerns")) {
            text.append(cpp.getOngoingConcerns());
            text.append(separator);
            text.append(note);
            cpp.setOngoingConcerns(text.toString());

        } else if (code.equals("reminders")) {
            text.append(cpp.getReminders());
            text.append(separator);
            text.append(note);
            cpp.setReminders(text.toString());

        } else if (code.equals("famhx")) {
            text.append(cpp.getFamilyHistory());
            text.append(separator);
            text.append(note);
            cpp.setFamilyHistory(text.toString());

        } else if (code.equals("riskfactors")) {
            text.append(cpp.getRiskFactors());
            text.append(separator);
            text.append(note);
            cpp.setRiskFactors(text.toString());

        }


        return cpp;
    }


    private String getString(ObjectNode jsonobject, String key) {
        if (jsonobject != null && jsonobject.hasNonNull(key)) {
            return jsonobject.get(key).asText();
        }
        return null;
    }

    @POST
    @Path("/{demographicNo}/getCurrentNote")
    @Consumes("application/json")
    @Produces("application/json")
    public NoteTo1 getCurrentNote(@PathParam("demographicNo") Integer demographicNo, ObjectNode jsonobject) {
        if (jsonobject == null) throw new WebApplicationException("Missing note request", Response.Status.BAD_REQUEST);
        if (logger.isDebugEnabled()) {
            logger.debug("getCurrentNote request received");
        }
        LoggedInInfo loggedInInfo = getLoggedInInfo(); //LoggedInInfo.loggedInInfo.get();
        requireNotePatientAccess(loggedInInfo, demographicNo, "r");

        String providerNo = loggedInInfo.getLoggedInProviderNo();


        // Validate authentication - support both session-based and OAuth authentication
        HttpSession session = loggedInInfo.getSession();
        boolean hasSessionAuth = session != null && session.getAttribute("userrole") != null;
        boolean hasOAuthAuth = loggedInInfo.getLoggedInProvider() != null;

        if (!hasSessionAuth && !hasOAuthAuth) {
            logger.error("Unable to authenticate - neither session nor OAuth authentication available");
            return null;
        }

//		CaseManagementEntryFormBean cform = (CaseManagementEntryFormBean) form;
//		cform.setChain("");
//		request.setAttribute("change_flag", "false");
//		request.setAttribute("from", "casemgmt");


        String programIdString = getProgram(loggedInInfo, providerNo);
        Integer programId = null;
        try {
            programId = Integer.parseInt(programIdString);
        } catch (Exception e) {
            logger.warn("Invalid note program ID: {}", LogSafe.exceptionTrace(e));
        }

///////Not sure what this is about??		
//		/* process the request from other module */
//		if (!"casemgmt".equalsIgnoreCase(request.getParameter("from"))) {
//
//			// no demographic number, no page
//			if (request.getParameter("demographicNo") == null || "".equals(request.getParameter("demographicNo"))) {
//				return mapping.findForward("NoDemoERR");
//			}
//			request.setAttribute("from", "");
//		}


        CaseManagementNote note = null;

        String nId = getString(jsonobject, "noteId"); // request.getParameter("noteId");
        String forceNote = getString(jsonobject, "forceNote"); //request.getParameter("forceNote");
        if (forceNote == null) forceNote = "false";

        logger.debug("NoteId {}", nId);

        CaseManagementTmpSave tmpsavenote = this.caseManagementMgr.restoreTmpSave(providerNo, "" + demographicNo, programIdString);


        logger.debug("Get Note for editing");
        // This patient's own chart entry, never the login-wide EctSessionBean: that bean names
        // whichever chart was entered last in any window (issue #4673).
        EctSessionBean bean = demographicNo == null || demographicNo <= 0 ? null
                : EncounterPatientContext.findEncounter(getHttpServletRequest(), String.valueOf(demographicNo));
        String encType = getString(jsonobject, "encType");

        logger.debug("Encounter type selected");


        // create a new note
        if (getString(jsonobject, "note_edit") != null && getString(jsonobject, "note_edit").equals("new")) {
            logger.debug("NEW NOTE GENERATED");
//			request.setAttribute("newNoteIdx", request.getParameter("newNoteIdx"));

            note = new CaseManagementNote();
            note.setProviderNo(providerNo);
            Provider prov = new Provider();
            prov.setProviderNo(providerNo);
            note.setProvider(prov);
            note.setDemographic_no("" + demographicNo);

//////This adds the note text i think
//			if (!CarlosProperties.getInstance().isPropertyActive("encounter.empty_new_note")) {
//				this.insertReason(request, note);
//			} else {
//				note.setNote("");
//				note.setEncounter_type("");
//			}


            if (encType == null || encType.equals("")) {
                note.setEncounter_type("");
            } else {
                note.setEncounter_type(encType);
            }
            if (bean != null && bean.encType != null && bean.encType.length() > 0) {
                note.setEncounter_type(bean.encType);
            }

//			resetTemp(providerNo, ""+demographicNo, programIdString);

        }
        // get the last temp note?
        else if (tmpsavenote != null && !forceNote.equals("true")) {
            logger.debug("tempsavenote is NOT NULL == noteId :{}", tmpsavenote.getNoteId());
            if (tmpsavenote.getNoteId() != null && tmpsavenote.getNoteId() > 0) {
//				session.setAttribute("newNote", "false");
                note = caseManagementMgr.getNote(String.valueOf(tmpsavenote.getNoteId()));
                if (note != null) {
                    requireNoteVisibility(loggedInInfo, demographicNo, programIdString, note);
                    CaseManagementNote draftView = note.copyForRevision();
                    draftView.setId(note.getId());
                    note = draftView;
                }
            }
            if (note == null) {
                logger.debug("creating new note");
//				session.setAttribute("newNote", "true");
//				session.setAttribute("issueStatusChanged", "false");
                note = new CaseManagementNote();
                note.setProviderNo(providerNo);
                Provider prov = new Provider();
                prov.setProviderNo(providerNo);
                note.setProvider(prov);
                note.setDemographic_no("" + demographicNo);
            }

            note.setNote(tmpsavenote.getNote());
            // PHI: do not log note content; log only length
            if (logger.isDebugEnabled()) {
                String nText = note.getNote();
                logger.debug("Setting note length={}", nText != null ? nText.length() : 0);
            }

        }
        // get an existing non-temp note?
        else if (nId != null && requestedNoteId(nId) > 0) {
            logger.debug("Using nId {} to fetch note", nId);
//			session.setAttribute("newNote", "false");
            note = caseManagementMgr.getNote(nId);
            if (note == null) throw new WebApplicationException("Note not found", Response.Status.NOT_FOUND);
            requireNoteVisibility(loggedInInfo, demographicNo, programIdString, note);
            CaseManagementNote editorView = note.copyForRevision();
            editorView.setId(note.getId());
            note = editorView;

            if (note.getHistory() == null || note.getHistory().equals("")) {
                // old note - we need to save the original in here
                note.setHistory(note.getNote());

                // The editor's read model may show its initial history; reading a note
                // does not migrate or persist clinical content under read-only grants.
            }

        }
        // no note specified, get last unsigned
        else {
            logger.debug("in empty else");
            // A hack to load last unsigned note when not specifying a particular note to edit
            // if there is no unsigned note load a new one

            note = caseManagementMgr.getLastSaved("" + programId, "" + demographicNo, providerNo);
            if (note != null) {
                requireNoteVisibility(loggedInInfo, demographicNo, programIdString, note);
            } else {
//				session.setAttribute("newNote", "true");
//				//session.setAttribute("issueStatusChanged", "false");

                //String encType
                String apptDate = getString(jsonobject, "apptDate");
                String reason = getString(jsonobject, "reason");
                String appointmentNo = getString(jsonobject, "appointmentNo");
                note = caseManagementMgr.makeNewNote(providerNo, "" + demographicNo, encType, appointmentNo, loggedInInfo.getLocale());
                //note = caseManagementMgr.makeNewNote(providerNo, ""+demographicNo, bean, encType, apptDate, reason, loggedInInfo.locale);
//				note = this.makeNewNote(providerNo, demono, request);				
            }
        }


        /*
         * do the restore if (restore != null && restore.booleanValue() == true) { String tmpsavenote = this.caseManagementMgr.restoreTmpSave(providerNo, demono, programId); if (tmpsavenote != null) { note.setNote(tmpsavenote); } }
         */
        // PHI: do not log full note object; log id and encounter type only.
        // Every branch above assigns note; the getEditors(note) / note.getId() calls below
        // assume the manager lookups returned a non-null note (behaviour unchanged here).
        if (logger.isDebugEnabled()) {
            logger.debug("note id={}", note.getId());
            logger.debug("Encounter type prepared");
            logger.debug("Fetched Note {}", note.getId());
            logger.debug("Populate Note with editors");
        }
        this.caseManagementMgr.getEditors(note);


        // put the new/retrieved not in the form object for rendering on page
        /* set issue checked list */

        // get issues for current demographic, based on providers rights


//		cform.setSign("off");
//		if (!note.isIncludeissue()) cform.setIncludeIssue("off");
//		else cform.setIncludeIssue("on");

//		String chain = request.getParameter("chain");


//		LogAction.addLog((String) session.getAttribute("user"), LogConst.EDIT, LogConst.CON_CME_NOTE, String.valueOf(note.getId()), request.getRemoteAddr(), demono, note.getAuditString());

        //check to see if someone else is editing note in this chart
//		String ipAddress = request.getRemoteAddr();
//		CasemgmtNoteLock casemgmtNoteLock;
//		Long note_id = note.getId() != null && note.getId() >= 0 ? note.getId() : 0L;
//		casemgmtNoteLock = isNoteEdited(note_id, demographicNo, providerNo, ipAddress, request.getRequestedSessionId());

//		if ( casemgmtNoteLock.isLocked() ) {
//			note = makeNewNote(providerNo, demono, request);
//			cform.setCaseNote(note);
//		}

//		session.setAttribute("casemgmtNoteLock"+demono, casemgmtNoteLock);		
		
		

		/*
		 ///Is it a specific thats being requested to edit

	      //YES  -- > load that note

	      //NO
	            //check to see if a note is in tmp-save? 
	                  //YES -->> load that tmp save note
	                  //NO 

	                        //Is there an unsigned note?
	                                //YES -->> load that unsigned save note
	                                //NO
	                                   //Is it a new note? What type?  -->> load the new note (ie visit note, tele note etc)
		 */

        NoteTo1 returnNote = new NoteTo1();

        NoteDisplay nd = new NoteDisplayLocal(loggedInInfo, note);

        returnNote.setNoteId(nd.getNoteId());

        returnNote.setIsSigned(nd.isSigned());
        returnNote.setIsEditable(nd.isEditable());
        returnNote.setObservationDate(nd.getObservationDate());
        returnNote.setRevision(nd.getRevision());
        returnNote.setUpdateDate(nd.getUpdateDate());
        returnNote.setProviderName(nd.getProviderName());
        returnNote.setProviderNo(nd.getProviderNo());
        returnNote.setStatus(nd.getStatus());
        returnNote.setProgramName(nd.getProgramName());
        returnNote.setLocation(nd.getLocation());
        returnNote.setRoleName(nd.getRoleName());
        returnNote.setUuid(nd.getUuid());
        returnNote.setHasHistory(nd.getHasHistory());
        returnNote.setLocked(nd.isLocked());
        returnNote.setNote(nd.getNote());
        returnNote.setDocument(nd.isDocument());
        returnNote.setRxAnnotation(nd.isRxAnnotation());
        returnNote.setEformData(nd.isEformData());
        returnNote.setEncounterForm(nd.isEncounterForm());
        returnNote.setInvoice(nd.isInvoice());
        returnNote.setTicklerNote(nd.isTicklerNote());
        returnNote.setEncounterType(nd.getEncounterType());
        returnNote.setEditorNames(nd.getEditorNames());
        returnNote.setIssueDescriptions(nd.getIssueDescriptions());
        returnNote.setReadOnly(nd.isReadOnly());
        returnNote.setGroupNote(nd.isGroupNote());
        returnNote.setCpp(nd.isCpp());
        returnNote.setEncounterTime(nd.getEncounterTime());
        returnNote.setEncounterTransportationTime(nd.getEncounterTransportationTime());
        returnNote.setAppointmentNo(nd.getAppointmentNo());

        return returnNote;
    }

    private static int requestedNoteId(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException invalidId) {
            throw new WebApplicationException("Invalid note identifier", Response.Status.BAD_REQUEST);
        }
    }


    private void processJsonArray(ObjectNode jsonobject, String key, List<String> list) {
        if (jsonobject != null && jsonobject.has(key)) {
            ArrayNode arr = (ArrayNode) jsonobject.get(key);
            for (int i = 0; i < arr.size(); i++) {
                list.add(arr.get(i).asText());
            }
        }

    }

    @POST
    @Path("/getIssueNote/{noteId}")
    @Produces("application/json")
    public NoteIssueTo1 getIssueNote(@PathParam("noteId") Integer noteId) {
        LoggedInInfo login = getLoggedInInfo();
        CaseManagementNote casemgmtNote = requireReadableNote(login, noteId);

        NoteTo1 note = new NoteTo1();
        note.setNoteId(noteId);
        note.setIsSigned(casemgmtNote.isSigned());
        note.setRevision(casemgmtNote.getRevision());
        note.setUpdateDate(casemgmtNote.getUpdate_date());
        note.setProviderName(casemgmtNote.getProviderName());
        note.setProviderNo(casemgmtNote.getProviderNo());
        note.setStatus(casemgmtNote.getStatus());
        note.setProgramName(casemgmtNote.getProgramName());
        note.setRoleName(casemgmtNote.getRoleName());
        note.setUuid(casemgmtNote.getUuid());
        note.setHasHistory(casemgmtNote.getHasHistory());
        note.setLocked(casemgmtNote.isLocked());
        note.setNote(casemgmtNote.getNote());
        note.setRxAnnotation(casemgmtNote.isRxAnnotation());
        note.setEncounterType(casemgmtNote.getEncounter_type());
        //note.setEditorNames(casemgmtNote.getEditors());
        //note.setIssueDescriptions(casemgmtNote.get);
        note.setPosition(casemgmtNote.getPosition());

        //note.getIssueDescriptions(casemgmtNote.getIssues());
        note.setAppointmentNo(casemgmtNote.getAppointmentNo());


        //get all note extra values
        List<CaseManagementNoteExt> lcme = new ArrayList<CaseManagementNoteExt>();
        lcme.addAll(caseManagementMgr.getExtByNote(Long.valueOf(noteId)));

        NoteExtTo1 noteExt = new NoteExtTo1();
        noteExt.setNoteId(Long.valueOf(noteId));

        for (CaseManagementNoteExt l : lcme) {
            // PHI: do not log note content; log only the key and value length.
            if (logger.isDebugEnabled()) {
                logger.debug("Note extension valueLength={}",
                        l.getValue() != null ? l.getValue().length() : 0);
            }

            if (l.getKeyVal().equals(CaseManagementNoteExt.STARTDATE)) {
                noteExt.setStartDate(l.getDateValueStr());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.RESOLUTIONDATE)) {
                noteExt.setResolutionDate(l.getDateValueStr());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROCEDUREDATE)) {
                noteExt.setProcedureDate(l.getDateValueStr());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.AGEATONSET)) {
                noteExt.setAgeAtOnset(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.TREATMENT)) {
                noteExt.setTreatment(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROBLEMSTATUS)) {
                noteExt.setProblemStatus(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.EXPOSUREDETAIL)) {
                noteExt.setExposureDetail(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.RELATIONSHIP)) {
                noteExt.setRelationship(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.LIFESTAGE)) {
                noteExt.setLifeStage(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.HIDECPP)) {
                noteExt.setHideCpp(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROBLEMDESC)) {
                noteExt.setProblemDesc(l.getValue());
            }

        }

        //assigned issues..remove the CPP one.
        List<CaseManagementIssue> rawCmeIssues = new ArrayList<CaseManagementIssue>(casemgmtNote.getIssues());
        List<CaseManagementIssue> cmeIssues = new ArrayList<CaseManagementIssue>();

        for (CaseManagementIssue cmei : rawCmeIssues) {
            if (!isCppCode(cmei)) {
                cmeIssues.add(cmei);
            }
        }

        //set NoteIssue to return
        NoteIssueTo1 noteIssue = new NoteIssueTo1();
        noteIssue.setEncounterNote(note);
        noteIssue.setGroupNoteExt(noteExt);
        noteIssue.setAssignedCMIssues(new CaseManagementIssueConverter().getAllAsTransferObjects(login, cmeIssues));

        return noteIssue;

    }

    private boolean isCppCode(CaseManagementIssue cmeIssue) {
        return Arrays.asList(cppCodes).contains(cmeIssue.getIssue().getCode());
    }

    @POST
    @Path("/getGroupNoteExt/{noteId}")
    @Produces("application/json")
    public NoteExtTo1 getGroupNoteExt(@PathParam("noteId") Long noteId) {
        requireReadableNote(getLoggedInInfo(), noteId);

        List<CaseManagementNoteExt> lcme = new ArrayList<CaseManagementNoteExt>();
        lcme.addAll(caseManagementMgr.getExtByNote(noteId));

        NoteExtTo1 noteExt = new NoteExtTo1();
        noteExt.setNoteId(noteId);

        for (CaseManagementNoteExt l : lcme) {
            // PHI: do not log note content; log only the key and value length.
            if (logger.isDebugEnabled()) {
                logger.debug("Note extension valueLength={}",
                        l.getValue() != null ? l.getValue().length() : 0);
            }

            if (l.getKeyVal().equals(CaseManagementNoteExt.STARTDATE)) {
                noteExt.setStartDate(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.RESOLUTIONDATE)) {
                noteExt.setResolutionDate(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROCEDUREDATE)) {
                noteExt.setProcedureDate(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.AGEATONSET)) {
                noteExt.setAgeAtOnset(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.TREATMENT)) {
                noteExt.setTreatment(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROBLEMSTATUS)) {
                noteExt.setProblemStatus(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.EXPOSUREDETAIL)) {
                noteExt.setExposureDetail(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.RELATIONSHIP)) {
                noteExt.setRelationship(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.LIFESTAGE)) {
                noteExt.setLifeStage(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.HIDECPP)) {
                noteExt.setHideCpp(l.getValue());
            } else if (l.getKeyVal().equals(CaseManagementNoteExt.PROBLEMDESC)) {
                noteExt.setProblemDesc(l.getValue());
            }

        }

        return noteExt;
    }

    //TODO
    @POST
    @Path("/getIssueId/{issueCode}")
    @Produces("application/json")
    public IssueTo1 getIssueId(@PathParam("issueCode") String issueCode) {

        issueCode = cppIssueCode(issueCode);

        Issue issues = caseManagementMgr.getIssueInfoByCode(issueCode);

        IssueTo1 issueId = new IssueTo1();
        issueId.setId(issues.getId());

        return issueId;
    }

    @POST
    @Path("/getIssueById/{issueId}")
    @Produces("application/json")
    public IssueTo1 getIssueId(@PathParam("issueId") int issueId) {

        Issue issue = caseManagementMgr.getIssue(String.valueOf(issueId));

        IssueTo1 issueTo = new IssueConverter().getAsTransferObject(getLoggedInInfo(), issue);

        return issueTo;
    }

    @GET
    @Path("/ticklerGetNote/{ticklerNo}")
    @Produces("application/json")
    //{"ticklerNote":{"editor":"oscardoc, doctor","note":"note 2","noteId":6,"observationDate":"2014-09-13T13:18:41-04:00","revision":2}}
    public TicklerNoteResponse ticklerGetNote(@PathParam("ticklerNo") Integer ticklerNo) {
        LoggedInInfo login = getLoggedInInfo();

        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_tickler", "r", null)) {
            throw new jakarta.ws.rs.ForbiddenException("Access Denied");
        }
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_eChart", "r", null)) {
            throw new jakarta.ws.rs.ForbiddenException("Access Denied");
        }

        Integer patient = requireTicklerPatient(ticklerNo, "r");
        TicklerNoteResponse response = new TicklerNoteResponse();
        CaseManagementNoteLink link = caseManagementMgr.getLatestLinkByTableId(CaseManagementNoteLink.TICKLER, Long.valueOf(ticklerNo));

        if (link != null) {
            Long noteId = link.getNoteId();

            CaseManagementNote note = caseManagementMgr.getNote(noteId.toString());

            if (note != null) {
                requireNoteVisibility(login, patient, getProgram(login, login.getLoggedInProviderNo()), note);
                TicklerNoteTo1 tNote = new TicklerNoteTo1();
                tNote.setNoteId(note.getId().intValue());
                tNote.setNote(note.getNote());
                tNote.setRevision(note.getRevision());
                tNote.setObservationDate(note.getObservation_date());
                tNote.setEditor(providerMgr.getProvider(note.getProviderNo()).getFormattedName());
                response.setTicklerNote(tNote);
            }
        }
        return response;
    }

    private Integer requireTicklerPatient(Integer ticklerId, String right) {
        if (ticklerId == null || ticklerId <= 0) throw new jakarta.ws.rs.BadRequestException("Invalid tickler identifier");
        LoggedInInfo actor = getLoggedInInfo();
        Integer patient = noteTicklerManager.getTicklerDemographicNo(actor, ticklerId);
        if (patient == null) throw new jakarta.ws.rs.NotFoundException();
        io.github.carlos_emr.carlos.webserv.rest.util.PatientApiAccess.require(actor, securityInfoManager, "_tickler", right, patient);
        requireNotePatientAccess(actor, patient, right);
        return patient;
    }

    /** Saves a chart note for its authorized tickler. Clients editing a note must send the tickler's current note ID. */
    @POST
    @Path("/ticklerSaveNote")
    @Produces("application/json")
    @Consumes("application/json")
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public RestResponse<String> ticklerSaveNote(ObjectNode json) {

        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_tickler", "w", null)) {
            throw new jakarta.ws.rs.ForbiddenException("Access Denied");
        }
        if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_eChart", "w", null)) {
            throw new jakarta.ws.rs.ForbiddenException("Access Denied");
        }

        if (json == null || !json.path("tickler").isObject()) throw new jakarta.ws.rs.BadRequestException("Tickler is required");
        logger.debug("Note configuration received");

        String strNote = json.get("note") != null ? json.get("note").asText() : null;
        if (StringUtils.isBlank(strNote)) throw new jakarta.ws.rs.BadRequestException("Missing tickler note text");
        Integer noteId = json.get("noteId") != null ? json.get("noteId").asInt() : null;

        logger.debug("Saving note id={}", LogSafe.sanitize(String.valueOf(noteId)));

        ObjectNode tickler = (ObjectNode) json.get("tickler");
        Integer ticklerId = tickler.get("id") != null ? tickler.get("id").asInt() : null;
        Integer demographicNo = tickler.get("demographicNo") != null ? tickler.get("demographicNo").asInt() : null;
        Integer storedPatient = requireTicklerPatient(ticklerId, "w");
        if (!storedPatient.equals(demographicNo)) throw new jakarta.ws.rs.BadRequestException("Tickler patient does not match");
        var lockedTickler = ticklerDao.findForUpdate(ticklerId);
        if (lockedTickler == null) throw new jakarta.ws.rs.NotFoundException();
        if (!storedPatient.equals(lockedTickler.getDemographicNo())) {
            throw new WebApplicationException("Tickler patient changed", Response.Status.CONFLICT);
        }
        if (noteId != null && noteId < 0) throw new jakarta.ws.rs.BadRequestException("Invalid note identifier");

        logger.info("tickler id " + ticklerId + ", demographicNo " + demographicNo);

        Date creationDate = new Date();
        LoggedInInfo loggedInInfo = this.getLoggedInInfo();
        Provider loggedInProvider = loggedInInfo.getLoggedInProvider();
        String actorProgram = getProgram(loggedInInfo, loggedInProvider.getProviderNo());


        CaseManagementNoteLink current = caseManagementMgr.getLatestLinkByTableId(
                CaseManagementNoteLink.TICKLER, ticklerId.longValue());
        CaseManagementNote existingNote = null;
        if (noteId != null && noteId > 0) {
            existingNote = caseManagementMgr.getNote(String.valueOf(noteId));
            if (existingNote == null) throw new jakarta.ws.rs.NotFoundException();
            if (!storedPatient.toString().equals(existingNote.getDemographic_no())) {
                throw new jakarta.ws.rs.BadRequestException("Note patient does not match");
            }
            if (current == null || !Long.valueOf(noteId.longValue()).equals(current.getNoteId())) {
                if (current != null && SpringUtils.getBean(CaseManagementNoteLinkDAO.class).getLinkByNote(noteId.longValue()).stream()
                        .anyMatch(link -> Objects.equals(link.getTableName(), CaseManagementNoteLink.TICKLER)
                                && Objects.equals(link.getTableId(), ticklerId.longValue()))) {
                    requireNoteVisibility(loggedInInfo, storedPatient, actorProgram, existingNote);
                    throw new WebApplicationException("Tickler note changed", Response.Status.CONFLICT);
                }
                throw new jakarta.ws.rs.ForbiddenException("Note is not linked to this tickler");
            }
            requireNoteVisibility(loggedInInfo, storedPatient, actorProgram, existingNote);

        } else if (current != null) {
            throw new WebApplicationException("Tickler note changed", Response.Status.CONFLICT);
        }
        requireProgramNoteWriteAccess(loggedInInfo, storedPatient, actorProgram);

        Issue issue = this.issueDao.findIssueByTypeAndCode("system", "TicklerNote");
        if (issue == null) {
            throw new jakarta.ws.rs.InternalServerErrorException("Tickler note issue is unavailable");
        }
        CaseManagementNote cmn = new CaseManagementNote();
        cmn.setAppointmentNo(0);
        cmn.setArchived(false);
        cmn.setCreate_date(creationDate);
        cmn.setDemographic_no(String.valueOf(demographicNo));
        cmn.setEncounter_type(EncounterUtil.EncounterType.FACE_TO_FACE_WITH_CLIENT.getOldDbValue());
        cmn.setNote(strNote);
        cmn.setObservation_date(creationDate);

        cmn.setProviderNo(loggedInProvider.getProviderNo());
        cmn.setRevision(nextRevision(existingNote));
        cmn.setSigned(true);
        cmn.setSigning_provider_no(loggedInProvider.getProviderNo());
        cmn.setUpdate_date(creationDate);
        String priorHistory = existingNote == null ? null : existingNote.getHistory();
        cmn.setHistory(StringUtils.isBlank(priorHistory) ? strNote : strNote + "\n" + priorHistory);
        //just doing this because the other code does it.
        cmn.setReporter_program_team("null");
        if (existingNote != null) {
            cmn.setUuid(existingNote.getUuid());
            cmn.setProgram_no(StringUtils.defaultIfBlank(existingNote.getProgram_no(), "0"));
            cmn.setReporter_caisi_role(existingNote.getReporter_caisi_role());
        } else {
            cmn.setProgram_no(actorProgram);
            determineNoteRole(cmn, loggedInProvider.getProviderNo(), demographicNo.toString());
        }

        caseManagementMgr.saveNoteSimple(cmn);

        logger.info("note id is " + cmn.getId());


        //save link, so we know what tickler this note is linked to
        CaseManagementNoteLink link = new CaseManagementNoteLink();
        link.setNoteId(cmn.getId());
        link.setTableId(ticklerId.longValue());
        link.setTableName(CaseManagementNoteLink.TICKLER);

        CaseManagementNoteLinkDAO caseManagementNoteLinkDao = (CaseManagementNoteLinkDAO) SpringUtils.getBean(CaseManagementNoteLinkDAO.class);
        caseManagementNoteLinkDao.save(link);


        CaseManagementIssue cmi = caseManagementMgr.getIssueById(demographicNo.toString(), issue.getId().toString());

        if (cmi == null) {
            //save issue..this will make it a "cpp looking" issue in the eChart
            cmi = new CaseManagementIssue();
            cmi.setAcute(false);
            cmi.setCertain(false);
            cmi.setDemographic_no(demographicNo);
            cmi.setIssue_id(issue.getId());
            cmi.setMajor(false);
            cmi.setProgram_id(Integer.parseInt(cmn.getProgram_no()));
            cmi.setResolved(false);
            cmi.setType(issue.getRole());
            cmi.setUpdate_date(creationDate);

            caseManagementMgr.saveCaseIssue(cmi);

        }

        cmn.getIssues().add(cmi);
        caseManagementMgr.updateNote(cmn);


        return RestResponse.successResponse(null);
    }


    private boolean determineNoteRole(CaseManagementNote note, String providerNo, String demographicNo) {
        // Determines what program & role to assign the note to
        ProgramProviderDAO programProviderDao = (ProgramProviderDAO) SpringUtils.getBean(ProgramProviderDAO.class);
        ProviderDefaultProgramDao defaultProgramDao = (ProviderDefaultProgramDao) SpringUtils.getBean(ProviderDefaultProgramDao.class);
        boolean programSet = false;

        if (note.getProgram_no() != null && note.getProgram_no().length() > 0 && !"null".equals(note.getProgram_no())) {
            ProgramProvider pp = programProviderDao.getProgramProvider(note.getProviderNo(), Long.valueOf(note.getProgram_no()));
            if (pp != null) {
                note.setReporter_caisi_role(String.valueOf(pp.getRoleId()));
                programSet = true;
            }
        }

        if (!programSet) {
            List<ProviderDefaultProgram> programs = defaultProgramDao.getProgramByProviderNo(providerNo);
            Map<Program, List<Secrole>> rolesForDemo = getAllProviderAccessibleRolesForDemo(providerNo, demographicNo);
            for (ProviderDefaultProgram pdp : programs) {
                for (Program p : rolesForDemo.keySet()) {
                    if (pdp.getProgramId() == p.getId().intValue()) {
                        List<ProgramProvider> programProviderList = programProviderDao.getProgramProviderByProviderProgramId(providerNo, (long) pdp.getProgramId());

                        note.setProgram_no("" + pdp.getProgramId());
                        note.setReporter_caisi_role("" + programProviderList.get(0).getRoleId());

                        programSet = true;
                    }
                }
            }
        }
        return programSet;
    }

    private Map<Program, List<Secrole>> getAllProviderAccessibleRolesForDemo(String providerNo, String demoNo) {
        ProgramProviderDAO programProviderDao = SpringUtils.getBean(ProgramProviderDAO.class);
        ProgramAccessDAO programAccessDAO = (ProgramAccessDAO) SpringUtils.getBean(ProgramAccessDAO.class);
        SecroleDao secroleDao = (SecroleDao) SpringUtils.getBean(SecroleDao.class);
        RoleProgramAccessDAO roleProgramAccessDao = (RoleProgramAccessDAO) SpringUtils.getBean(RoleProgramAccessDAO.class);
        AdmissionDao admissionDao = (AdmissionDao) SpringUtils.getBean(AdmissionDao.class);

        Map<Program, List<Secrole>> visibleRoles = new HashMap<Program, List<Secrole>>();

        @SuppressWarnings("unchecked")
        List<ProgramProvider> programProviderList = programProviderDao.getProgramProvidersByProvider(providerNo);

        List<Integer> demoPrograms = new ArrayList<Integer>();
        for (Admission a : admissionDao.getCurrentAdmissions(Integer.parseInt(demoNo))) {
            demoPrograms.add(a.getProgramId());
        }

        for (ProgramProvider provider : programProviderList) {
            if (!demoPrograms.contains(provider.getProgram().getId()))
                continue;

            if (!visibleRoles.containsKey(provider.getProgram())) {
                visibleRoles.put(provider.getProgram(), new ArrayList<Secrole>());
            }

            List<Secrole> roleList = visibleRoles.get(provider.getProgram());
            if (!roleList.contains(provider.getRole())) {
                roleList.add(provider.getRole());

                // This role definitely has access to these permissions -> get role names and add to list
                List<DefaultRoleAccess> defaultAccess = roleProgramAccessDao.getDefaultSpecificAccessRightByRole(provider.getRoleId(), "read%notes");
                for (DefaultRoleAccess access : defaultAccess) {
                    String roleName = access.getAccess_type().getName().substring(5, access.getAccess_type().getName().length() - 6);
                    Secrole role = secroleDao.getRoleByName(roleName);
                    if (!roleList.contains(role))
                        roleList.add(role);
                }

                // This role also has access to these permissions -> add them to the list as well
                List<ProgramAccess> programAccess = programAccessDAO.getProgramAccessListByType(provider.getProgramId(), "read%notes");
                for (ProgramAccess access : programAccess) {
                    if (access.getRoles().contains(provider.getRole())) {
                        String roleName = access.getAccessType().getName().substring(5, access.getAccessType().getName().length() - 6);
                        Secrole role = secroleDao.getRoleByName(roleName);
                        if (!roleList.contains(role))
                            roleList.add(role);
                    }
                }
            }
        }

        return visibleRoles;
    }

    @POST
    @Path("/searchIssues")
    @Produces("application/json")
    @Consumes("application/json")
    public AbstractSearchResponse<IssueTo1> search(ObjectNode json, @QueryParam("startIndex") Integer startIndex, @QueryParam("itemsToReturn") Integer itemsToReturn) {
        AbstractSearchResponse<IssueTo1> response = new AbstractSearchResponse<IssueTo1>();

        //if (!securityInfoManager.hasPrivilege(getLoggedInInfo(), "_demographic", "r", null)) {
        //	throw new RuntimeException("Access Denied");
        //}

        String term = json.get("term") != null ? json.get("term").asText() : null;

        if (term != null && term.length() >= 1) {

            ProgramProvider pp = programManager2.getCurrentProgramInDomain(getLoggedInInfo(), getLoggedInInfo().getLoggedInProviderNo());

            CaseManagementManager caseManagementManager = SpringUtils.getBean(CaseManagementManager.class);

            //change to get count, and get the slice
            Integer issuesCount = caseManagementManager.searchIssuesCount(getLoggedInInfo().getLoggedInProviderNo(), (pp != null) ? String.valueOf(pp.getProgramId()) : null, term);

            List<Issue> issues = caseManagementManager.searchIssues(getLoggedInInfo().getLoggedInProviderNo(), (pp != null) ? String.valueOf(pp.getProgramId()) : null, term, startIndex, itemsToReturn);

            List<IssueTo1> results = new IssueConverter().getAllAsTransferObjects(getLoggedInInfo(), issues);

            response.setContent(results);
            response.setTotal(issuesCount);
        }


        return response;
    }


    /**
     * Registers or renews a provider's editing flag for a clinical note.
     *
     * <p>Called by the UI on note open and periodically (~5 min) as a heartbeat.
     * If another provider already holds a flag on this note, returns an error
     * so the UI can warn the current user before they begin editing.</p>
     *
     * @param noteUUID String the unique identifier of the note being edited
     * @param providerNo String the provider number of the editing user
     * @return RestResponse with success if no conflict, or error if another provider is editing
     */
    @POST
    @Path("/setEditingNoteFlag")
    @Produces("application/json")
    public RestResponse<String> setEditingNoteFlag(@QueryParam("noteUUID") String noteUUID, @QueryParam("userId") String providerNo) {
        if (noteUUID == null || noteUUID.trim().isEmpty() || providerNo == null || providerNo.trim().isEmpty())
            return RestResponse.errorResponse("Parameter error");

        ConcurrentHashMap<String, Long> noteList = editList.computeIfAbsent(noteUUID, k -> new ConcurrentHashMap<String, Long>());
        if (editList.size() > MAX_EDIT_LIST_SIZE) {
            clearDanglingFlags();
        }

        boolean success = true;

        if (!noteList.containsKey(providerNo)) { // only check for other editing user when initializing flag
            for (String key : noteList.keySet()) {
                if (!key.equals(providerNo)) {
                    success = false;
                    break;
                }
            }
        }
        noteList.put(providerNo, new Date().getTime());
        editList.put(noteUUID, noteList);
        return success ? RestResponse.successResponse(null) : RestResponse.errorResponse("Note is being edited by another user");
    }

    /**
     * Evicts stale editing flags from the in-memory edit tracker.
     *
     * <p>Any provider flag older than 6 minutes (360,000 ms) is removed, since the UI
     * heartbeat renews every ~5 minutes. The 1-minute grace period accounts for network
     * latency. Notes with no remaining flags are removed entirely.</p>
     */
    private void clearDanglingFlags() {
        long now = new Date().getTime();
        String[] noteUUIDs = editList.keySet().toArray(new String[editList.keySet().size()]);
        for (String uuid : noteUUIDs) {
            ConcurrentHashMap<String, Long> noteList = editList.get(uuid);
            if (noteList == null) continue; // concurrent removal
            String[] providerNos = noteList.keySet().toArray(new String[noteList.keySet().size()]);
            for (String providerNo : providerNos) {
                Long editTime = noteList.get(providerNo);
                if (editTime == null) continue; // concurrent removal
                // 360,000 ms = 6 minutes; UI heartbeat renews every ~5 min, so 6 min means the session is stale
                if (now - editTime >= 360000)
                    noteList.remove(providerNo);
            }
            if (noteList.isEmpty()) editList.remove(uuid);
        }
    }


    /**
     * Checks whether another provider has edited this note since the current provider started editing.
     *
     * <p>Compares timestamps in the edit tracker: if any other provider's timestamp is newer
     * than the current provider's, returns an error so the UI can warn about a concurrent edit.
     * Returns success (no conflict) if the current provider is the only editor or no newer
     * edits exist.</p>
     *
     * @param noteUUID String the unique identifier of the note
     * @param providerNo String the provider number of the current editor
     * @return RestResponse with success if no newer edits exist, or error if another provider edited since
     */
    @POST
    @Path("/checkEditNoteNew")
    @Produces("application/json")
    public RestResponse<String> checkEditNoteNew(@QueryParam("noteUUID") String noteUUID, @QueryParam("userId") String providerNo) {
        if (noteUUID == null || noteUUID.trim().isEmpty() || providerNo == null || providerNo.trim().isEmpty())
            return RestResponse.successResponse(null);

        if (editList.size() > MAX_EDIT_LIST_SIZE) {
            clearDanglingFlags();
        }

        ConcurrentHashMap<String, Long> noteList = editList.get(noteUUID);
        if (noteList == null) return RestResponse.successResponse(null);
        if (noteList.size() == 1 && noteList.containsKey(providerNo)) return RestResponse.successResponse(null);

        long myEditTime = 0;
        if (noteList.containsKey(providerNo)) myEditTime = noteList.get(providerNo);
        boolean hasNewEdit = false;
        for (String key : noteList.keySet()) {
            if (!key.equals(providerNo)) {
                if (noteList.get(key) > myEditTime) {
                    hasNewEdit = true;
                    break;
                }
            }
        }
        // true = no new edit, false = warn about new edit
        return hasNewEdit ? RestResponse.errorResponse("Note has been edited by another user") : RestResponse.successResponse(null);
    }

    /**
     * Removes a provider's editing flag when they finish or cancel editing a note.
     *
     * <p>Silently returns on invalid parameters to avoid UI errors on page unload,
     * where the browser may fire this as a best-effort cleanup request.</p>
     *
     * @param noteUUID String the unique identifier of the note
     * @param providerNo String the provider number to remove from the edit tracker
     */
    @POST
    @Path("/removeEditingNoteFlag")
    public void removeEditingNoteFlag(@QueryParam("noteUUID") String noteUUID, @QueryParam("userId") String providerNo) {
        if (noteUUID == null || noteUUID.trim().isEmpty() || providerNo == null || providerNo.trim().isEmpty()) return;

        ConcurrentHashMap<String, Long> noteList = editList.get(noteUUID);
        if (noteList != null) {
            noteList.remove(providerNo);
            if (noteList.isEmpty()) {
                editList.remove(noteUUID);
            }
        }
    }
}
