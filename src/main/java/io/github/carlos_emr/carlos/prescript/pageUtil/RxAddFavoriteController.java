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
import io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess;

import java.io.IOException;
import java.util.Objects;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;



import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxAddFavoriteController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;
    private final DrugDao drugDao;

    public RxAddFavoriteController(SecurityInfoManager securityInfoManager, DrugDao drugDao) {
        this.securityInfoManager = securityInfoManager;
        this.drugDao = drugDao;
    }


    @RequestMapping(path = "/carlosrx/addFavoriteStaticScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/StaticScript2.jsp")
    public String addFavoriteStaticScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/carlosrx/addFavoriteWriteScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/SearchDrug.jsp")
    public String addFavoriteWriteScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/carlosrx/addFavorite2", "/rx/addFavorite2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    public String addFavorite2(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/addFavoriteStaticScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/StaticScript2.jsp")
    public String rxAddFavoriteStaticScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = "/rx/addFavoriteWriteScript", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/SearchDrug3.jsp")
    public String rxAddFavoriteWriteScript(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * A saved drug ({@code drugId}) is favourited without touching any stash; a staged card is chosen by
     * its stable key in the named patient's stash; a missing, malformed or stale key is a 400.
     *
     * @return {@code success}, {@code NONE} after an error response, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    // All staged-card lookup and persistence shares the monitor used by edits and closes.
    @SuppressWarnings("java:S2445")
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        // Adding a favourite writes provider data: POST-only (CSRFGuard does not check GET) (#3908).
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }

        if ("addFav2".equals(request.getParameter("parameterValue"))) {
            return addFav2(request, response);
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        // A saved drug is favourited without touching any stash, but only after authorising the
        // patient that drug belongs to (#3908). A staged card is looked up by key in the named
        // patient's stash, never the no-patient fallback, so a stale window cannot favourite
        // another patient's draft (#3875).
        if (!validFavoriteName(response, favoriteName)) return NONE;
        if (this.getDrugId() != null) {
            return favouriteSavedDrug(request, response, this.getDrugId(), favoriteName) ? "success" : NONE;
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendRedirect("error.html");
            return null;
        }

        synchronized (bean) {
            String providerNo = bean.getProviderNo();

            // The rendered card's key remains stable when another window closes an earlier
            // card. A positional stashId from an older page must never select a different drug.
            int stashIndex;
            try {
                stashIndex = bean.getIndexFromRx(Integer.parseInt(request.getParameter("randomId")));
            } catch (NumberFormatException _) {
                stashIndex = -1;
            }
            if (stashIndex < 0 || stashIndex >= bean.getStashSize()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (!copyReviewedCard(request, response,
                    bean.getStashItem(stashIndex), bean.getDemographicNo(), providerNo, favoriteName)) return NONE;
        }

        return "success";
    }

    /**
     * Changes the staged Rx state of the patient the request names ({@code demographicNo}); never the
     * most recently opened patient. Needs {@code _rx} write, and the same privilege for that patient plus record access
     * ({@link io.github.carlos_emr.carlos.prescript.gate.RxRequestedPatientAccess#resolveForWrite}).
     *
     * The AJAX variant of {@link #execute}: a staged card is chosen by its stash key ({@code randomId});
     * a stale or malformed key is a 400.
     *
     * @return {@code NONE}, or {@code null} after a redirect
     * @throws SecurityException when the caller may not write Rx for the patient
     */
    // A close in another window cannot move the selected card before it is copied.
    @SuppressWarnings("java:S2445")
    public String addFav2(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        // Adding a favourite writes provider data: POST-only (CSRFGuard does not check GET) (#3908).
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "w", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        String randomId = request.getParameter("randomId");
        String favoriteName = request.getParameter("favoriteName");
        if (!validFavoriteName(response, favoriteName)) return NONE;
        String drugIdStr = request.getParameter("drugId");
        // Same rules as execute(): a saved drug only after authorising its patient (#3908); a staged
        // card only from the named patient's stash (#3875).
        if (drugIdStr != null) {
            favouriteSavedDrug(request, response, drugIdStr, favoriteName);
            return NONE;
        }
        RxSessionBean bean = RxRequestedPatientAccess.resolveForWrite(securityInfoManager, request, "_rx", "w");
        if (bean == null) {
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return NONE;
        }
        synchronized (bean) {
            String providerNo = bean.getProviderNo();

            int stashIndex;
            try {
                stashIndex = bean.getIndexFromRx(Integer.parseInt(randomId));
            } catch (NumberFormatException _) {
                stashIndex = -1;
            }
            if (stashIndex < 0) {
                // No staged card carries this key (stale or malformed): favourite nothing.
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (!copyReviewedCard(request, response,
                    bean.getStashItem(stashIndex), bean.getDemographicNo(), providerNo, favoriteName)) return NONE;
        }
       
        /*
        request.setAttribute("BoxNoFillFirstLoad", "true");
        MiscUtils.getLogger().debug("fill box no");
        */
        RxUtil.printStashContent(bean);

        return NONE;
    }

    /**
     * Adds a saved drug to the logged-in provider's favourites. The drug id is request input, so
     * the drug is loaded first and the caller must hold the same write scope for its patient as the
     * staged-favourite path (patient-level {@code _rx} write and record access): favourites copy the
     * drug's name, dosing and instructions, and the page only offers the button to writers. A
     * malformed id is a 400 and an unknown drug a 404.
     *
     * @param rawDrugId    the request's drug id
     * @param favoriteName the favourite's name
     * @return {@code true} when the favourite was added, {@code false} after an error response
     * @throws IOException when an error response cannot be sent
     * @throws SecurityException when the caller may not write Rx for the drug's patient
     */
    private boolean favouriteSavedDrug(HttpServletRequest request, HttpServletResponse response,
            String rawDrugId, String favoriteName) throws IOException {
        if (rawDrugId == null || !rawDrugId.trim().matches("\\d{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        Drug drug = drugDao.find(Integer.parseInt(rawDrugId.trim()));
        if (drug == null || drug.getDemographicId() == null) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return false;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        RxRequestedPatientAccess.requirePatient(securityInfoManager, loggedInInfo, drug.getDemographicId(), "_rx", "w");
        if (!canUseSource(response, drug)) return false;
        return saveFavorite(response,
                () -> RxPrescriptionData.addToFavorites(loggedInInfo.getLoggedInProviderNo(), favoriteName, drug));
    }

    private boolean canUseSource(HttpServletResponse response, Drug drug) throws IOException {
        if (Boolean.TRUE.equals(drug.isCustomNote())) return refuseNote(response);
        if (MedicationTimeline.isVoidedOrSuperseded(drug)) {
            response.setHeader("X-Carlos-Rx-Review", "voided-order");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }
        return true;
    }

    /** A favourite has no note type. Reusing it would silently create a medication. */
    private boolean refuseNote(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_CONFLICT, "A prescription note cannot be saved as a medication favourite");
        return false;
    }

    private boolean saveFavorite(HttpServletResponse response,
            java.util.function.BooleanSupplier save) throws IOException {
        try {
            if (save.getAsBoolean()) return true;
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return false;
        } catch (io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
            response.setHeader("X-Carlos-Rx-Review", "dispensing");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        } catch (io.github.carlos_emr.carlos.demographic.cdsimport.support.CdsMedicationCompatibilityException review) {
            response.setHeader("X-Carlos-Rx-Review", "cds-reconciliation");
            response.sendError(HttpServletResponse.SC_CONFLICT, review.getMessage());
            return false;
        } catch (Drug.InvalidDoseRangeException invalid) {
            response.setHeader("X-Carlos-Rx-Review", "dose-range");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }
    }


    private boolean refuseStaleCard(HttpServletResponse response) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "stale");
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return false;
    }

    private boolean refuseDirections(HttpServletResponse response) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "policy");
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return false;
    }

    /** Called while the patient's stash is locked so checking and copying see one revision. */
    private boolean copyReviewedCard(HttpServletRequest request, HttpServletResponse response,
            RxPrescriptionData.Prescription card, int patient, String provider, String name)
            throws IOException {
        String[] revisions = request.getParameterValues("draftRevision");
        String[] acknowledgements = request.getParameterValues("calculationAck");
        if (card.getPendingSubmission() != null || revisions == null || revisions.length != 1
                || card.getDraftRevision() == null || !card.getDraftRevision().equals(revisions[0]) || acknowledgements == null || acknowledgements.length != 1
                || !Integer.toString(card.getCalculationSequence()).equals(acknowledgements[0])) {
            return refuseStaleCard(response);
        }
        if (card.isCustomNote()) return refuseNote(response);
        // A renewal keeps the draft revision when a different window corrects its source.
        // A favourite drops that identity, so check the original before copying any fields.
        int sourceId = card.sourceDrugId();
        if (sourceId > 0) {
            Drug source = drugDao.find(sourceId);
            if (source == null || !Objects.equals(source.getDemographicId(), patient)) return refuseStaleCard(response);
            if (!canUseSource(response, source)) return false;
            if (!Objects.equals(source.getRowVersion(), card.getSourceRowVersion())) return refuseStaleCard(response);
        }
        if (!org.springframework.util.CollectionUtils.isEmpty(card.getPolicyViolations())
                || (!card.isUnchangedIssuedRenewal()
                        && !StagedSigNoticeFormatter.localizedPolicyViolations(card, request).isEmpty())) {
            return refuseDirections(response);
        }
        if (card.getUnconfirmedDispenseUnit() != null) {
            response.setHeader("X-Carlos-Rx-Review", "dispensing");
            response.sendError(HttpServletResponse.SC_CONFLICT);
            return false;
        }
        // These controls normally post only on prescription save. Apply the reviewed
        // values to a copy so adding a favourite cannot edit a draft in another tab.
        String[] noSubs = request.getParameterValues("favoriteNoSubstitutions");
        String[] forms = request.getParameterValues("favoriteDrugForm");
        if (noSubs == null && forms == null) return saveFavorite(response, () -> card.AddToFavorites(provider, name));
        var template = card.copyForCalculation();
        if (noSubs != null) {
            if (noSubs.length != 1 || !("true".equals(noSubs[0]) || "false".equals(noSubs[0]))) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return false;
            }
            template.setNosubs(Boolean.parseBoolean(noSubs[0]));
        }
        if (forms != null) {
            String allowed = card.getDrugFormList();
            if (forms.length != 1 || forms[0].isBlank() || allowed == null
                    || java.util.Arrays.stream(allowed.split(",")).map(String::strip).noneMatch(forms[0].strip()::equals)) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return false;
            }
            template.setDrugForm(forms[0].strip());
            // A form change can alter the meaning of directions such as "1 OD". Check the
            // selected form even when the staged card has already been parsed or was a renewal.
            if (!Objects.equals(template.getDrugForm(), card.getDrugForm())
                    && StagedSigNoticeFormatter.saveBlockerMessage(template.editableDirections(), template, request) != null) {
                return refuseDirections(response);
            }
        }
        return saveFavorite(response, () -> template.AddToFavorites(provider, name));
    }

    @FormField
    private String drugId = null;
    @FormField
    private String stashId = null;
    private boolean validFavoriteName(HttpServletResponse response, String name) throws IOException {
        if (name != null && !name.isBlank() && name.codePointCount(0, name.length()) <= 50) return true;
        response.sendError(HttpServletResponse.SC_BAD_REQUEST);
        return false;
    }

    @FormField
    private String favoriteName = null;
    private String returnParams = null;

    public String getDrugId() {
        return (this.drugId);
    }

    public void setDrugId(String drugId) {
        this.drugId = drugId;
    }

    public String getStashId() {
        return (this.stashId);
    }

    public void setStashId(String stashId) {
        this.stashId = stashId;
    }

    public String getFavoriteName() {
        return (this.favoriteName);
    }

    public void setFavoriteName(String favoriteName) {
        this.favoriteName = favoriteName;
    }

    public String getReturnParams() {
        if (this.returnParams == null) {
            this.returnParams = "";
        }
        return (this.returnParams);
    }
}
