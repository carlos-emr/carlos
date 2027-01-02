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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.casemgmt.web.formbeans.CaseManagementEntryFormBean;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterPatientContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import java.io.IOException;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Endpoints managing chart note edit lock leases: take, move to this window, renew, and release.
 * All endpoints reject the retired {@code method} parameter and delegate lock writes to
 * {@link NoteLockService}.
 *
 * @since 2026-12-31
 */
@Controller
public class CaseManagementNoteLockController {

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final CaseManagementEntrySupport support;
    private final NoteLockService noteLockService;
    private final EncounterDraftService encounterDrafts;

    /**
     * Creates the note lock controller.
     *
     * @param support CaseManagementEntrySupport shared authorization and request helpers
     * @param noteLockService NoteLockService transactional lock mutations and lookups
     * @param encounterDrafts EncounterDraftService owned lock lookup and renewal
     */
    public CaseManagementNoteLockController(CaseManagementEntrySupport support,
                                            NoteLockService noteLockService,
                                            EncounterDraftService encounterDrafts) {
        this.support = support;
        this.noteLockService = noteLockService;
        this.encounterDrafts = encounterDrafts;
    }

    /**
     * Probes or acquires the edit lock on a note and writes the lock state as JSON.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the JSON response or error status
     * @throws IOException if writing the JSON response fails
     */
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    @PostMapping(value = "/CaseManagementEntryTakeNoteLock", params = "!method")
    @RequiresPrivilege("_demographic")
    public void isNoteEdited(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!support.requireNoteLockAccess(request, response)) {
            return;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();

        String demoNo = support.getDemographicNo(request);
        Long noteId = support.authorizedNoteLockReference(request, response,
                request.getParameter("noteId"), demoNo, loggedInInfo);
        if (noteId == null) {
            return;
        }
        String ipAddress = request.getRemoteAddr();
        String sessionId = request.getSession().getId();

        logger.debug("WEB isNoteEdited CALLED");
        CasemgmtNoteLock casemgmtNoteLock = noteLockService.acquire(
                noteId, Integer.parseInt(demoNo), providerNo, ipAddress, sessionId);

        String ret = "unlocked";
        if (casemgmtNoteLock.isLocked()) {
            ret = "other";
        } else if (casemgmtNoteLock.isLockedBySameUser()) {
            ret = "user";
        } else {
            EncounterDraftService.storeCachedNoteLock(request.getSession(), "casemgmtNoteLock" + demoNo,
                    casemgmtNoteLock);
        }

        Map<String, String> jsonMap = new HashMap<>();
        jsonMap.put("isNoteEdited", ret);
        ObjectNode json = OBJECT_MAPPER.valueToTree(jsonMap);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(json.toString());
    }

    /**
     * Moves the authenticated provider's own note lock to this HTTP session and IP address.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any refusal status
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @PostMapping(value = "/CaseManagementEntryMoveNoteLock", params = "!method")
    @RequiresPrivilege(value = "_demographic", level = SecurityInfoManager.WRITE)
    public void updateNoteLock(HttpServletRequest request, HttpServletResponse response) {
        if (!support.requireNoteLockAccess(request, response)) {
            return;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String demoNo = EncounterPatientContext.requireDemographicNo(request);
        String value = request.getParameter("noteId");
        HttpSession session = request.getSession();
        CasemgmtNoteLock cached = null;
        if (value == null || "null".equalsIgnoreCase(value)) {
            // The classic chart omits noteId. Recover only its authenticated patient's own cache.
            Object saved = session.getAttribute("casemgmtNoteLock" + demoNo);
            if (!(saved instanceof CasemgmtNoteLock lock)) {
                return;
            }
            cached = lock;
            if (!Integer.valueOf(demoNo).equals(cached.getDemographicNo())
                    || !loggedInInfo.getLoggedInProviderNo().equals(cached.getProviderNo())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            value = cached.getNoteId() == null ? null : cached.getNoteId().toString();
        }
        Long noteId = support.authorizedNoteLockReference(request, response, value, demoNo, loggedInInfo);
        if (noteId == null) {
            return;
        }
        CasemgmtNoteLock casemgmtNoteLock;
        if (cached != null) {
            casemgmtNoteLock = cached.getId() == null ? null : noteLockService.find(cached.getId());
        } else if (noteId == 0L) {
            // Every provider writing a new note holds a lock on note 0; recover this provider's own.
            casemgmtNoteLock = noteLockService.findNewNoteLock(
                    Integer.valueOf(demoNo), loggedInInfo.getLoggedInProviderNo(), session.getId());
        } else {
            casemgmtNoteLock = noteLockService.findByNoteDemo(Integer.valueOf(demoNo), noteId);
        }
        if (casemgmtNoteLock == null) {
            logger.warn("updateNoteLock: lock not found - lock may have been released");
            return;
        }
        if (!Integer.valueOf(demoNo).equals(casemgmtNoteLock.getDemographicNo())
                || !noteId.equals(casemgmtNoteLock.getNoteId())
                || !loggedInInfo.getLoggedInProviderNo().equals(casemgmtNoteLock.getProviderNo())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (cached != null && !Objects.equals(cached.getId(), casemgmtNoteLock.getId())) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return;
        }
        // Move conditionally only while the row still matches the provider and session that were read.
        Date now = new Date();
        if (noteLockService.moveToSession(casemgmtNoteLock.getId(), casemgmtNoteLock.getProviderNo(),
                casemgmtNoteLock.getSessionId(), request.getRemoteAddr(), session.getId(), now) != 1) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return;
        }
        casemgmtNoteLock.setIpAddress(request.getRemoteAddr());
        casemgmtNoteLock.setSessionId(session.getId());
        casemgmtNoteLock.setLockAcquired(now);
        logger.debug("UPDATING LOCK DEMO {} LOCK IP {}", LogSafe.sanitize(demoNo),
                LogSafe.sanitize(casemgmtNoteLock.getIpAddress()));
        EncounterDraftService.storeCachedNoteLock(session, "casemgmtNoteLock" + demoNo, casemgmtNoteLock);
    }

    /**
     * Renews the lease for a note lock already owned by this HTTP session without acquiring one.
     * Answers 204 when renewed and 200 otherwise (with {@code X-Carlos-Note-Lock-Lost} when certain).
     *
     * @param request HttpServletRequest the current POST request (with {@code autoRefresh=true} from the chart)
     * @param response HttpServletResponse the response receiving status 204 or 200
     */
    @PostMapping(value = "/CaseManagementEntryRenewNoteLock", params = "!method")
    @RequiresPrivilege("_demographic")
    public void renewNoteLock(HttpServletRequest request, HttpServletResponse response) {
        if (!support.requireNoteLockAccess(request, response)) {
            return;
        }
        String demoNo = EncounterPatientContext.requireDemographicNo(request);
        Long noteId = support.compactNoteReference(response, request.getParameter("noteId"));
        if (noteId == null) {
            return;
        }
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session editor selected by authenticated chart context
        if (request.getSession().getAttribute(ChartProgramContext.formKey(request, demoNo))
                instanceof CaseManagementEntryFormBean form) {
            form.touch();
        }
        boolean renewed = encounterDrafts.ownedNoteLock(request, response, demoNo, noteId, true) != null;
        response.setStatus(renewed ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_OK);
    }

    /**
     * Idempotently releases the requested provider/patient/note lock owned by this HTTP session
     * and refreshes the patient's cached lock to another lock this session still holds, if any.
     *
     * @param request HttpServletRequest the current POST request
     * @param response HttpServletResponse the response receiving any error status
     */
    @PostMapping(value = "/CaseManagementEntryReleaseNoteLock", params = "!method")
    @RequiresPrivilege("_demographic")
    public void releaseNoteLock(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = support.requireLoggedInInfo(request);
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String demoNo = support.getDemographicNo(request);
        String noteId = request.getParameter("noteId");
        HttpSession session = request.getSession();
        ChartProgramContext.formKey(request, demoNo);

        try {
            int selectedPatient = Integer.parseInt(demoNo);
            long selectedNote = Long.parseLong(noteId);
            int released = noteLockService.removeForSession(providerNo, selectedPatient,
                    selectedNote, session.getId());
            if (released > 0) {
                noteLockService.refreshAfterRelease(session, selectedPatient, selectedNote, providerNo);
            }
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        } catch (RuntimeException failure) {
            logger.warn("Note lock release or cache refresh failed: {}", LogSafe.exceptionTrace(failure));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }
}
