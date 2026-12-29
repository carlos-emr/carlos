/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Optional;
import java.util.Objects;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;



/**
 * Struts 2 action for managing prescription deletion and discontinuation operations.
 * <p>
 * This action handles multiple prescription management operations including:
 * <ul>
 * <li>Deleting single or multiple prescriptions</li>
 * <li>Discontinuing prescriptions with reason tracking</li>
 * <li>Clearing prescription stash and re-prescription lists</li>
 * </ul>
 * <p>
 * Every operation that archives a saved drug first confirms the drug belongs to the patient of
 * the caller's Rx session, so a drug id from another chart is refused with 403.
 * <p>
 * All deletion operations archive the drug record rather than performing hard deletes,
 * maintaining audit trail compliance for healthcare data.
 *
 * @since 2006-04-20
 */
@PageController
public final class RxDeleteRxController extends PageSupport {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DrugDao drugDao;
    private final SecurityInfoManager securityInfoManager;

    private static final String PRIVILEGE_UPDATE = "u";
    private final PlatformTransactionManager platformTransactionManager;
    private final SecRoleDao secRoleDao;
    private final CaseManagementManager caseManagementManager;

    public RxDeleteRxController(DrugDao drugDao, SecurityInfoManager securityInfoManager,
            PlatformTransactionManager platformTransactionManager, SecRoleDao secRoleDao,
            CaseManagementManager caseManagementManager) {
        this.drugDao = drugDao;
        this.securityInfoManager = securityInfoManager;
        this.platformTransactionManager = platformTransactionManager;
        this.secRoleDao = secRoleDao;
        this.caseManagementManager = caseManagementManager;
    }

    @RequestMapping(path = "/carlosrx/deleteRx", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "successClearStash", view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String deleteRx(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/deleteRx", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "successClearStash", view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxDeleteRx(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Main execution method that routes to appropriate sub-methods based on parameterValue parameter.
     * <p>
     * Routes to:
     * <ul>
     * <li>Delete2() - Single prescription deletion by ID</li>
     * <li>clearStash() - Clear prescription stash</li>
     * <li>clearReRxDrugList() - Clear re-prescription list</li>
     * <li>Discontinue() - Discontinue prescription with reason</li>
     * </ul>
     * <p>
     * If no method parameter is provided, performs bulk deletion using the drugList parameter.
     *
     * Expected request parameters:
     * <ul>
     * <li>parameterValue - String method name to execute (optional)</li>
     * <li>drugList - Comma-separated drug IDs for bulk deletion (used when no method specified)</li>
     * </ul>
     *
     * @return String action result ("success", "close", etc.) or null for AJAX responses
     * @throws IOException if response writing fails
     * @throws ServletException if servlet processing fails
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // Every dispatch of this action archives drugs or clears staged state: POST-only,
        // refused before anything else (#3908). CSRFGuard does not check GET.
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String method = request.getParameter("parameterValue");
        switch (method == null ? "" : method) {
            case "Delete2":
                return Delete2(request, response);
            case "clearStash":
                return clearStash(request, response);
            case "clearReRxDrugList":
                return clearReRxDrugList(request, response);
            case "Discontinue":
                return Discontinue(request, response);
            default:
                break;
        }
        String providerNo = checkPrivilege(request, PRIVILEGE_UPDATE);

        // Setup variables
        // Archives drugs or clears staged Rx state: only the named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_UPDATE);
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        String ip = request.getRemoteAddr();
        try {

            // Validate every requested drug before archiving any, so a list that mixes in another
            // patient's drug, or a malformed id, is refused as a whole rather than half-applied.
            // A malformed id used to end the loop early and still archive the ids before it (#3908).
            Optional<List<Integer>> parsedDrugIds = parseDrugIds(drugList);
            if (parsedDrugIds.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            List<Integer> drugIds = parsedDrugIds.get();
            List<Drug> drugsToDelete = new ArrayList<>();
            for (int drugId : drugIds) {
                // get original drug; the primitive keeps the AbstractDao#find(int) overload this
                // path has always used (a boxed id would silently pick find(Object)).
                Drug drug = drugDao.find(drugId);
                if (!isOwnedBySessionPatient(drug, bean)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return NONE;
                }
                drugsToDelete.add(drug);
            }
            for (Drug drug : drugsToDelete) {
                if (drugDao.archiveIfActive(drug.getId(), bean.getDemographicNo(), Drug.DELETED, new Date()) != 1) continue;
                // Named by drug id only: the drug and its instructions stay in the (archived) drugs row.
                LogAction.addLog(providerNo, LogConst.DELETE, LogConst.CON_PRESCRIPTION, String.valueOf(drug.getId()), ip, "" + bean.getDemographicNo(), null);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        return SUCCESS;
    }

    /** The comma-separated drug ids of the request, or empty when any of them is malformed. */
    private static Optional<List<Integer>> parseDrugIds(String drugList) {
        List<Integer> drugIds = new ArrayList<>();
        if (drugList == null || drugList.isBlank()) {
            return Optional.of(drugIds);
        }
        for (String rawId : drugList.split(",", -1)) {
            String trimmed = rawId.trim();
            if (!trimmed.matches("\\d{1,9}")) {
                return Optional.empty();
            }
            drugIds.add(Integer.valueOf(trimmed));
        }
        return Optional.of(drugIds);
    }

    /**
     * Deletes a single prescription by ID.
     * <p>
     * Archives the specified prescription and logs the deletion action.
     * This method is typically called via AJAX from the prescription interface.
     *
     * Expected request parameters:
     * <ul>
     * <li>deleteRxId - String in format "prefix_drugId" where drugId is the prescription ID</li>
     * </ul>
     *
     * @return null (AJAX response, no page navigation)
     * @throws IOException if the response cannot be written
     */
    public String Delete2(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        MiscUtils.getLogger().debug("===========================Delete2 RxDeleteRxController========================");
        String providerNo = checkPrivilege(request, PRIVILEGE_UPDATE);

        // Setup variables
        // Archives drugs or clears staged Rx state: only the named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_UPDATE);
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        String ip = request.getRemoteAddr();
        String rawId = request.getParameter("deleteRxId");
        if (rawId == null || !rawId.matches("[^_]+_\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String deleteRxId = rawId.substring(rawId.indexOf('_') + 1);
        try {
            Drug drug = drugDao.find(Integer.parseInt(deleteRxId));
            if (!isOwnedBySessionPatient(drug, bean)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (drugDao.archiveIfActive(drug.getId(), bean.getDemographicNo(), Drug.DELETED, new Date()) != 1) return null;
            LogAction.addLog(providerNo, LogConst.DELETE, LogConst.CON_PRESCRIPTION, deleteRxId, ip, "" + bean.getDemographicNo(), null);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        MiscUtils.getLogger().debug("===========================END Delete2 RxDeleteRxController========================");
        return null;
    }

    /**
     * Clears the prescription stash stored in the session.
     * <p>
     * The stash is a temporary storage area for prescriptions that are being
     * worked on but not yet finalized.
     *
     * @return String "successClearStash" action result
     * @throws IOException if the response cannot be written
     */
    public String clearStash(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        // The other write paths of this action check _rx update; clearing the stash is a write too.
        checkPrivilege(request, PRIVILEGE_UPDATE);
        // Archives drugs or clears staged Rx state: only the named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_UPDATE);
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            // The same patient can be open in two windows. Check and clear atomically
            // so Reset cannot discard a card added or replaced since this page loaded.
            if (CarlosRxFilter.isWorkspace(request) && !matchesDisplayedDrafts(request, bean)) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            bean.clearStash();
        }
        return "successClearStash";
    }

    private boolean matchesDisplayedDrafts(HttpServletRequest request, RxSessionBean bean) {
        if (!Integer.toString(bean.getStashSize()).equals(request.getParameter("draftCount"))) {
            return false;
        }
        for (var card : bean.getStashList()) {
            String revision = request.getParameter("draftRevision_" + card.getRandomId());
            if (revision == null || !revision.equals(card.getDraftRevision())
                    || !Integer.toString(card.getCalculationSequence()).equals(
                            request.getParameter("calculationAck_" + card.getRandomId()))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Clears the re-prescription drug list stored in the session.
     * <p>
     * The re-prescription list tracks drugs that are being re-prescribed
     * (renewed) for the patient. This method clears that list.
     *
     * @return null (AJAX response, no page navigation)
     * @throws IOException if the response cannot be written
     */
    public String clearReRxDrugList(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        checkPrivilege(request, PRIVILEGE_UPDATE);

        // Archives drugs or clears staged Rx state: only the named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_UPDATE);
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        bean.clearReRxDrugIdList();
        //return "successClearStash";
        return null;
    }


    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} update, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Discontinues one of the patient's saved drugs (refused when the drug is another patient's) and files
     * the discontinue note. The reason and comment are kept on the drug; a summary note in the echart is
     * still to be added.
     * <p>
     * The method performs the following operations:
     * <ul>
     * <li>Sets the drug's archived flag to true</li>
     * <li>Sets the archived date to current date</li>
     * <li>Records the discontinuation reason</li>
     * <li>Creates a case management note documenting the discontinuation</li>
     * <li>Logs the action for audit purposes</li>
     * <li>Returns JSON response with drug ID and reason</li>
     * </ul>
     * The archive and the note are one transaction: when the note cannot be saved the drug stays
     * active and the answer is HTTP 500 with {@code RX_DISCONTINUE_FAILED}.
     *
     * Expected request parameters:
     * <ul>
     * <li>drugId - Integer ID of the drug to discontinue</li>
     * <li>reason - String reason for discontinuation</li>
     * <li>comment - String additional comments (optional)</li>
     * <li>drugSpecial - String drug special instructions</li>
     * </ul>
     * The note is filed against the Rx session's patient, never a request-supplied demographic.
     *
     * @return {@code NONE}; a missing patient workspace receives HTTP 409
     * @throws SecurityException when the caller may not update Rx for the patient
     */
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    public String Discontinue(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        String providerNo = checkPrivilege(request, PRIVILEGE_UPDATE);

        // Archives drugs or clears staged Rx state: only the named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_UPDATE);
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        String idStr = request.getParameter("drugId");
        final int id;
        try {
            id = Integer.parseInt(idStr);
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        String reason = request.getParameter("reason");
        if (reason == null || reason.isBlank()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        //String comment = request.getParameter("comment"); //TODO: PUT this in a note

        String ip = request.getRemoteAddr();

        Drug drug = drugDao.find(id);
        if (!isOwnedBySessionPatient(drug, bean)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }

        // Validate the submitting window before changing the medication. A standalone
        // request must not inherit the program captured by a different chart window.
        String chartProgram = ChartProgramContext.token(request) == null ? null
                : ChartProgramContext.resolveForPatient(request, bean.getDemographicNo());
        if (chartProgram != null) {
            // A window can outlive the provider's membership in the captured program.
            new EctProgram(request.getSession()).requireAvailableProgram(providerNo, chartProgram);
        }
        Date date = new Date();
        String logStatement = "Prescription discontinued";
        boolean discontinued;
        try {
            // The archive, its note and the note's link commit together. A failed note leaves the drug
            // active, so the user can try again and the reason and comment still reach the chart.
            discontinued = Boolean.TRUE.equals(new TransactionTemplate(platformTransactionManager)
                    .execute(status -> {
                        // The database transition, rather than the earlier read, arbitrates simultaneous
                        // discontinuations. Only its winner may file a note or change the original reason.
                        if (drugDao.archiveIfActive(id, bean.getDemographicNo(), reason, date) != 1) {
                            return Boolean.FALSE;
                        }
                        createDiscontinueNote(request, bean.getDemographicNo(), drug, chartProgram, providerNo);
                        return Boolean.TRUE;
                    }));
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Prescription discontinuation was rolled back", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"RX_DISCONTINUE_FAILED\"}");
            return NONE;
        }
        if (!discontinued) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"STALE_RX_DISCONTINUE\"}");
            return NONE;
        }

        LogAction.addLog(providerNo, LogConst.DISCONTINUE, LogConst.CON_PRESCRIPTION, "" + drug.getId(), ip, "" + drug.getDemographicId(), logStatement);

        Hashtable d = new Hashtable();
        d.put("id", "" + id);
        d.put("reason", reason);
        response.setContentType("application/json");
        ObjectNode jsonArray = (ObjectNode) objectMapper.valueToTree(d);
        response.getWriter().write(jsonArray.toString()); // nosemgrep: java.servlets.security.servletresponse-writer-xss.servletresponse-writer-xss, java.servlets.security.servletresponse-writer-xss-deepsemgrep.servletresponse-writer-xss-deepsemgrep -- JSON API response with application/json content-type

        return NONE;
    }

    /**
     * Creates a case management note documenting the discontinuation of a prescription.
     * <p>
     * This method creates a comprehensive clinical note that includes:
     * <ul>
     * <li>Drug special instructions</li>
     * <li>Discontinuation reason</li>
     * <li>Discontinuation comment</li>
     * <li>Provider and program information</li>
     * </ul>
     * <p>
     * The note is linked to the drug record via CaseManagementNoteLink for
     * complete audit trail and clinical documentation.
     *
     * Expected request parameters:
     * <ul>
     * <li>reason - String reason for discontinuation</li>
     * <li>comment - String additional comments about discontinuation</li>
     * </ul>
     *
     * @param request HttpServletRequest containing discontinuation details
     * @param sessionDemographicNo the Rx session's patient, already verified to own the drug
     * @param drug the discontinued medication, with its stored identity and directions
     * @param chartProgram program selected in the submitting chart, or null for the provider default
     * @param user provider authorized to discontinue this medication, also used for the audit log
     */
    private void createDiscontinueNote(HttpServletRequest request, int sessionDemographicNo, Drug drug,
                                       String chartProgram, String user) {
        //create a note and store this info in casemanagement_note table
        //note_id, update_date, observation_date, demographic_no, provider_no, note:, signed, include_issue_innote, archived, position, uuid
        //signing_provider_no, encounter_type:  billing_code:  program_no, reporter_caisi_role, reporter_program_team, history, password, locked
        CaseManagementNote cmn = new CaseManagementNote();
        //get parameter values
        Date now = EDocUtil.getDmsDateTimeAsDate();
        String demoNo = String.valueOf(sessionDemographicNo);
        String strNote = java.util.Objects.toString(drug.getSpecial(), "") + "\nDiscontinued reason: " + request.getParameter("reason") + "\nDiscontinued comment: " + request.getParameter("comment");
        HttpSession se = request.getSession();
        String programNo = chartProgram != null ? chartProgram : new EctProgram(se).getProgram(user);

        //set parameter values
        cmn.setUpdate_date(now);
        cmn.setObservation_date(now);
        cmn.setDemographic_no(demoNo);
        cmn.setProviderNo(user);
        cmn.setNote(strNote);
        cmn.setSigned(true);
        cmn.setSigning_provider_no(user);
        cmn.setProgram_no(programNo);

        SecRole doctorRole = secRoleDao.findByName("doctor");
        // A clinic can rename or remove the role. The note is still filed, without a role.
        cmn.setReporter_caisi_role(
                doctorRole == null || doctorRole.getId() == null ? "0" : doctorRole.getId().toString());

        cmn.setReporter_program_team("0");
        cmn.setLocked(false);
        cmn.setHistory(strNote);
        //cmn.setPosition(0);
        //save note
        Long note_id = caseManagementManager.saveNoteSimpleReturnID(cmn);
        if (note_id == null || note_id <= 0) {
            throw new IllegalStateException("Discontinuation note was not saved");
        }

        //create an entry in casemgmt note link
        CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
        cmnl.setTableName(CaseManagementNoteLink.DRUGS);
        cmnl.setTableId(drug.getId().longValue());
        cmnl.setNoteId(note_id);


        EDocUtil.addCaseMgmtNoteLink(cmnl);
    }

    /**
     * Whether {@code drug} exists and belongs to the patient of the caller's Rx session. The
     * {@code _rx} privilege says the caller may prescribe, not that a request-supplied drug id is
     * theirs to archive; without this a drug id from another chart could be deleted or
     * discontinued. {@code Drug.getDemographicId()} is a nullable {@code Integer}.
     */
    private static boolean isOwnedBySessionPatient(Drug drug, RxSessionBean bean) {
        return drug != null && Objects.equals(drug.getDemographicId(), bean.getDemographicNo());
    }

    /**
     * Answers a non-POST request with 405 and {@code Allow: POST}.
     *
     * @return {@code true} when the request was refused and the caller must return {@code NONE}
     * @throws IOException when the error cannot be sent
     */
    private boolean refuseUnlessPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if ("POST".equals(request.getMethod())) {
            return false;
        }
        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
        return true;
    }

    private String checkPrivilege(HttpServletRequest request, String privilege) {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !securityInfoManager.hasPrivilege(login, "_rx", privilege, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        return login.getLoggedInProviderNo();
    }

    /**
     * Comma-separated list of drug IDs for bulk deletion operations.
     * <p>
     * This property is set by Struts 2 when the drugList parameter is present
     * in the request. Used by the default execute() method for bulk deletions.
     */
    @FormField
    private String drugList = null;

    /**
     * Gets the comma-separated list of drug IDs for bulk deletion.
     *
     * @return String comma-separated drug IDs, or null if not set
     */
    public String getDrugList() {
        return this.drugList;
    }

    /**
     * Sets the comma-separated list of drug IDs for bulk deletion.
     * <p>
     * This setter is called automatically by Struts 2 when the drugList
     * parameter is present in the request.
     *
     * @param RHS String comma-separated drug IDs
     */
    public void setDrugList(String RHS) {
        this.drugList = RHS;
    }
}
