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
 * Modifications made by CARLOS Contributors in 2026: preflight imported medication reconciliation.
 */

package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.carlosrx.CarlosRxFilter;
import io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import java.util.concurrent.CopyOnWriteArrayList;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.model.DigitalSignature;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.enumerator.ModuleType;
import io.github.carlos_emr.carlos.managers.DigitalSignatureManager;
import io.github.carlos_emr.carlos.managers.PrescriptionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.data.UniqueMedicationList;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@PageController
public final class RxRePrescribeController extends PageSupport {
    private static final String PRIVILEGE_READ = "r";
    private static final String PRIVILEGE_WRITE = "w";

    private static final Logger logger = MiscUtils.getLogger();
    private final SecurityInfoManager securityInfoManager;
    private final PrescriptionManager prescriptionManager;
    private final DigitalSignatureManager digitalSignatureManager;
    private final CaseManagementManager caseManagementManager;

    public RxRePrescribeController(SecurityInfoManager securityInfoManager, PrescriptionManager prescriptionManager,
            DigitalSignatureManager digitalSignatureManager, CaseManagementManager caseManagementManager) {
        this.securityInfoManager = securityInfoManager;
        this.prescriptionManager = prescriptionManager;
        this.digitalSignatureManager = digitalSignatureManager;
        this.caseManagementManager = caseManagementManager;
    }

    @RequestMapping(path = "/carlosrx/rePrescribe", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "reprint", view = "/WEB-INF/jsp/carlosrx/ViewScript2.jsp")
    public String rePrescribe(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String drugList) throws IOException {
        return execute(request, response, drugList);
    }

    @RequestMapping(path = "/carlosrx/rePrescribe2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    @Outcome(name = "repcbLongTerm", view = "/WEB-INF/jsp/carlosrx/prescribe.jsp")
    @Outcome(name = "represcribe", view = "/WEB-INF/jsp/carlosrx/prescribe.jsp")
    public String rePrescribe2(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String drugList) throws IOException {
        return execute(request, response, drugList);
    }

    @RequestMapping(path = "/rx/rePrescribe", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "reprint", view = "/WEB-INF/jsp/rx/ViewScript2.jsp")
    public String rxRePrescribe(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String drugList) throws IOException {
        return execute(request, response, drugList);
    }

    @RequestMapping(path = "/rx/rePrescribe2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    @Outcome(name = "repcbLongTerm", view = "/WEB-INF/jsp/rx/prescribe.jsp")
    @Outcome(name = "represcribe", view = "/WEB-INF/jsp/rx/prescribe.jsp")
    public String rxRePrescribe2(HttpServletRequest request, HttpServletResponse response,
            @RequestParam(required = false) String drugList) throws IOException {
        return execute(request, response, drugList);
    }

    /**
     * Dispatches on {@code method}: reprints update the named patient's print audit trail, while
     * re-prescribe methods stage copies into that patient's stash. Both require POST and
     * {@code _rx} write for the explicitly named patient, as does {@code saveDigitalSignature}.
     *
     * @return the dispatched method's result
     */
    public String execute(HttpServletRequest request, HttpServletResponse response,
            String drugList) throws IOException {
        String method = request.getParameter("method");
        if ("reprint2".equals(method)) {
            return reprint2(request, response);
        } else if ("represcribe".equals(method)) {
            return represcribe(request, response, drugList);
        } else if ("saveReRxDrugIdToStash".equals(method)) {
            return saveReRxDrugIdToStash(request, response);
        } else if ("represcribe2".equals(method)) {
            return represcribe2(request, response);
        } else if ("repcbAllLongTerm".equals(method)) {
            return repcbAllLongTerm(request, response);
        } else if ("represcribeMultiple".equals(method)) {
            return represcribeMultiple(request, response);
        }
        return reprint(request, response, drugList);
    }

    /**
     * Loads a saved script for reprinting and records the print for the explicitly named patient
     * ({@code _rx} write).
     *
     * @return the reprint result, or {@code NONE} after an error response
     */
    public String reprint(HttpServletRequest request, HttpServletResponse response,
            String drugList) throws IOException {
        // Reprinting records a print on the script and puts the patient into reprint mode: POST-only
        // (#3908), and the script number is validated before any lookup instead of failing in
        // parseInt. The legacy rx/rePrescribe form posts it.
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        if (drugList == null || !drugList.matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Print() persists audit history: require write on the explicitly named patient (#3585).
        RxSessionBean sessionBeanRX =
                RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_WRITE);
        if (sessionBeanRX == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        RxSessionBean beanRX = new RxSessionBean();
        beanRX.setDemographicNo(sessionBeanRX.getDemographicNo());
        beanRX.setProviderNo(sessionBeanRX.getProviderNo());

        String script_no = drugList;

        String ip = request.getRemoteAddr();

        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> list = rxData.getPrescriptionsByScriptNo(Integer.parseInt(script_no), sessionBeanRX.getDemographicNo());
        if (list.isEmpty()) {
            // Not this patient's script (or none): nothing to reprint, and neither the script's
            // comment nor an empty reprint entry may be exposed under this patient (#3908).
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // The reprint is audited by the script and its medication row ids; the drug names and
        // instructions it prints are clinical text and are not copied into the audit log.
        StringBuilder auditStr = new StringBuilder("drugIds=");
        for (int idx = 0; idx < list.size(); ++idx) {
            Prescription p = list.get(idx);
            // Preserve every persisted line, including the same drug with different instructions.
            beanRX.getStashList().add(p);
            beanRX.setStashIndex(beanRX.getStashSize() - 1);
            auditStr.append(idx == 0 ? "" : ",").append(p.getDrugId());
        }

        String auditAction = recordPrintOrView(request, list, loggedInInfo);

        String comment = rxData.getScriptComment(script_no);

        // The reprint is kept per patient, never session-wide, so another patient's window cannot
        // render it (#3908). beanRX holds database prescriptions of the resolved patient only.
        RxReprintWorkspace.Entry stored = RxReprintWorkspace.store(request.getSession(), beanRX, comment);
        RxReprintWorkspace.pinForRequest(request, stored);
        request.setAttribute("rePrint", "true");
        request.setAttribute("comment", comment);

        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), auditAction, LogConst.CON_PRESCRIPTION, script_no, ip, "" + beanRX.getDemographicNo(), auditStr.toString());

        return "reprint";
    }

    /** A voided CARLOS Rx script can only be viewed. Its original print history must stay intact. */
    private String recordPrintOrView(HttpServletRequest request, List<Prescription> lines, LoggedInInfo caller) {
        if (CarlosRxFilter.isWorkspace(request) && lines.stream().anyMatch(Prescription::isVoidedOrSuperseded)) {
            return LogConst.READ;
        }
        if (!lines.getLast().Print(caller)) {
            throw new IllegalStateException("Could not record prescription reprint");
        }
        return LogConst.REPRINT;
    }

    /**
     * Loads a saved script of the explicitly named patient into that patient's {@link RxReprintWorkspace}
     * entry and records the print; the script is looked up for that patient only ({@code _rx} write).
     *
     * @return {@code null} when ViewScript2 can render the reprint, or {@code NONE} after an error response
     */
    public String reprint2(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Records a print on the script and puts the patient into reprint mode: POST-only, like
        // reprint(), because CSRFGuard does not check GET (#3908). SearchDrug3's reprint2() posts.
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Print() persists audit history: require write on the explicitly named patient (#3585).
        RxSessionBean sessionBeanRX =
                RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_WRITE);
        if (sessionBeanRX == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        RxSessionBean beanRX = new RxSessionBean();
        beanRX.setDemographicNo(sessionBeanRX.getDemographicNo());
        beanRX.setProviderNo(sessionBeanRX.getProviderNo());

        String script_no = request.getParameter("scriptNo");
        if (script_no == null || !script_no.matches("\\d{1,9}")) {
            logger.warn("Invalid scriptNo in reprint2");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        long parsedScriptNo = Long.parseLong(script_no);
        if (parsedScriptNo > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Invalid scriptNo");
        }
        int scriptNo = (int) parsedScriptNo;
        String ip = request.getRemoteAddr();
        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> list = rxData.getPrescriptionsByScriptNo(scriptNo, sessionBeanRX.getDemographicNo());
        if (list.isEmpty()) {
            // Not this patient's script (or none): nothing to reprint, and neither the script's
            // comment nor an empty reprint entry may be exposed under this patient (#3908).
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // The reprint is audited by the script and its medication row ids; the drug names and
        // instructions it prints are clinical text and are not copied into the audit log.
        StringBuilder auditStr = new StringBuilder("drugIds=");
        for (int idx = 0; idx < list.size(); ++idx) {
            Prescription p = list.get(idx);
            // Preserve every persisted line, including the same drug with different instructions.
            beanRX.getStashList().add(p);
            beanRX.setStashIndex(beanRX.getStashSize() - 1);
            auditStr.append(idx == 0 ? "" : ",").append(p.getDrugId());
        }
        String auditAction = recordPrintOrView(request, list, loggedInInfo);

        String comment = rxData.getScriptComment(script_no);
        // The reprinted script, its comment and the "reprinting" state are kept per patient: the
        // old session-wide tmpBeanRX / rePrint / comment put every other open Rx window into
        // reprint mode showing this patient's script (#3908). beanRX and comment come from the
        // database for the resolved patient only.
        RxReprintWorkspace.Entry stored = RxReprintWorkspace.store(request.getSession(), beanRX, comment);
        RxReprintWorkspace.pinForRequest(request, stored);
        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), auditAction, LogConst.CON_PRESCRIPTION, script_no, ip, "" + beanRX.getDemographicNo(), auditStr.toString());

        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Legacy form path: stages copies of the drugs in {@code drugList}.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so {@code saveDrug()} archives it when its
     * replacement is saved.
     *
     * @return {@code represcribe}, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String represcribe(HttpServletRequest request, HttpServletResponse response,
            String drugList) throws IOException {
        // Staging changes the patient's stash: POST-only, refused before anything else (#3908).
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean beanRX = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (beanRX == null) {
            response.sendRedirect("error.html");
            return null;
        }
        StringBuilder auditStr = new StringBuilder();
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();

            List<Integer> requestedIds = new ArrayList<>();
            for (String rawDrugId : drugList.split(",")) {
                int drugId = parseLegacyDrugId(rawDrugId);
                if (drugId < 0) {
                    break;
                }
                requestedIds.add(drugId);
            }
            var selection = rxData.getRenewalSelection(beanRX.getDemographicNo(), requestedIds);
            List<Prescription> reviewedSources = new ArrayList<>();
            for (int drugId : requestedIds) {
                Prescription oldRx = selection.get(drugId);
                if (isOwnedByBeanPatient(oldRx, beanRX)) {
                    if (oldRx.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
                    oldRx.requireSafeImportedRenewal();
                    reviewedSources.add(oldRx);
                } else {
                    logger.warn("Skipped re-prescribe of a drug that does not belong to the Rx window's patient");
                }
            }
            for (Prescription source : reviewedSources) {
                auditStr.append(stageLegacyCopy(request, loggedInInfo, beanRX, rxData, source.getDrugId(), source));
            }
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (Exception e) {
            logger.error("Unexpected error occurred. ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        return SUCCESS;
    }

    /** The ids of the patient's long-term drugs: every prescription with {@code showall}, else the current ones. */
    private static List<Integer> longTermDrugIds(CaseManagementManager caseManagementManager, LoggedInInfo loggedInInfo,
                                                 Integer demoNo, boolean showall) {
        List<Drug> prescriptDrugs = showall
                ? caseManagementManager.getPrescriptions(loggedInInfo, demoNo, true)
                : caseManagementManager.getCurrentPrescriptions(demoNo);
        List<Integer> listLongTermMed = new ArrayList<>();
        for (Drug prescriptDrug : prescriptDrugs) {
            // The display list includes linked charts. Their medications must be renewed there.
            if (demoNo.equals(prescriptDrug.getDemographicId())
                    && prescriptDrug.isLongTerm() && UniqueMedicationList.isActive(prescriptDrug)) {
                listLongTermMed.add(prescriptDrug.getId());
            }
        }
        return listLongTermMed;
    }

    /** The legacy drug list's next id, or -1 for a malformed one, which ends the list as it always did. */
    private static int parseLegacyDrugId(String rawDrugId) {
        try {
            return Integer.parseInt(rawDrugId);
        } catch (NumberFormatException e) {
            logger.error("Unexpected error. ({})", e.getClass().getSimpleName());
            return -1;
        }
    }

    /** Stages a copy of {@code oldRx} for the legacy re-prescribe and returns its audit line. */
    private String stageLegacyCopy(HttpServletRequest request,
            LoggedInInfo loggedInInfo, RxSessionBean beanRX, RxPrescriptionData rxData,
                                   int drugId, RxPrescriptionData.Prescription oldRx) {
        // create copy of Prescription
        RxPrescriptionData.Prescription rx = rxData.newPrescription(beanRX.getProviderNo(), beanRX.getDemographicNo(), oldRx);
        RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
        rx.setSpecial(RxUtil.trimSpecial(rx));
        stageReRxCopy(loggedInInfo, beanRX, rx, drugId, null);
        request.setAttribute("BoxNoFillFirstLoad", "true");
        return rx.getAuditString() + "\n";
    }

/**
 * Saves or updates a digital signature association with a prescription.
 * 
 * This method associates a digital signature with an existing prescription script,
 * allowing prescriptions to be digitally signed by providers. The signature ID
 * can be null to remove an existing signature association.
 * 
 * @return NONE after a handled response; null only when the missing RxSessionBean
 *         branch redirects to error.html
 * @throws IOException if there's an error redirecting to the error page
 * @throws RuntimeException if the user lacks write privileges for prescriptions
 * 
 * Expected request parameters:
 * - digitalSignatureId: Integer ID of the digital signature (optional, can be null)
 * - scriptId: String ID of the prescription script (required)
 */
@RequestMapping(path = {"/carlosrx/saveDigitalSignature", "/rx/saveDigitalSignature"},
        method = {RequestMethod.GET, RequestMethod.POST})
public String saveDigitalSignature(HttpServletRequest request, HttpServletResponse response) throws IOException {
    if (!"POST".equals(request.getMethod())) {
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return NONE;
    }

    // Validate user session and privileges
    LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
    checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

    // The window's patient, named explicitly (ViewScript2 posts demographicNo) and authorised at
    // patient level; never the active-patient fallback, which with two charts open is the other
    // patient (#3908). The script below must belong to this patient.
    RxSessionBean sessionBeanRX =
        RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", PRIVILEGE_WRITE);
    if (sessionBeanRX == null) {
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return NONE;
    }

    // Extract and validate digital signature ID from request (can be null to remove signature)
    String digitalSignatureIdParam = request.getParameter("digitalSignatureId");
    // A null parameter is legitimate: it CLEARS the link. A present one must name a real signature,
    // which means positive — "0" matches the digit pattern but is not an id. Storing 0 would leave
    // the row and the fax path permanently disagreeing: digital_signature_id is then non-null, so
    // ViewScript2's faxTargetSigned lights the Fax button, while resolveSignatureImage looks up
    // signature 0, finds no metadata, and refuses the fax as unsigned — after having overwritten
    // whatever stamp the row carried.
    int parsedDigitalSignatureId = digitalSignatureIdParam == null
            ? 0 : parsePositiveInt(digitalSignatureIdParam);
    if (digitalSignatureIdParam != null && parsedDigitalSignatureId <= 0) {
        logger.warn("Invalid digitalSignatureId rejected");
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }
    Integer digitalSignatureId = digitalSignatureIdParam == null ? null : parsedDigitalSignatureId;

    // Extract and validate required script ID parameter.
    //
    // Accept the same range the callers emit. ViewScript2's firstValidScriptId admits 1-10 digits
    // that parse to a POSITIVE int, so a 9-digit cap here would reject a legitimate high script
    // number and leave the drawn signature unlinked while the page believed it was saved. Parse
    // defensively even so: 10 digits can still overflow an int (9999999999), and that must be a
    // 400 like any other malformed id, never a 500.
    String scriptId = request.getParameter("scriptId");
    int scriptNo = parsePositiveInt(scriptId);
    if (scriptNo <= 0) {
        logger.warn("Invalid scriptId rejected");
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return NONE;
    }
    
    // Capture client IP for audit logging
    String ip = request.getRemoteAddr();
    
    // scriptId is request-supplied, and the check above is a GLOBAL _rx write check (null target).
    // Without this, any user holding _rx write could attach or clear a signature on any patient's
    // prescription by walking script ids. Resolve the row first and re-check the right against the
    // patient it actually belongs to. The signature itself is bound to that patient and prescriber
    // below before its id may be attached.
    // Fully qualified: this file's unqualified `Prescription` is RxPrescriptionData.Prescription,
    // while the manager returns the persisted model type.
    io.github.carlos_emr.carlos.commn.model.Prescription targetPrescription =
        prescriptionManager.getPrescription(loggedInInfo, Integer.valueOf(scriptNo));
    if (targetPrescription == null || targetPrescription.getDemographicId() == null) {
        logger.warn("Digital signature not linked: prescription not found");
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
        return NONE;
    }
    if (targetPrescription.getDemographicId() != sessionBeanRX.getDemographicNo()) {
        // A script of another patient than the window's: refuse before any change.
        logger.warn("Digital signature not linked: prescription does not belong to the window's patient");
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return NONE;
    }
    RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
            targetPrescription.getDemographicId(), "_rx", PRIVILEGE_WRITE);
    // Signing and clearing are prescriber acts, not merely patient-chart mutations. A covering
    // provider with patient Rx write must not replay this prescriber's existing signature onto a
    // different script, or clear the prescriber's signed link, even when the patient is the same.
    if (!Objects.equals(loggedInInfo.getLoggedInProviderNo(), targetPrescription.getProviderNo())) {
        // Paren form, as every failed security-object check reports (the reason is in the comment above).
        throw new SecurityException("missing required sec object (_rx)");
    }
    if (digitalSignatureId != null) {
        DigitalSignature signature = digitalSignatureManager.getDigitalSignatureMetadata(digitalSignatureId);
        if (signature == null || signature.getModuleType() != ModuleType.PRESCRIPTION
                || !Objects.equals(signature.getDemographicId(), targetPrescription.getDemographicId())
                || !Objects.equals(signature.getProviderNo(), targetPrescription.getProviderNo())) {
            logger.warn("Digital signature not linked: it does not belong to the prescription's patient and prescriber");
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
    }
    // The link is what makes the script "signed" for the fax gate. If the row does not exist the
    // manager returns false; report that as a failure rather than a 200, otherwise the page would
    // treat the script as stored-signed (and enable Fax) for a signature that was never linked.
    if (!prescriptionManager.setPrescriptionSignature(loggedInInfo, scriptNo, digitalSignatureId)) {
        logger.warn("Digital signature not linked: prescription not found");
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
        return NONE;
    }
    
    // Log the action for audit trail
    // Note: Using REPRINT constant as this is related to prescription printing/signing workflow
    // The patient logged is the PERSISTED prescription's, never the session bean's. scriptId is
    // request-supplied and is authorized above against the row it actually resolves to, so the two
    // can differ; recording the bean's patient would file this signature event under whichever
    // chart happens to be open rather than the one that was signed.
    LogAction.addLog(loggedInInfo.getLoggedInProviderNo(),
                      LogConst.REPRINT,
                      LogConst.CON_PRESCRIPTION, 
                      scriptId, 
                      ip, 
                      String.valueOf(targetPrescription.getDemographicId()));
    
    // A successful HTTP response alone could be a followed login/error redirect. Let the
    // browser recognize this exact completed write before enabling outbound fax controls.
    response.setHeader("X-Carlos-Signature-Write", "written");
    return NONE;
}

    @RequestMapping(path = "/carlosrx/prescribing", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String prescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return viewPrescribing(request, response);
    }

    @RequestMapping(path = "/rx/prescribing", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxPrescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return viewPrescribing(request, response);
    }

    /** Render the authorised patient's prescribing workspace without replacing its draft. */
    public String viewPrescribing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_READ);
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        return SUCCESS;
    }

    /** Validate the source before loading any saved drug or changing the patient's draft. */
    private Integer requestedDrugId(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String value = request.getParameter("drugId");
        if (value != null && value.matches("[0-9]{1,10}")) {
            try {
                int id = Integer.parseInt(value);
                if (id > 0) {
                    return id;
                }
            } catch (NumberFormatException e) {
                // Ten digits can still exceed the database's integer identifier range.
            }
        }
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages a copy of one saved drug ({@code drugId}) in the same request that records it for ReRx
     * archival.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so {@code saveDrug()} archives it when its
     * replacement is saved.
     *
     * @return {@code null} (AJAX) or after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String saveReRxDrugIdToStash(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Staging changes the patient's stash: POST-only, refused before anything else (#3908).
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        MiscUtils.getLogger().debug("================in saveReRxDrugIdToStash  of RxRePrescribeController.java=================");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Staging a copy of a saved drug is an Rx write; this entry point had no privilege check.
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        Integer drugId = requestedDrugId(request, response);
        if (drugId == null) {
            return NONE;
        }
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();
            // get original drug
            RxPrescriptionData.Prescription oldRx = rxData.getPrescriptionIfPresent(drugId);
            if (oldRx == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            if (!isOwnedByBeanPatient(oldRx, bean)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (oldRx.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo(), oldRx); // set writtendate, rxdate,enddate=null.
            Long rand = RxStashIds.nextUnique(bean, RxStashIds.DEFAULT_BOUND);
            rx.setRandomId(rand);

            request.setAttribute("BoxNoFillFirstLoad", "true");
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            // trim Special
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx));
            stageReRxCopy(loggedInInfo, bean, rx, drugId, new ArrayList<>());

        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error staging prescription ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        MiscUtils.getLogger().debug("================end saveReRxDrugIdToStash of RxRePrescribeController.java=================");
        return null;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages a copy of one saved drug ({@code drugId}).
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so {@code saveDrug()} archives it when its
     * replacement is saved.
     *
     * @return the staged-card result, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String represcribe2(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Staging changes the patient's stash: POST-only, refused before anything else (#3908).
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        MiscUtils.getLogger().debug("================in represcribe2 of RxRePrescribeController.java=================");
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean beanRX = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (beanRX == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        StringBuilder auditStr = new StringBuilder();
        Integer drugId = requestedDrugId(request, response);
        if (drugId == null) {
            return NONE;
        }
        try {
            RxPrescriptionData rxData = new RxPrescriptionData();
            // get original drug
            RxPrescriptionData.Prescription oldRx = rxData.getPrescription(drugId);
            if (!isOwnedByBeanPatient(oldRx, beanRX)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return NONE;
            }
            if (oldRx.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(beanRX.getProviderNo(), beanRX.getDemographicNo(), oldRx); // set writtendate, rxdate,enddate=null.

            // The page names this card's key (rand = its UI ref id) before the reply renders it; keep
            // it only when it is well formed and unused in this stash, else draw a unique one (#3908).
            long rand = RxStashIds.acceptOrNext(beanRX, request.getParameter("rand"), 10_001);
            rx.setRandomId(rand);

            request.setAttribute("BoxNoFillFirstLoad", "true");
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            // trim Special
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            List<RxPrescriptionData.Prescription> listReRx = new ArrayList<Prescription>();
            rx.setDiscontinuedLatest(RxUtil.checkDiscontinuedBefore(rx));
            stageReRxCopy(loggedInInfo, beanRX, rx, drugId, listReRx);

            auditStr.append(rx.getAuditString() + "\n");

            // RxUtil.printStashContent(beanRX);
            RxWriteScriptController.setRenderedCards(request, beanRX, listReRx);
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error staging prescription ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }

        return "represcribe";
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages copies of all of the patient's long-term medications.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so {@code saveDrug()} archives it when its
     * replacement is saved.
     *
     * @return the staged-card result, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String repcbAllLongTerm(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Staging changes the patient's stash: POST-only, refused before anything else (#3908).
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean beanRX = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (beanRX == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        StringBuilder auditStr = new StringBuilder();
        // String idList = request.getParameter("drugIdList");

        Integer demoNo = Integer.parseInt(request.getParameter("demoNo"));
        // Only stage the long-term drugs of the patient this Rx window belongs to (#3875; also the
        // follow-up noted on PR #3369): demoNo is request input.
        if (demoNo.intValue() != beanRX.getDemographicNo()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        // showall is a flag value, not a security decision (IMPROPER_UNICODE is suppressed above).
        boolean showall = "true".equalsIgnoreCase(request.getParameter("showall"));
        List<Integer> listLongTermMed = longTermDrugIds(caseManagementManager, loggedInInfo, demoNo, showall);


        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> reviewedLongTermSources = new ArrayList<>();
        try {
            var selection = rxData.getRenewalSelection(beanRX.getDemographicNo(), listLongTermMed);
            for (Integer sourceId : listLongTermMed) {
                Prescription source = selection.get(sourceId);
                if (!isOwnedByBeanPatient(source, beanRX)) {
                    response.sendError(HttpServletResponse.SC_FORBIDDEN);
                    return NONE;
                }
                if (source.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
                source.requireSafeImportedRenewal();
                // Recheck the loaded source in case its status changed after the initial listing.
                if (source.isLongTerm() && source.isCurrent()) reviewedLongTermSources.add(source);
            }
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        }
        List<RxPrescriptionData.Prescription> listLongTerm = new ArrayList<Prescription>();
        for (Prescription oldRx : reviewedLongTermSources) {
            Long rand = RxStashIds.nextUnique(beanRX, RxStashIds.DEFAULT_BOUND);
            int drugId = oldRx.getDrugId();

            // create copy of Prescription
            RxPrescriptionData.Prescription rx = rxData.newPrescription(beanRX.getProviderNo(), beanRX.getDemographicNo(), oldRx);

            request.setAttribute("BoxNoFillFirstLoad", "true");

            // give prescript a random id.
            rx.setRandomId(rand);
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);

            stageReRxCopy(loggedInInfo, beanRX, rx, drugId, listLongTerm);
            auditStr.append(rx.getAuditString() + "\n");

        }
        // RxUtil.printStashContent(beanRX);
        RxWriteScriptController.setRenderedCards(request, beanRX, listLongTerm);

        return "repcbLongTerm";
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * Stages copies of the drugs in {@code drugIds} (or, without it, of the ReRx list). Staged sources are
     * added to the ReRx list, never replacing it, so a source staged by an earlier batch is still archived.
     *
     * Each source drug must belong to the patient (a drug of another patient is skipped or refused), and each
     * staged source id is recorded once on the ReRx list so {@code saveDrug()} archives it when its
     * replacement is saved.
     *
     * @return {@code represcribe}, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String represcribeMultiple(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Staging changes the patient's stash: POST-only, refused before anything else (#3908).
        if (refuseUnlessPost(request, response)) {
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        checkPrivilege(loggedInInfo, PRIVILEGE_WRITE);

        // Staging must name its window's patient; never stage on the no-patient fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            // An AJAX caller follows a redirect to a 200 error page and would treat it as staged:
            // answer 409 instead (#3908).
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // Accept drug IDs passed directly in request to avoid race condition with
        // the async session-update call from the checkbox handler.
        // When present, treat them as the source of truth for this request rather
        // than merging into the session-backed list (which a late async call could repopulate).
        String drugIdsParam = request.getParameter("drugIds");
        List<String> reRxDrugList;
        if (drugIdsParam != null && !drugIdsParam.isBlank()) {
            reRxDrugList = new ArrayList<>();
            int malformedIds = 0;
            for (String id : drugIdsParam.split(",")) {
                String trimmed = id.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                try {
                    int parsedId = Integer.parseInt(trimmed);
                    if (parsedId > 0) {
                        String normalizedId = Integer.toString(parsedId);
                        if (!reRxDrugList.contains(normalizedId)) {
                            reRxDrugList.add(normalizedId);
                        }
                    }
                } catch (NumberFormatException _) {
                    malformedIds++;
                }
            }
            if (malformedIds > 0) {
                logger.warn("represcribeMultiple: skipped {} malformed drug id(s)", malformedIds);
            }
        } else {
            reRxDrugList = new ArrayList<>(bean.getReRxDrugIdList());
        }
        // Resolve the complete batch before changing the stash. Missing rows may be skipped,
        // but a failed lookup must not silently produce a successful, incomplete prescription.
        RxPrescriptionData rxData = new RxPrescriptionData();
        List<Prescription> sources = new ArrayList<>();
        try {
            var requestedIds = reRxDrugList.stream().map(Integer::valueOf).toList();
            var selection = rxData.getRenewalSelection(bean.getDemographicNo(), requestedIds);
            for (int drugId : requestedIds) {
                Prescription source = selection.get(drugId);
                if (isOwnedByBeanPatient(source, bean)) {
                    if (source.isVoidedOrSuperseded()) return refuseVoidedOrder(response);
                    source.requireSafeImportedRenewal();
                    sources.add(source);
                } else {
                    logger.warn("Skipped re-prescribe of a missing drug or one not owned by the Rx window's patient");
                }
            }
        } catch (CdsMedicationCompatibilityException | ConflictingInstructionsException | Drug.InvalidDoseRangeException review) {
            return refuseRenewalForReview(response, review);
        } catch (RuntimeException e) {
            logger.error("Unable to load the re-prescribe selection ({})", e.getClass().getSimpleName());
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return NONE;
        }
        CopyOnWriteArrayList<RxPrescriptionData.Prescription> listReRxDrug = new CopyOnWriteArrayList<Prescription>();
        // Source ids staged below. Each must be on the bean's ReRx list until the save: saveDrug()
        // archives a re-prescribed source only when its id is in that list (archiveReRxDrugs).
        int staged = 0;
        for (Prescription oldRx : sources) {
            Long rand = RxStashIds.nextUnique(bean, RxStashIds.DEFAULT_BOUND);
            RxPrescriptionData.Prescription rx = rxData.newPrescription(bean.getProviderNo(), bean.getDemographicNo(), oldRx);
            rx.setRandomId(rand);
            RxUtil.normalizeCarriedQuantity(rx, rx.getQuantity(), rx.getUnitName());
            String spec = RxUtil.trimSpecial(rx);
            rx.setSpecial(spec);
            stageReRxCopy(loggedInInfo, bean, rx, oldRx.getDrugId(), listReRxDrug);
            staged++;
        }
        // Counts only: drug ids and prescriptions correlate to the patient's chart.
        logger.debug("represcribeMultiple: {} requested, {} staged", reRxDrugList.size(), staged);
        RxWriteScriptController.setRenderedCards(request, bean, listReRxDrug);
        return "represcribe";
    }

    public void p(String s) {
        MiscUtils.getLogger().debug(s);
    }

    public void p(String s, String s1) {
        MiscUtils.getLogger().debug(s + "=" + s1);
    }


    /** Publishes the completed replacement and its archival source together to concurrent saves. */
    // This is the same application-owned monitor as the bean's synchronized stash accessors.
    @SuppressWarnings("java:S2445")
    static void stageReRxCopy(LoggedInInfo loggedInInfo, RxSessionBean bean,
                             RxPrescriptionData.Prescription rx, int sourceDrugId,
                             List<RxPrescriptionData.Prescription> renderedCards) {
        synchronized (bean) {
            // addStashItem preloads interactions after inserting. Keep the source recorded even
            // if that preload fails; archival still requires a successfully saved replacement.
            recordReRxSource(bean, sourceDrugId);
            int stagedBefore = bean.getStashSize();
            bean.setStashIndex(bean.addStashItem(loggedInInfo, rx));
            // A card is drawn exactly when the stash gained this copy. addStashItem decides what
            // counts as the same card (two saved drugs of one brand are two cards); asking a second,
            // different rule drew no card for the second drug while its copy was still staged, and
            // Save then refused the window's cards as stale (#6915).
            if (renderedCards != null && bean.getStashSize() > stagedBefore) {
                renderedCards.add(rx);
            }
        }
    }

    /**
     * Records an ownership-checked source drug on the bean's ReRx list, once. {@code saveDrug()}
     * archives a re-prescribed source only when its id is listed and its replacement was saved, so
     * every staging path records its source here; a repeated id is not added twice, and ids staged
     * by earlier requests are kept (#3908).
     *
     * @param bean         the Rx window's bean, whose patient owns the source drug
     * @param sourceDrugId the saved drug being re-prescribed
     */
    static void recordReRxSource(RxSessionBean bean, int sourceDrugId) {
        String id = String.valueOf(sourceDrugId);
        if (!bean.getReRxDrugIdList().contains(id)) {
            bean.addReRxDrugIdList(id);
        }
    }

    /**
     * Answers a non-POST request with 405 and {@code Allow: POST}. CSRFGuard does not check GET, so
     * a link or image tag could otherwise stage drugs into a patient's stash.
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

    /** Keep corrected orders in the history, without copying them into a new prescription. */
    private String refuseVoidedOrder(HttpServletResponse response) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "voided-order");
        response.sendError(HttpServletResponse.SC_CONFLICT, "A voided or superseded order cannot be renewed.");
        return NONE;
    }

    /**
     * Preserves the reason a renewal needs clinical review for the prescribing page.
     *
     * @param review the source validation failure
     * @return the action result after sending the refusal
     * @throws IOException when the response cannot be sent
     */
    private String refuseRenewalForReview(HttpServletResponse response, RuntimeException review) throws IOException {
        if (review instanceof ConflictingInstructionsException) {
            response.setHeader("X-Carlos-Rx-Review", "dispensing");
        } else if (review instanceof Drug.InvalidDoseRangeException) {
            response.setHeader("X-Carlos-Rx-Review", "dose-range");
        }
        if (review instanceof CdsMedicationCompatibilityException) {
            response.setHeader("X-Carlos-Rx-Review", "cds-reconciliation");
        }
        response.sendError(HttpServletResponse.SC_CONFLICT, review.getMessage());
        return NONE;
    }

    /**
     * Whether a saved drug belongs to the Rx window's patient. The drug ids the staging calls take
     * are request input: without this a drug id from another chart was copied, with its dosing and
     * instructions, into this patient's stash and could be saved for them (#3875).
     *
     * @param source the saved drug being copied, or {@code null} when it was not found
     * @param bean   the Rx window's bean
     * @return {@code true} only when both are present and belong to the same patient
     */
    static boolean isOwnedByBeanPatient(RxPrescriptionData.Prescription source, RxSessionBean bean) {
        return source != null && bean != null && bean.getDemographicNo() > 0
                && source.getDemographicNo() == bean.getDemographicNo();
    }

    private void checkPrivilege(LoggedInInfo loggedInInfo, String privilege) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", privilege, null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
    }

    /** Parses a positive signed database identifier, returning -1 for malformed or overflow input. */
    private static int parsePositiveInt(String value) {
        if (value == null || !value.matches("\\d{1,10}")) {
            return -1;
        }
        try {
            int parsed = Integer.parseInt(value);
            return parsed > 0 ? parsed : -1;
        } catch (NumberFormatException _) {
            return -1;
        }
    }
}
