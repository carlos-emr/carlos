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

import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.Date;
import org.apache.logging.log4j.Logger;

/**
 * The fields of a request to {@link RxWriteScriptController}.
 *
 * @since 2026-12-29
 */
public class RxScriptForm {

    private static final Logger logger = MiscUtils.getLogger();

    private Integer drugId = 0;
    private String rxDate = null;       //cnv to Date
    private String endDate = null;      //cnv to Date
    private String writtenDate = null;    //cnv to Date
    private String GN = null;
    private String BN = null;
    private String GCN_SEQNO = "0";
    private String customName = null;
    private String takeMin = null;
    private String takeMax = null;
    private String frequencyCode = null;
    private String duration = null;
    private String durationUnit = null;
    private String quantity = null;
    private Integer repeat = 0;
    private String lastRefillDate = null;
    private boolean nosubs = false;
    private boolean prn = false;
    private boolean customInstr = false;
    private Boolean longTerm = null;
    private boolean shortTerm = false;
    private Boolean pastMed = null;
    private boolean dispenseInternal = false;
    private Boolean patientCompliance = null;
    private String special = null;
    private String atcCode = null;
    private String regionalIdentifier = null;
    private String method = null;
    private String unit = null;
    private String unitName = null;
    private String route = null;
    private String dosage = null;
    private String outsideProviderName = null;
    private String outsideProviderOhip = null;

    public Integer getDrugId() {
        return this.drugId;
    }

    public void setDrugID(Integer RHS) {
        if (RHS != null) {
            this.drugId = RHS;
        }
    }

    public String getRxDate() {
        return this.rxDate;
    }

    public void setRxDate(String RHS) {
        this.rxDate = RHS;
    }

    public String getEndDate() {
        return this.endDate;
    }

    public void setEndDate(String RHS) {
        this.endDate = RHS;
    }

    public String getWrittenDate() {
        return this.writtenDate;
    }

    public void setWrittenDate(String RHS) {
        this.writtenDate = RHS;
    }

    public String getGenericName() {
        return this.GN;
    }

    public void setGenericName(String RHS) {
        this.GN = RHS;
    }

    public String getBrandName() {
        return this.BN;
    }

    public void setBrandName(String RHS) {
        this.BN = RHS;
    }

    public String getGCN_SEQNO() {
        return this.GCN_SEQNO;
    }

    public void setGCN_SEQNO(String RHS) {
        this.GCN_SEQNO = RHS;
    }

    public String getCustomName() {
        return this.customName;
    }

    public void setCustomName(String RHS) {
        this.customName = RHS;
    }

    public String getTakeMin() {
        return this.takeMin;
    }

    public void setTakeMin(String RHS) {
        this.takeMin = RHS;
    }

    public float getTakeMinFloat() {
        try {
            return Float.parseFloat(this.takeMin);
        } catch (NumberFormatException | NullPointerException _) {
            // -1 is the legacy "unspecified" sentinel. Absent/empty input maps to it as intended; a
            // non-empty value that fails to parse is a data-quality problem, so surface it (previously
            // swallowed silently) rather than corrupting the dose to -1 with no signal.
            if (this.takeMin != null && !this.takeMin.trim().isEmpty()) {
                logger.warn("Unparseable takeMin dose value; defaulting to the -1 unspecified sentinel");
            }
            return -1;
        }
    }

    public String getTakeMax() {
        return this.takeMax;
    }

    public void setTakeMax(String RHS) {
        this.takeMax = RHS;
    }

    public float getTakeMaxFloat() {
        try {
            return Float.parseFloat(this.takeMax);
        } catch (NumberFormatException | NullPointerException _) {
            if (this.takeMax != null && !this.takeMax.trim().isEmpty()) {
                logger.warn("Unparseable takeMax dose value; defaulting to the -1 unspecified sentinel");
            }
            return -1;
        }
    }

    public String getFrequencyCode() {
        return this.frequencyCode;
    }

    public void setFrequencyCode(String RHS) {
        this.frequencyCode = RHS;
    }

    public String getDuration() {
        return this.duration;
    }

    public void setDuration(String RHS) {
        this.duration = RHS;
    }

    public String getDurationUnit() {
        return this.durationUnit;
    }

    public void setDurationUnit(String RHS) {
        this.durationUnit = RHS;
    }

    public String getQuantity() {
        return this.quantity;
    }

    public void setQuantity(String RHS) {
        this.quantity = RHS;
    }

    public Integer getRepeat() {
        return this.repeat;
    }

    public void setRepeat(Integer RHS) {
        if (RHS != null) {
            this.repeat = RHS;
        }
    }

    public String getLastRefillDate() {
        return this.lastRefillDate;
    }

    public void setLastRefillDate(String RHS) {
        this.lastRefillDate = RHS;
    }

    public boolean getNosubs() {
        return this.nosubs;
    }

    public void setNosubs(boolean RHS) {
        this.nosubs = RHS;
    }

    public boolean getPrn() {
        return this.prn;
    }

    public void setPrn(boolean RHS) {
        this.prn = RHS;
    }

    public String getSpecial() {
        return this.special;
    }

    public void setSpecial(String RHS) {

        if (RHS == null || RHS.length() < 6)
            MiscUtils.getLogger().error("Prescription drug instructions are missing or empty");

        this.special = RHS;
    }

    public boolean getCustomInstr() {
        return this.customInstr;
    }

    public void setCustomInstr(boolean c) {
        this.customInstr = c;
    }

    public Boolean getLongTerm() {
        return this.longTerm;
    }

    public void setLongTerm(Boolean trueFalseNull) {
        this.longTerm = trueFalseNull;
    }

    public boolean getShortTerm() {
        return this.shortTerm;
    }

    public void setShortTerm(boolean st) {
        this.shortTerm = st;
    }

    public Boolean getPastMed() {
        return this.pastMed;
    }

    public void setPastMed(Boolean trueFalseNull) {
        this.pastMed = trueFalseNull;
    }

    public boolean getDispenseInternal() {
        return dispenseInternal;
    }

    public boolean isDispenseInternal() {
        return dispenseInternal;
    }

    public void setDispenseInternal(boolean dispenseInternal) {
        this.dispenseInternal = dispenseInternal;
    }

    public Boolean getPatientCompliance() {
        return this.patientCompliance;
    }

    public void setPatientCompliance(Boolean trueFalseNull) {
        this.patientCompliance = trueFalseNull;
    }

    /**
     * Setter accepts String to handle both numeric IDs and composite IDs.
     * Only sets the int property if the input is a pure integer.
     */
    public void setDrugId(String drugId) {
        if (drugId != null) {
            try {
                this.drugId = Integer.parseInt(drugId);
            } catch (NumberFormatException _) {
                // Non-integer drugIds (like Vigilance composite IDs) are handled via request.getParameter()
            }
        }
    }

    public String getGN() {
        return GN;
    }

    public void setGN(String GN) {
        this.GN = GN;
    }

    public String getBN() {
        return BN;
    }

    public void setBN(String BN) {
        this.BN = BN;
    }

    public boolean isNosubs() {
        return nosubs;
    }

    public boolean isPrn() {
        return prn;
    }

    public boolean isCustomInstr() {
        return customInstr;
    }

    public boolean isShortTerm() {
        return shortTerm;
    }

    public String getAtcCode() {
        return atcCode;
    }

    public void setAtcCode(String atcCode) {
        this.atcCode = atcCode;
    }

    public String getRegionalIdentifier() {
        return regionalIdentifier;
    }

    public void setRegionalIdentifier(String regionalIdentifier) {
        this.regionalIdentifier = regionalIdentifier;
    }

    public String getMethod() {
        return method;
    }

    public void setMethod(String method) {
        this.method = method;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getUnitName() {
        return unitName;
    }

    public void setUnitName(String unitName) {
        this.unitName = unitName;
    }

    public String getRoute() {
        return route;
    }

    public void setRoute(String route) {
        this.route = route;
    }

    public String getDosage() {
        return dosage;
    }

    public void setDosage(String dosage) {
        this.dosage = dosage;
    }

    public String getOutsideProviderName() {
        return outsideProviderName;
    }

    public void setOutsideProviderName(String outsideProviderName) {
        this.outsideProviderName = outsideProviderName;
    }

    public String getOutsideProviderOhip() {
        return outsideProviderOhip;
    }

    public void setOutsideProviderOhip(String outsideProviderOhip) {
        this.outsideProviderOhip = outsideProviderOhip;
    }
}
