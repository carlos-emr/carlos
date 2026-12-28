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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.DoseText;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;


import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public final class RxUpdateFavorite2Action extends ActionSupport {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);


    /**
     * Saves an edited favourite of the logged-in provider. POST-only (405 otherwise), needs global
     * {@code _rx} update, and refuses a malformed id or repeat (400), a missing favourite (404) or
     * another provider's (403) before anything changes (#3908). {@code method=ajaxEditFavorite}
     * dispatches to {@link #ajaxEditFavorite()}.
     *
     * @return {@code success}, or {@code NONE} after an error response
     */
    public String execute()
            throws IOException, ServletException {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_rx", "u", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        if (RxFavoriteAccess.refuseUnlessPost(request, response)) {
            return NONE;
        }

        if ("ajaxEditFavorite".equals(request.getParameter("method"))) {
            return ajaxEditFavorite();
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
        if (!prepareFavoriteEdit(fav, this.getCustomName(), this.getSpecial(), repeatCount,
                this.getQuantity(), false, this.getNosubs())) return NONE;
        if (!setDoseBounds(fav, getTakeMin(), getTakeMax())) return NONE;
        fav.setFrequencyCode(this.getFrequencyCode());
        applyFavoriteDuration(fav, this.getDuration(), this.getDurationUnit());
        fav.setPrn(this.getPrn());
        fav.setCustomInstr(this.getCustomInstr());

        if (!fitsFavoriteText(fav)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!saveConsistentFavorite(fav)) return NONE;

        return SUCCESS;
    }



    /**
     * The AJAX edit from EditFavorites2.jsp, with the same POST, ownership and input checks as
     * {@link #execute()}.
     *
     * @return {@code NONE}; the status is the answer
     * @throws IOException when an error response cannot be sent
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of "true"/"false" form flags; not a security or authorization decision.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of true/false form flags; not a security or authorization decision")
    public String ajaxEditFavorite() throws IOException {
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
        if (!prepareFavoriteEdit(fav, request.getParameter("customName"), request.getParameter("special"), repeatCount,
                request.getParameter("quantity"), "true".equals(request.getParameter("quantityIncludesUnit")),
                "true".equalsIgnoreCase(request.getParameter("nosubs")))) return NONE;
        if (!setDoseBounds(fav, request.getParameter("takeMin"), request.getParameter("takeMax"))) return NONE;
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
        if (!saveConsistentFavorite(fav)) return NONE;
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);

        return NONE;
    }

    private boolean prepareFavoriteEdit(RxPrescriptionData.Favorite favorite, String customName, String directions,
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
            return refuseDispensingConflict();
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

    private boolean saveConsistentFavorite(RxPrescriptionData.Favorite favorite) throws IOException {
        try {
            PrescriptionDispensingFooter.requireConsistentDispensing(
                    favorite.getSpecial(), favorite.getQuantity(), favorite.getUnitName(), favorite.getRecordedRepeat());
        } catch (PrescriptionDispensingFooter.ConflictingInstructionsException conflict) {
            return refuseDispensingConflict();
        }
        favorite.Save();
        return true;
    }

    private boolean refuseDispensingConflict() throws IOException {
        response.setHeader("X-Carlos-Rx-Review", "dispensing");
        response.sendError(HttpServletResponse.SC_CONFLICT);
        return false;
    }

    private boolean setDoseBounds(RxPrescriptionData.Favorite favorite, String minText, String maxText) throws IOException {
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

    private String favoriteId = null;
    private String favoriteName = null;
    private String customName = null;
    private String takeMin = null;
    private String takeMax = null;
    private String frequencyCode = null;
    private String duration = null;
    private String durationUnit = null;
    private String quantity = null;
    private String repeat = null;
    private boolean nosubs = false;
    private boolean prn = false;
    private boolean customInstr = false;
    private String special = null;

    public boolean getCustomInstr() {
        return this.customInstr;
    }

    @StrutsParameter
    public void setCustomInstr(boolean customInstr) {
        this.customInstr = customInstr;
    }

    public String getFavoriteId() {
        return (this.favoriteId);
    }

    @StrutsParameter
    public void setFavoriteId(String favoriteId) {
        this.favoriteId = favoriteId;
    }

    public String getFavoriteName() {
        return (this.favoriteName);
    }

    @StrutsParameter
    public void setFavoriteName(String RHS) {
        this.favoriteName = RHS;
    }

    public String getCustomName() {
        return this.customName;
    }

    @StrutsParameter
    public void setCustomName(String RHS) {
        this.customName = RHS;
    }

    public String getTakeMin() {
        return (this.takeMin);
    }

    @StrutsParameter
    public void setTakeMin(String RHS) {
        this.takeMin = RHS;
    }

    public String getTakeMax() {
        return (this.takeMax);
    }

    @StrutsParameter
    public void setTakeMax(String RHS) {
        this.takeMax = RHS;
    }

    public String getFrequencyCode() {
        return (this.frequencyCode);
    }

    @StrutsParameter
    public void setFrequencyCode(String RHS) {
        this.frequencyCode = RHS;
    }

    public String getDuration() {
        return (this.duration);
    }

    @StrutsParameter
    public void setDuration(String RHS) {
        this.duration = RHS;
    }

    public String getDurationUnit() {
        return (this.durationUnit);
    }

    @StrutsParameter
    public void setDurationUnit(String RHS) {
        this.durationUnit = RHS;
    }

    public String getQuantity() {
        return (this.quantity);
    }

    @StrutsParameter
    public void setQuantity(String RHS) {
        this.quantity = RHS;
    }

    public String getRepeat() {
        return (this.repeat);
    }

    @StrutsParameter
    public void setRepeat(String RHS) {
        this.repeat = RHS;
    }

    public boolean getNosubs() {
        return (this.nosubs);
    }

    @StrutsParameter
    public void setNosubs(boolean RHS) {
        this.nosubs = RHS;
    }

    public boolean getPrn() {
        return (this.prn);
    }

    @StrutsParameter
    public void setPrn(boolean RHS) {
        this.prn = RHS;
    }

    public String getSpecial() {
        return (this.special);
    }

    @StrutsParameter
    public void setSpecial(String RHS) {
        this.special = RHS;
    }

}
