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
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.MiscUtils;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Moves the stash cursor and removes staged prescription cards from the Rx session.
 *
 * <p>{@code parameterValue=deletePrescribe} and the legacy {@code action=delete} form both remove
 * a staged card, so they are POST-only (CSRFGuard only checks non-GET methods and the route name
 * {@code rx/rxStashDelete} does not match {@code HttpMethodGuardFilter}'s mutator vocabulary).
 * {@code setStashIndex} and the {@code action=edit} cursor move stay verb-open.</p>
 *
 * @since 2004-02-05
 */
@PageController
public final class RxStashController extends PageSupport {

    private static final String METHOD_DELETE_PRESCRIBE = "deletePrescribe";
    private static final String ACTION_DELETE = "delete";

    private final SecurityInfoManager securityInfoManager;

    public RxStashController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = {"/carlosrx/stash", "/carlosrx/rxStashDelete"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String stash(HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/stash", "/rx/rxStashDelete"}, method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxStash(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Legacy stash dispatch. {@code action=edit} moves the cursor (read, falls back to the active patient);
     * {@code action=delete} removes a staged card and is POST-only, for the explicitly named patient with
     * {@code _rx} write for that patient.
     *
     * @return the staging view, {@code NONE} after an error response, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }


        String method = request.getParameter("parameterValue");
        if (removesStashItem(request, method) && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if ("setStashIndex".equals(method)) {
            return setStashIndex(request, response);
        } else if (METHOD_DELETE_PRESCRIBE.equals(method)) {
            return deletePrescribe(request, response);
        }

        // action=delete removes a staged card, so it needs the explicitly named patient's bean; the
        // action=edit cursor move is a read and may use the active-patient fallback (#3875).
        RxSessionBean bean = ACTION_DELETE.equals(this.getAction())
                ? RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w")
                : RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");
        if (bean == null) {
            response.sendRedirect("error.html");
            return null;
        }

        synchronized (bean) {
            return applyLegacyAction(request, response, bean);
        }
    }

    /**
     * Whether this request removes a staged card. The legacy action=delete branch runs for ANY
     * parameterValue other than the two named dispatches (null, blank or unrelated), so the gate
     * matches the dispatch in {@link #execute} rather than only {@code method == null}; otherwise a
     * GET with {@code parameterValue=} could remove a card. Both the raw parameter and the
     * Struts-bound field are checked since execute() acts on the latter.
     */
    private boolean removesStashItem(HttpServletRequest request, String method) {
        boolean legacyDelete = !"setStashIndex".equals(method) && !METHOD_DELETE_PRESCRIBE.equals(method)
                && (ACTION_DELETE.equals(request.getParameter("action")) || ACTION_DELETE.equals(this.getAction()));
        return METHOD_DELETE_PRESCRIBE.equals(method) || legacyDelete;
    }

    /** Resolves the rendered card by identity, never its position in another window's current stash. */
    private String applyLegacyAction(HttpServletRequest request, HttpServletResponse response,
            RxSessionBean bean) throws IOException {
        if (!"edit".equals(this.getAction()) && !ACTION_DELETE.equals(this.getAction())) return SUCCESS;
        String[] keys = request.getParameterValues("randomId");
        String[] revisions = request.getParameterValues("draftRevision");
        RxPrescriptionData.Prescription card = null;
        if (keys != null && keys.length == 1 && keys[0] != null && keys[0].matches("[0-9]{1,9}")) {
            card = bean.getStashItem2(Integer.parseInt(keys[0]));
        }
        if (card == null || revisions == null || revisions.length != 1
                || card.getDraftRevision() == null || !card.getDraftRevision().equals(revisions[0])) {
            return staleStash(response);
        }
        int index = bean.getIndexFromRx((int) card.getRandomId());
        if ("edit".equals(this.getAction())) {
            request.setAttribute("BoxNoFillFirstLoad", "true");
            bean.setStashIndex(index);
        } else {
            int sourceDrugId = card.getDrugReferenceId();
            bean.removeStashItem(index);
            if (sourceDrugId > 0 && !stagesSource(bean, sourceDrugId)) {
                bean.getReRxDrugIdList().remove(String.valueOf(sourceDrugId));
            }
        }
        return SUCCESS;
    }

    public String setStashIndex(HttpServletRequest request, HttpServletResponse response) {


        String wp = null;
        try {
            wp = request.getParameter("randomId");

            int randomId;


            if (wp != null && !wp.equals("null")) {

                randomId = Integer.parseInt(wp);

            } else {

                randomId = -1;
            }


            // Setup variables
            RxSessionBean bean = RxRequestedPatientAccess.resolveForRead(securityInfoManager, request, "_rx", "r");

            if (bean == null) {
                response.sendRedirect("error.html");
                return null;
            }


            //find the stashIndex corresponding to the random number
            synchronized (bean) {
                int stashId = bean.getIndexFromRx(randomId);
                if (stashId >= 0 && stashId < bean.getStashSize()) {
                    bean.setStashIndex(stashId);
                }
            }


        } catch (SecurityException e) {
            // A refused patient is a 403, not a logged-and-ignored error (#3908).
            throw e;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Error", e);
        }

        return SUCCESS;
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * POST-only: removes exactly one staged card by its stash key ({@code randomId}) and rendered
     * {@code draftRevision} and, for a
     * re-prescribed card, drops its source from the ReRx list unless another staged card still uses it.
     * A malformed key is a 400; a missing, ambiguous or stale card identity is a 409.
     *
     * @return {@code NONE}; a missing patient workspace receives HTTP 409
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    public String deletePrescribe(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        MiscUtils.getLogger().debug("===========start in deletePrescribe ===========");


        // Changes staged Rx state: only the explicitly named patient's bean, never the fallback (#3875).
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");

        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }

        // randomId is the card's stash key (the <rand> in set_<rand>), never a drug id.
        int randomId;
        try {
            randomId = Integer.parseInt(request.getParameter("randomId"));
        } catch (NumberFormatException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        String[] keys = request.getParameterValues("randomId");
        String[] revisions = request.getParameterValues("draftRevision");
        // Looking up the key, validating its revision and removing its positional entry must be atomic. Another
        // window can close a preceding card between accessor calls and otherwise shift this
        // index onto a different medication. Keep ReRx cleanup in the same critical section.
        synchronized (bean) {
            int stashId = bean.getIndexFromRx(randomId);
            RxPrescriptionData.Prescription card = stashId < 0 ? null : bean.getStashItem(stashId);
            // A delayed duplicate close must never remove a newer draft that reused the numeric key.
            if (keys == null || keys.length != 1 || card == null || revisions == null || revisions.length != 1
                    || card.getDraftRevision() == null || !card.getDraftRevision().equals(revisions[0])) {
                return staleStash(response);
            }
            // A clinical edit in another workspace window advances the sequence without
            // replacing the draft. Do not let the older window discard the edited card.
            if (CarlosRxFilter.isWorkspace(request)
                    && !Integer.toString(card.getCalculationSequence()).equals(request.getParameter("calculationAck"))) {
                return staleStash(response);
            }
            int sourceDrugId = card.getDrugReferenceId();
            bean.removeStashItem(stashId);
            // Closing a re-prescribed card also un-ticks its source for ReRx. This request is the
            // card X button's only server call: it used to send removeFromReRxDrugIdList as well,
            // which removes the first stash entry for that source in a second, unordered request
            // and could drop a different draft (#3908). The source stays listed while another
            // staged card still re-prescribes it.
            if (sourceDrugId > 0 && !stagesSource(bean, sourceDrugId)) {
                bean.getReRxDrugIdList().remove(String.valueOf(sourceDrugId));
            }
            if (bean.getStashIndex() >= bean.getStashSize()) {
                bean.setStashIndex(bean.getStashSize() - 1);
            }
        }

        return SUCCESS;
    }

    private String staleStash(HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"STALE_RX_STASH\"}");
        return NONE;
    }


    private static boolean stagesSource(RxSessionBean bean, int sourceDrugId) {
        for (int i = 0; i < bean.getStashSize(); i++) {
            RxPrescriptionData.Prescription item = bean.getStashItem(i);
            if (item != null && item.getDrugReferenceId() == sourceDrugId) {
                return true;
            }
        }
        return false;
    }

    @FormField
    private String action = null;
    @FormField
    private int stashId = -1;

    public String getAction() {
        return this.action;
    }

    public void setAction(String RHS) {
        this.action = RHS;
    }

    public int getStashId() {
        return this.stashId;
    }

    public void setStashId(int RHS) {
        this.stashId = RHS;
    }
}
