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
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.managers.PrescriptionSignatureStampService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.MiscUtils;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxViewScriptController extends PageSupport {
    private static final String SAVE_AND_PRINT = "saveAndPrint";

    private final SecurityInfoManager securityInfoManager;
    private final PrescriptionSignatureStampService signatureStampService;
    private final RxStashSaveService stashSaves;

    RxViewScriptController(PrescriptionSignatureStampService signatureStampService,
            SecurityInfoManager securityInfoManager, RxStashSaveService stashSaves) {
        this.signatureStampService = signatureStampService;
        this.securityInfoManager = securityInfoManager;
        this.stashSaves = stashSaves;
    }

    @RequestMapping(path = "/carlosrx/viewScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/carlosrx/ViewScript2.jsp")
    public String viewScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/viewScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "viewScript", view = "/WEB-INF/jsp/rx/ViewScript2.jsp")
    public String rxViewScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Builds a read-only prescription view for GET/HEAD. An explicit, CSRF-protected
     * POST may first save and stamp the script, subject to prescription write permission.
     *
     * <p>Three paths, in order:</p>
     * <ul>
     *   <li><strong>Reprint</strong> — renders the reprinted stash read-only. Nothing is saved and
     *       nothing is stamped, so reprinting a historical script cannot duplicate or re-sign it.</li>
     *   <li><strong>Already persisted</strong> — the stash's script number is reused as-is.</li>
     *   <li><strong>Unsaved</strong> — requires {@code _rx} write, then saves the script and applies
     *       the prescriber's signature stamp when one is configured.</li>
     * </ul>
     *
     * @return {@code "viewScript"} to render the view, or {@code null} when the request has already
     *         been answered with a redirect
     * @throws SecurityException when an unsaved stash would be persisted without {@code _rx} write
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        if ("true".equals(request.getParameter(SAVE_AND_PRINT)) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // Setup variables


        HttpSession session = request.getSession();
        RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            if (RxSessionBeanResolver.requestedDemographicNo(request) <= 0) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            response.sendRedirect("error.html");
            return null;
        }

        // Reprint's AJAX response opens a separate view request. Another window may have
        // selected a different reprint in between; authorize and pin the requested saved script
        // instead of adopting that newer workspace. Legacy Save And Print sends literal "null".
        String requestedScriptId = request.getParameter("scriptId");
        if ("true".equals(request.getParameter(SAVE_AND_PRINT))
                && (requestedScriptId == null || requestedScriptId.isEmpty() || "null".equals(requestedScriptId))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (requestedScriptId != null && !requestedScriptId.isEmpty() && !"null".equals(requestedScriptId)) {
            return viewRequestedScript(request, response, bean, requestedScriptId, loggedInInfo);
        }

        // Reprint mode. reprint2 (RxRePrescribeController) loads the reprinted script into this
        // patient's RxReprintWorkspace entry; ViewScript2.jsp then renders that entry, NOT the
        // live RxSessionBean. The entry is looked up for the patient this request resolved to, so
        // a reprint in another patient's window neither switches this view into reprint mode nor
        // renders that patient's script here (#3908). Nothing may be persisted or stamped here: the
        // live stash is whatever the prescriber has pending — possibly nothing (saving it would
        // insert an orphan prescription row) or re-prescribed items that still carry their
        // ORIGINAL script number (saving would be skipped and that historical script would be
        // re-signed). A reprint shows the signature stored when the script was first printed, or
        // the pad if it never was.
        RxReprintWorkspace.Entry reprint = RxReprintWorkspace.find(session, bean.getDemographicNo());
        RxReprintWorkspace.pinForRequest(request, reprint);
        if (reprint != null) {
            String reprintedScriptId = persistedScriptId(reprint.bean());
            if (reprintedScriptId != null) {
                request.setAttribute("scriptId", reprintedScriptId);
            }
            return "viewScript";
        }

        // Resolve the session/reprint first, then hold only the bean monitor through the save
        // preconditions and persistence. Closing a card cannot invalidate a preview mid-save.
        synchronized (bean) {
            return viewStashLocked(request, response, bean, loggedInInfo);
        }
    }

    private String viewRequestedScript(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean liveBean, String scriptId, LoggedInInfo loggedInInfo) throws IOException {
        boolean saveAndPrint = "true".equals(request.getParameter(SAVE_AND_PRINT));
        if (saveAndPrint) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            if (!RxSessionBeanResolver.isRequestForBeanPatient(request, liveBean)) {
                response.sendError(HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null)) {
                throw new SecurityException("missing required sec object (_rx)");
            }
            RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo,
                    liveBean.getDemographicNo(), "_rx", "w");
        }
        RxPreviewSnapshot snapshot;
        try {
            snapshot = RxPreviewSnapshot.load(liveBean.getDemographicNo(), scriptId);
        } catch (IllegalArgumentException e) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (snapshot == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        // Sign exactly the saved result acknowledged to this window, never whichever live stash
        // or reprint another window selected afterward. The service rechecks persisted ownership
        // and updates these request-local drugs with the new signature for immediate rendering.
        if (saveAndPrint && signatureStampService.applyStampToScript(loggedInInfo, snapshot.bean(), snapshot.scriptId()) != null) {
            request.setAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED, Boolean.TRUE);
        }
        request.setAttribute("scriptId", snapshot.scriptId());
        request.setAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, snapshot);
        RxReprintWorkspace.pinForRequest(request, saveAndPrint ? null
                : new RxReprintWorkspace.Entry(snapshot.bean(), snapshot.comment()));
        return "viewScript";
    }

    private String viewStashLocked(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean, LoggedInInfo loggedInInfo) throws IOException {
        // Viewing an empty/new prescription is not a write. In particular, do not
        // create an orphan prescription row or apply a stamp when there are no drugs.
        if (bean.getStashSize() == 0) {
            return "viewScript";
        }

        // Reuse an already-persisted script instead of writing a duplicate. This action is reached
        // via popForm2 after "Save And Print", where updateSaveAllDrugs already persisted the stash
        // (each item now carries its drugs row id and the shared script_no). Calling saveScript
        // again here created a SECOND prescription — and duplicate drugs rows — for a single
        // prescribing action. Only save when the stash is not yet persisted.
        String scriptId = persistedScriptId(bean);
        if (!"POST".equals(request.getMethod())) {
            // Preview navigation, reload and prefetch must never create a prescription or
            // associate a signature. Do not render an unsaved re-prescription under the old
            // script number carried in its stash or in an untrusted query parameter.
            if (scriptId == null) {
                response.sendError(HttpServletResponse.SC_CONFLICT, "Save the prescription before opening its preview.");
                return NONE;
            }
            request.setAttribute("scriptId", scriptId);
            return "viewScript";
        }
        // From here the request may save the stash and stamp a signature. The bean above may be
        // the active-patient fallback, which with two charts open is the other patient's draft, so
        // a write must name the bean's patient explicitly; refuse it with 409 as the other save
        // paths do (#3875). popForm2 posts with the window's demographicNo.
        if (!RxSessionBeanResolver.isRequestForBeanPatient(request, bean)) {
            MiscUtils.getLogger().warn("Refused prescription save: request does not name the prescribing window's patient");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        // The global _rx check above only admits the caller to the Rx module. Saving the stash and
        // stamping a signature change THIS patient's chart, so they need patient-level _rx write
        // and access to the patient's record (#3908).
        boolean patientWrite = RxRequestedPatientAccess.mayAccessPatient(securityInfoManager, loggedInInfo,
                bean.getDemographicNo(), "_rx", "w");
        if (scriptId == null) {
            // Persisting a prescription and its drugs rows is a write. Every path that normally
            // feeds this page (updateSaveAllDrugs, updateAndPrint) already requires _rx write, so
            // only a caller who arrived here with an unsaved stash under read-only privilege can
            // reach this branch, and they must not create a script the write paths would refuse.
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null) || !patientWrite) {
                throw new SecurityException("missing required sec object (_rx)");
            }
            // persistedScriptId() answers null for BOTH "not yet saved" and "malformed stash", so a
            // null item would otherwise fall through to the save below and be dereferenced there.
            // A stash we cannot read is not something to persist: refuse it instead.
            for (int i = 0; i < bean.getStashSize(); i++) {
                if (bean.getStashItem(i) == null) {
                    MiscUtils.getLogger().warn("Refusing to save a prescription: its session stash has a missing item");
                    response.sendRedirect("error.html");
                    return null;
                }
            }
            // The same persistence as updateSaveAllDrugs / updateAndPrint: it also archives the
            // re-prescribed sources, which this fallback used to leave active (#3908).
            if (!stashSaves.validateStashForDirectPersist(request, response, bean, false, true)) {
                return NONE;
            }
            try {
                scriptId = stashSaves.persistStash(request, loggedInInfo, bean, false);
            } catch (RxStashSaveService.PrescriptionSaveException e) {
                RxSaveRefusals.reportIncompleteSave(request, response);
                return NONE;
            }
        }

        // Expose the saved script id so ViewScript2.jsp builds the fax/print request for THIS
        // script; without it the page falls back to an empty request parameter and the stamp-signed
        // script cannot be faxed.
        request.setAttribute("scriptId", scriptId);

        // Sign the new script with the prescriber's stamp (when one is on file) so the print/fax
        // page can fax it without a hand-drawn signature; the pad stays available to override.
        // Require _rx WRITE — the stamp persists a signature, so a read-only prescriber must not
        // trigger it, matching the manual signature-save path. Eligibility ("is this row already
        // signed, and did the logged-in provider write it?") is decided inside the service from the
        // PERSISTED prescription row.
        if (securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null) && patientWrite
                && signatureStampService.applyStampToScript(loggedInInfo, bean, scriptId) != null) {
            request.setAttribute(PrescriptionSignatureStampService.RX_STAMP_SIGNATURE_APPLIED, Boolean.TRUE);
        }

        return "viewScript";
    }

    /**
     * The script number under which the whole stash is already persisted, or {@code null} when the
     * stash is empty, contains any unsaved item, or is split across scripts.
     *
     * <p>"Persisted" is decided per item from {@code drugId}, which only
     * {@code RxPrescriptionData.Prescription.Save} assigns (from the inserted drugs row) — never
     * from {@code script_no} alone. A re-prescribed item is built in memory with the ORIGINAL
     * script number copied onto it ({@code RxPrescriptionData.newPrescription}) and {@code drugId}
     * 0, so trusting a uniform positive {@code script_no} would mistake an unsaved re-prescription
     * for that historical script and both skip its save and stamp the old prescription.</p>
     */
    static String persistedScriptId(RxSessionBean bean) {
        if (bean.getStashSize() == 0) {
            return null;
        }
        // A non-empty stash can still hold a null first item; this helper's contract is that any
        // null item yields null, so guard rather than letting the preview path throw.
        RxPrescriptionData.Prescription firstItem = bean.getStashItem(0);
        if (firstItem == null) {
            return null;
        }
        String first = firstItem.getScript_no();
        // Only a value the whole downstream chain (stamping + FrmCustomedPDFServlet.parsePositiveInt)
        // would accept counts as "already persisted": 1-10 digits parsing to a positive int. A "0" or
        // an overflow value must fall through to a real saveScript rather than being reused as a
        // (rejected) script id that later surfaces as an unsigned/missing script.
        if (!isPositiveScriptNo(first)) {
            return null;
        }
        for (int i = 0; i < bean.getStashSize(); i++) {
            RxPrescriptionData.Prescription item = bean.getStashItem(i);
            if (item == null || item.getDrugId() <= 0 || !first.equals(item.getScript_no())) {
                return null;
            }
        }
        return first;
    }

    /** True when {@code value} is 1-10 digits parsing to a positive {@code int} (script_no's type). */
    private static boolean isPositiveScriptNo(String value) {
        if (value == null || !value.matches("\\d{1,10}")) {
            return false;
        }
        try {
            return Integer.parseInt(value) > 0;
        } catch (NumberFormatException _) {
            return false;
        }
    }
}
