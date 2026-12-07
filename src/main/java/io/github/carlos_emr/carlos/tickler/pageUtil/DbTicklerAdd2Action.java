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

package io.github.carlos_emr.carlos.tickler.pageUtil;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementIssueDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.dao.IssueDAO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.model.Issue;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.TicklerAttachmentService;
import io.github.carlos_emr.carlos.documentManager.data.TicklerAttachmentParameters;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.Date;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.Set;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action that migrates the server-side logic from {@code tickler/dbTicklerAdd.jsp}.
 *
 * <p>Processes POST form submissions from {@code ticklerAdd.jsp} to create new ticklers.
 * Attachments chosen in the shared picker (and the legacy forward-from-document
 * {@code docType}/{@code docId} pair, folded into its type) are stored through
 * {@link TicklerAttachmentService}, which verifies every id belongs to the patient.
 * Optionally writes the tickler message to the patient's encounter chart as a
 * {@link CaseManagementNote} when the {@code writeToEncounter} parameter is set.
 *
 * <p>On success the action forwards to {@code /WEB-INF/jsp/tickler/dbTicklerAdd.jsp},
 * which renders the sentinel {@code <span>} elements read by {@code ticklerAdd.jsp}'s
 * {@code iframe.onload} handler:
 * <ul>
 *   <li>{@code #tickler-save-ok} – tickler saved successfully</li>
 *   <li>{@code #tickler-save-ok-link-failed} – saved but one or more attachments were refused</li>
 *   <li>{@code #tickler-write-encounter-failed} – saved but encounter note failed</li>
 * </ul>
 *
 * <p>Security: requires {@code _tickler} write privilege. POST method enforced.
 *
 * @since 2026-04-05
 */
public final class DbTicklerAdd2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private final transient TicklerManager ticklerManager;
    private final transient TicklerAttachmentService ticklerAttachmentService;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public DbTicklerAdd2Action() {
        this(SpringUtils.getBean(TicklerManager.class),
                SpringUtils.getBean(TicklerAttachmentService.class),
                SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param ticklerManager TicklerManager the injected collaborator
     * @param ticklerAttachmentService TicklerAttachmentService the injected collaborator
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public DbTicklerAdd2Action(TicklerManager ticklerManager,
            TicklerAttachmentService ticklerAttachmentService,
            SecurityInfoManager securityInfoManager) {
        this.ticklerManager = ticklerManager;
        this.ticklerAttachmentService = ticklerAttachmentService;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Creates a new tickler, stores its picker attachments, and optionally writes
     * the message to the patient's encounter chart.
     *
     * @return {@link #SUCCESS} to forward to the view JSP, or {@link #NONE} on redirect/error
     * @throws SecurityException if the user lacks {@code _tickler} write privilege
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    @Override
    public String execute() throws Exception {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // Security check — requires _tickler write privilege
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", null)) {
            response.sendRedirect(request.getContextPath() + "/securityError?type=_tickler");
            return NONE;
        }

        // Enforce POST
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        String moduleId = request.getParameter("demographic_no");
        // The creator is the authenticated provider. The form still posts user_no, but a hidden
        // field is client-controlled and must not decide who is recorded as the author.
        String docCreator = Objects.toString(loggedInInfo.getLoggedInProviderNo(), "");
        String docDate = request.getParameter("xml_appointment_date");
        String ticklerMessage = Objects.toString(request.getParameter("ticklerMessage"), "");
        String priority = request.getParameter("priority");
        String taskAssignedTo = Objects.toString(request.getParameter("task_assigned_to"), "");
        String docType = request.getParameter("docType");
        String docId = request.getParameter("docId");
        String parentAjaxId = request.getParameter("parentAjaxId");
        String updateParent = request.getParameter("updateParent");

        if (moduleId == null || moduleId.trim().isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing demographic_no");
            return NONE;
        }

        Tickler tickler = new Tickler();
        try {
            tickler.setDemographicNo(Integer.parseInt(moduleId));
        } catch (NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic_no");
            return NONE;
        }

        Date serviceDate;
        try {
            serviceDate = TicklerFormDate.parse(docDate);
        } catch (IllegalArgumentException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid service date");
            return NONE;
        }
        if (tickler.getDemographicNo() <= 0 || docCreator.isBlank() || taskAssignedTo.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing tickler fields");
            return NONE;
        }

        io.github.carlos_emr.carlos.commn.model.Provider recipient = SpringUtils.getBean(
                io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class).getProvider(taskAssignedTo);
        if (recipient == null || !"1".equals(recipient.getStatus())) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return "recipientRefused";
        }
        tickler.setUpdateDate(new Date());
        if (priority != null && priority.equalsIgnoreCase("High")) {
            tickler.setPriority(Tickler.PRIORITY.High);
        } else if (priority != null && priority.equalsIgnoreCase("Low")) {
            tickler.setPriority(Tickler.PRIORITY.Low);
        }
        tickler.setTaskAssignedTo(taskAssignedTo);
        tickler.setCreator(docCreator);
        tickler.setMessage(ticklerMessage);

        tickler.setServiceDate(serviceDate);
        tickler.setCreateDate(new Date());

        boolean writeToEncounter = "true".equals(request.getParameter("writeToEncounter"));
        String canonicalDemoNo = Integer.toString(tickler.getDemographicNo());
        if (writeToEncounter) {
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, canonicalDemoNo,
                    "_eChart", SecurityInfoManager.WRITE);
            PatientRecordAccess.require(securityInfoManager, loggedInInfo, canonicalDemoNo,
                    "_casemgmt.notes", SecurityInfoManager.WRITE);
        }

        boolean rowsAffected = false;
        try {
            rowsAffected = ticklerManager.addTickler(loggedInInfo, tickler);
            if (!rowsAffected) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid tickler");
                return NONE;
            }
            if (tickler.getId() == null || tickler.getId() <= 0) {
                throw new IllegalStateException("Saved tickler has no identifier");
            }
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to add tickler", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Failed to save tickler");
            return NONE;
        }

        int ticklerNo = tickler.getId();

        // Attachments: the picker's per-type selections plus the legacy forward-from-document
        // pair, folded into its type so each type is synchronised exactly once. Every id is
        // verified against the tickler's patient by the service; a refused set is reported to
        // the opener as a warning while the tickler itself stays saved.
        boolean ticklerLinkFailed = false;
        if (ticklerNo > 0) {
            Map<DocumentType, Set<String>> submitted = new EnumMap<>(DocumentType.class);
            if (TicklerAttachmentParameters.isSubmitted(request)) {
                submitted.putAll(TicklerAttachmentParameters.read(request));
            }
            DocumentType forwardedType = TicklerAttachmentParameters.fromLegacyDocType(docType);
            if (forwardedType != null && docId != null && !docId.trim().isEmpty()
                    && !"null".equalsIgnoreCase(docId.trim())) {
                // A legacy lab forward names its source in docType (HL7, MDS, ...); keep it with
                // the id so ownership is checked against that source's routing.
                String forwardedId = forwardedType == DocumentType.LAB
                        ? TicklerAttachmentParameters.labValue(TicklerAttachmentParameters.legacyLabSource(docType), docId.trim())
                        : docId.trim();
                submitted.computeIfAbsent(forwardedType, type -> new LinkedHashSet<>()).add(forwardedId);
            } else if (forwardedType == null && docType != null && !docType.trim().isEmpty()) {
                // The code itself is request input and adds nothing operationally, so it stays out
                // of the log line; the tickler id is enough to trace the forward.
                MiscUtils.getLogger().warn("Ignoring unknown forwarded docType for ticklerNo={}", ticklerNo);
                ticklerLinkFailed = true;
            }
            if (!submitted.isEmpty()) {
                try {
                    ticklerAttachmentService.syncAttachments(loggedInInfo, tickler, submitted);
                } catch (SecurityException | IllegalArgumentException e) {
                    MiscUtils.getLogger().warn("Refused tickler attachments for ticklerNo={}: {}",
                            ticklerNo, LogSafe.sanitize(e.getMessage()));
                    ticklerLinkFailed = true;
                } catch (Exception e) {
                    MiscUtils.getLogger().error("Failed to store tickler attachments for ticklerNo={}", ticklerNo, e);
                    ticklerLinkFailed = true;
                }
            }
        }

        // Optionally write the tickler message to the patient's encounter chart
        boolean writeToEncounterFailed = false;
        if (writeToEncounter && rowsAffected && ticklerNo > 0) {
            try {
                Provider loggedInProvider = loggedInInfo.getLoggedInProvider();
                String noteProviderNo = (loggedInProvider != null && loggedInProvider.getProviderNo() != null
                        && !loggedInProvider.getProviderNo().isBlank())
                        ? loggedInProvider.getProviderNo()
                        : docCreator;
                Date creationDate = new Date();

                // Build a signed encounter note mirroring CaseManagementEntry2Action.ticklerSaveNote()
                CaseManagementNote cmn = new CaseManagementNote();
                cmn.setAppointmentNo(0);
                cmn.setArchived(false);
                cmn.setCreate_date(creationDate);
                cmn.setDemographic_no(canonicalDemoNo);
                // Use the "global.tickler" i18n label as the encounter type to distinguish
                // tickler-originated notes from clinical face-to-face encounter notes
                String ticklerEncounterType = ResourceBundle
                        .getBundle("oscarResources", request.getLocale())
                        .getString("global.tickler");
                cmn.setEncounter_type(ticklerEncounterType);
                cmn.setNote(ticklerMessage);
                cmn.setObservation_date(creationDate);
                cmn.setProviderNo(noteProviderNo);
                cmn.setRevision("1");
                cmn.setSigned(true);
                cmn.setSigning_provider_no(noteProviderNo);
                cmn.setUpdate_date(creationDate);
                cmn.setHistory(ticklerMessage);
                cmn.setReporter_program_team("null");

                // Resolve the provider's default program and CAISI role for the note
                String progNo = new EctProgram(request.getSession()).getProgram(noteProviderNo);
                cmn.setProgram_no(progNo);
                CaseManagementEntry2Action.determineNoteRole(cmn, noteProviderNo, canonicalDemoNo);

                CaseManagementManager caseManagementMgr = SpringUtils.getBean(CaseManagementManager.class);
                caseManagementMgr.saveNoteSimple(cmn);

                // Link the encounter note to this tickler
                CaseManagementNoteLink noteLink = new CaseManagementNoteLink();
                noteLink.setNoteId(cmn.getId());
                noteLink.setTableId(Long.valueOf(ticklerNo));
                noteLink.setTableName(CaseManagementNoteLink.TICKLER);
                CaseManagementNoteLinkDAO noteLinkDao = SpringUtils.getBean(CaseManagementNoteLinkDAO.class);
                noteLinkDao.save(noteLink);

                // Associate with TicklerNote issue so it appears in the encounter CPP section
                IssueDAO issueDao = SpringUtils.getBean(IssueDAO.class);
                Issue issue = issueDao.findIssueByTypeAndCode("system", "TicklerNote");
                if (issue != null) {
                    CaseManagementIssue cmi = caseManagementMgr.getIssueById(canonicalDemoNo, issue.getId().toString());
                    if (cmi == null) {
                        cmi = new CaseManagementIssue();
                        cmi.setAcute(false);
                        cmi.setCertain(false);
                        cmi.setDemographic_no(tickler.getDemographicNo());
                        cmi.setIssue_id(issue.getId());
                        cmi.setMajor(false);
                        String progNoStr = cmn.getProgram_no();
                        int programId = 0;
                        if (progNoStr != null && !progNoStr.isEmpty()) {
                            try {
                                programId = Integer.parseInt(progNoStr);
                            } catch (NumberFormatException nfe) {
                                MiscUtils.getLogger().error(
                                        "Non-numeric program_no on CaseManagementNote: " + LogSafe.sanitize(progNoStr), nfe);
                            }
                        }
                        cmi.setProgram_id(programId);
                        cmi.setResolved(false);
                        cmi.setType(issue.getRole());
                        cmi.setUpdate_date(creationDate);
                        CaseManagementIssueDAO caseManagementIssueDao =
                                SpringUtils.getBean(CaseManagementIssueDAO.class);
                        caseManagementIssueDao.saveIssue(cmi);
                    }
                    cmn.getIssues().add(cmi);
                    caseManagementMgr.saveNoteSimple(cmn);
                } else {
                    MiscUtils.getLogger().warn(
                            "TicklerNote issue not found in database — tickler note saved without issue link");
                }
            } catch (SecurityException denied) {
                throw denied;
            } catch (Exception e) {
                MiscUtils.getLogger().error(
                        "Failed to write tickler to encounter for ticklerNo=" + ticklerNo, e);
                writeToEncounterFailed = true;
            }
        }

        request.setAttribute("rowsAffected", rowsAffected);
        request.setAttribute("ticklerLinkFailed", ticklerLinkFailed);
        request.setAttribute("writeToEncounterFailed", writeToEncounterFailed);
        request.setAttribute("parentAjaxId", parentAjaxId);
        request.setAttribute("updateParent", updateParent);

        return SUCCESS;
    }
}
