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

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;


import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

@PageController
public final class RxUpdateFavoriteController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    public RxUpdateFavoriteController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }


    @RequestMapping(path = {"/carlosrx/updateFavorite", "/carlosrx/updateFavorite2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/EditFavorites2.jsp")
    public String updateFavorite(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    @RequestMapping(path = {"/rx/updateFavorite", "/rx/updateFavorite2"},
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/EditFavorites2.jsp")
    public String rxUpdateFavorite(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        return execute(request, response);
    }

    /**
     * Saves an edited favourite of the logged-in provider. POST-only (405 otherwise), needs global
     * {@code _rx} update, and refuses a malformed id or repeat (400), a missing favourite (404) or
     * another provider's (403) before anything changes (#3908). {@code method=ajaxEditFavorite}
     * dispatches to {@link #ajaxEditFavorite}.
     *
     * @return {@code success}, or {@code NONE} after an error response
     */
    public String execute(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "u", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }

        if ("ajaxEditFavorite".equals(request.getParameter("method"))) {
            return ajaxEditFavorite(request, response);
        }

        String repeatText = this.getRepeat();
        Integer repeatCount = RxFavoriteAccess.parseRepeat(repeatText);
        if (repeatCount == null && !"".equals(repeatText)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        RxPrescriptionData.Favorite fav = RxFavoriteAccess.loadOwned(request, response, this.getFavoriteId());
        if (fav == null) {
            return NONE;
        }

        if (this.getFavoriteName() != null) fav.setFavoriteName(this.getFavoriteName());
        if (!prepareFavoriteEdit(response, fav, this.getCustomName(), this.getSpecial(), repeatCount,
                this.getQuantity(), false, this.getNosubs())) return NONE;
        if (!setDoseBounds(response, fav, getTakeMin(), getTakeMax())) return NONE;
        fav.setFrequencyCode(this.getFrequencyCode());
        applyFavoriteDuration(fav, this.getDuration(), this.getDurationUnit());
        fav.setPrn(this.getPrn());
        fav.setCustomInstr(this.getCustomInstr());

        if (!fitsFavoriteText(fav)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!saveConsistentFavorite(response, fav)) return NONE;

        return SUCCESS;
    }



    /**
     * The AJAX edit from EditFavorites2.jsp, with the same POST, ownership and input checks as
     * {@link #execute}.
     *
     * @return {@code NONE}; the status is the answer
     * @throws IOException when an error response cannot be sent
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of "true"/"false" form flags; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of true/false form flags; not a security or authorization decision")
    public String ajaxEditFavorite(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "u", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }

        String repeatText = request.getParameter("repeat");
        Integer repeatCount = RxFavoriteAccess.parseRepeat(repeatText);
        if (repeatCount == null && !"".equals(repeatText)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        RxPrescriptionData.Favorite fav = RxFavoriteAccess.loadOwned(request, response, request.getParameter("favoriteId"));
        if (fav == null) {
            return NONE;
        }
        if (request.getParameter("favoriteName") != null) fav.setFavoriteName(request.getParameter("favoriteName"));
        if (!prepareFavoriteEdit(response,
                fav, request.getParameter("customName"), request.getParameter("special"), repeatCount,
                request.getParameter("quantity"), "true".equals(request.getParameter("quantityIncludesUnit")),
                "true".equalsIgnoreCase(request.getParameter("nosubs")))) return NONE;
        if (!setDoseBounds(response,
                fav, request.getParameter("takeMin"), request.getParameter("takeMax"))) return NONE;
        fav.setFrequencyCode(request.getParameter("frequencyCode"));
        applyFavoriteDuration(fav, request.getParameter("duration"), request.getParameter("durationUnit"));
        fav.setPrn("true".equalsIgnoreCase(request.getParameter("prn")));
        fav.setCustomInstr("true".equalsIgnoreCase(request.getParameter("customInstr")));

        // The editor has no dispensing control. Omission preserves the saved flag;
        // clients explicitly sending false must be able to clear it.
        if (request.getParameter("dispenseInternal") != null) {
            fav.setDispenseInternal("true".equalsIgnoreCase(request.getParameter("dispenseInternal")));
        }

        if (!fitsFavoriteText(fav)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!saveConsistentFavorite(response, fav)) return NONE;
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);

        return NONE;
    }

    private boolean prepareFavoriteEdit(HttpServletResponse response,
            RxPrescriptionData.Favorite favorite, String customName, String directions,
            Integer repeatCount, String quantity, boolean quantityIncludesUnit, boolean noSubstitutions) throws IOException {
        if (repeatCount == null && favorite.getRecordedRepeat() != null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        boolean sameProduct = true;
        if (customName != null) {
            String name = org.apache.commons.lang3.StringUtils.isBlank(customName) ? null : customName;
            if (name != null && com.google.common.base.Ascii.equalsIgnoreCase(name.strip(), "null")) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return false;
            }
            sameProduct = java.util.Objects.equals(name, favorite.getCustomName());
            if (!sameProduct) favorite.setMedicationComponents(null);
            favorite.setCustomName(name);
        }
        if (directions != null) favorite.setSpecial(directions);
        if (favorite.getRecordedRepeat() == null
                && PrescriptionDispensingFooter.requiresRefillReconciliation(favorite.getSpecial(), repeatCount)) {
            return refuseDispensingConflict(response);
        }
        String packageUnit = sameProduct ? PrescriptionDispensingFooter.writtenPackageUnit(favorite.getSpecial(),
                favorite.getQuantity(), favorite.getUnitName(), favorite.getRecordedRepeat()) : null;
        favorite.removeGeneratedDispensingFooter();
        applyFavoriteQuantity(favorite, quantity, quantityIncludesUnit);
        favorite.setRecordedRepeat(repeatCount);
        favorite.setNosubs(noSubstitutions);
        if (packageUnit != null) {
            favorite.setSpecial(PrescriptionDispensingFooter.favoriteDirections(favorite.getSpecial(), favorite.getQuantity(),
                    favorite.getUnitName(), repeatCount, noSubstitutions, packageUnit));
        }
        return true;
    }

    private boolean saveConsistentFavorite(HttpServletResponse response,
            RxPrescriptionData.Favorite favorite) throws IOException {
        try {
            PrescriptionDispensingFooter.requireConsistentDispensing(
                    favorite.getSpecial(), favorite.getQuantity(), favorite.getUnitName(), favorite.getRecordedRepeat());
        } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
            return refuseDispensingConflict(response);
        }
        favorite.Save();
        return true;
    }

    private boolean refuseDispensingConflict(HttpServletResponse response) throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "dispensing");
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return false;
    }

    private boolean setDoseBounds(HttpServletResponse response,
            RxPrescriptionData.Favorite favorite, String minText, String maxText) throws IOException {
        float minimum;
        float maximum;
        try {
            minimum = parseDoseBound(minText, favorite.getTakeMin());
            maximum = parseDoseBound(maxText, favorite.getTakeMax());
        } catch (NumberFormatException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        if (Float.compare(minimum, favorite.getTakeMin()) == 0 && Float.compare(maximum, favorite.getTakeMax()) == 0) return true;
        if (!Float.isFinite(minimum) || !Float.isFinite(maximum)
                || minimum < 0 && !(minimum == -1f && favorite.getTakeMin() == -1f)
                || maximum < 0 && !(maximum == -1f && favorite.getTakeMax() == -1f)
                || maximum >= 0 && minimum > maximum
                    && !(maximum == 0 && favorite.getTakeMax() == 0 && favorite.getTakeMin() > 0)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return false;
        }
        favorite.setTakeMin(minimum);
        favorite.setTakeMax(maximum);
        return true;
    }

    private static float parseDoseBound(String submitted, float stored) {
        if (submitted == null) return stored;
        float value = Float.parseFloat(submitted);
        if (Float.isFinite(value) && new java.math.BigDecimal(submitted.strip())
                .compareTo(new java.math.BigDecimal(Float.toString(value))) != 0) {
            throw new NumberFormatException("Dose bound cannot be stored at the submitted precision");
        }
        return value;
    }

    private static final int FAVORITE_QUANTITY_MAX_LENGTH = 1024;
    private static final int FAVORITE_UNIT_NAME_MAX_LENGTH = 50;

    private static boolean fitsFavoriteText(RxPrescriptionData.Favorite favorite) {
        try {
            if (org.apache.commons.lang3.StringUtils.isBlank(favorite.getFavoriteName())) return false;
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getFrequencyCode(), 120);
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getDurationUnit(), 1);
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireMediumText(favorite.getSpecial());
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getFavoriteName(), 50);
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getQuantity(), FAVORITE_QUANTITY_MAX_LENGTH);
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getCustomName(), 120);
            io.github.carlos_emr.carlos.webserv.rest.to.model.MedicationDetails.requireFits(favorite.getDuration(), 1024);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static void applyFavoriteDuration(RxPrescriptionData.Favorite fav, String duration, String unit) {
        boolean hasDuration = duration != null && !duration.isBlank();
        fav.setDuration(hasDuration ? duration : null);
        // The editor posts an empty option for a favourite with no recorded duration unit.
        fav.setDurationUnit(hasDuration && unit != null && !unit.isEmpty() ? unit : null);
    }

    private static void applyFavoriteQuantity(RxPrescriptionData.Favorite fav, String rawQuantity, boolean includesUnit) {
        if (rawQuantity == null) return;
        String quantity = fav.getQuantity();
        String display = RxUtil.recordedDispenseText(quantity, fav.getUnitName());
        if (rawQuantity.isBlank()) {
            fav.setQuantity(includesUnit ? null : rawQuantity);
            if (includesUnit) fav.setUnitName(null);
            return;
        }
        if (fav.getUnitName() != null && rawQuantity.equals(display)) return;
        if (org.apache.commons.lang3.StringUtils.isNotBlank(quantity) && rawQuantity.startsWith(quantity)) {
            String suffix = rawQuantity.substring(quantity.length());
            if (suffix.isEmpty() && includesUnit && fav.getUnitName() != null || !suffix.isEmpty() && Character.isWhitespace(suffix.charAt(0))
                    && RxUtil.isDispenseUnit(suffix) && suffix.strip().length() <= FAVORITE_UNIT_NAME_MAX_LENGTH) {
                fav.setUnitName(suffix.isEmpty() ? null : suffix.strip());
                return;
            }
        }
        // Keep legacy fields intact on a name-only edit, including quantities with an embedded unit.
        if (includesUnit && fav.getUnitName() != null && fav.getQuantityWithUnit().equals(rawQuantity)) return;
        RxUtil.QuantityParts split = RxUtil.splitLeadingQuantityAndUnit(rawQuantity);
        // A successful split already limits the unit to the 50-character storage field.
        if (split != null && split.amount().length() <= FAVORITE_QUANTITY_MAX_LENGTH) {
            fav.setQuantity(split.amount());
            fav.setUnitName(split.unit());
            return;
        }
        String normalized = DoseText.ofNumericText(rawQuantity);
        // Amount-only edits can carry the existing unit. Text describing a replacement
        // supply, including a unit too long for the separate field, carries its own meaning.
        if (includesUnit || !RxUtil.isBareQuantity(normalized)) {
            fav.setUnitName(null);
        }
        fav.setQuantity(normalized);
    }

    @FormField
    private String favoriteId = null;
    @FormField
    private String favoriteName = null;
    @FormField
    private String customName = null;
    @FormField
    private String takeMin = null;
    @FormField
    private String takeMax = null;
    @FormField
    private String frequencyCode = null;
    @FormField
    private String duration = null;
    @FormField
    private String durationUnit = null;
    @FormField
    private String quantity = null;
    @FormField
    private String repeat = null;
    @FormField
    private boolean nosubs = false;
    @FormField
    private boolean prn = false;
    @FormField
    private boolean customInstr = false;
    @FormField
    private String special = null;

    public boolean getCustomInstr() {
        return this.customInstr;
    }

    public void setCustomInstr(boolean customInstr) {
        this.customInstr = customInstr;
    }

    public String getFavoriteId() {
        return (this.favoriteId);
    }

    public void setFavoriteId(String favoriteId) {
        this.favoriteId = favoriteId;
    }

    public String getFavoriteName() {
        return (this.favoriteName);
    }

    public void setFavoriteName(String RHS) {
        this.favoriteName = RHS;
    }

    public String getCustomName() {
        return this.customName;
    }

    public void setCustomName(String RHS) {
        this.customName = RHS;
    }

    public String getTakeMin() {
        return (this.takeMin);
    }

    public void setTakeMin(String RHS) {
        this.takeMin = RHS;
    }

    public String getTakeMax() {
        return (this.takeMax);
    }

    public void setTakeMax(String RHS) {
        this.takeMax = RHS;
    }

    public String getFrequencyCode() {
        return (this.frequencyCode);
    }

    public void setFrequencyCode(String RHS) {
        this.frequencyCode = RHS;
    }

    public String getDuration() {
        return (this.duration);
    }

    public void setDuration(String RHS) {
        this.duration = RHS;
    }

    public String getDurationUnit() {
        return (this.durationUnit);
    }

    public void setDurationUnit(String RHS) {
        this.durationUnit = RHS;
    }

    public String getQuantity() {
        return (this.quantity);
    }

    public void setQuantity(String RHS) {
        this.quantity = RHS;
    }

    public String getRepeat() {
        return (this.repeat);
    }

    public void setRepeat(String RHS) {
        this.repeat = RHS;
    }

    public boolean getNosubs() {
        return (this.nosubs);
    }

    public void setNosubs(boolean RHS) {
        this.nosubs = RHS;
    }

    public boolean getPrn() {
        return (this.prn);
    }

    public void setPrn(boolean RHS) {
        this.prn = RHS;
    }

    public String getSpecial() {
        return (this.special);
    }

    public void setSpecial(String RHS) {
        this.special = RHS;
    }

}
