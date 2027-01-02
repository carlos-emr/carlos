/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 * Extracted from WEB-INF/jsp/common/rxRecordDetails.jspf so the prescription
 * details fragment renders purely with JSTL and OWASP-encoded EL.
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/common/rxRecordDetails.jspf}.
 *
 * <p>All text fields hold raw values and must be encoded by the JSP at output time.
 * Problem codes are stored as a list of raw strings so the page renders line breaks
 * explicitly with {@code <br>} after encoding each entry.</p>
 *
 * @since 2027-01-01
 */
public final class RxRecordDetailsViewModel {

    private final String providerName;
    private final String patientName;
    private final String drugName;
    private final String brandName;
    private final String customName;
    private final String rxDate;
    private final String rxEndDate;
    private final boolean uncertainDuration;
    private final String writtenDate;
    private final String createDate;
    private final String pharmacyName;
    private final String atc;
    private final String din;
    private final String rxText;
    private final String specialInstructions;
    private final String dosage;
    private final String frequency;
    private final String duration;
    private final String durationUnit;
    private final String quantity;
    private final String repeats;
    private final String refillDuration;
    private final String refillQuantity;
    private final String dispenseInterval;
    private final String pickupDateTime;
    private final String unit;
    private final String method;
    private final String route;
    private final String drugForm;
    private final String strength;
    private final String unitName;
    private final String longTermKey;
    private final String shortTerm;
    private final String pastMedKey;
    private final String patientComplianceKey;
    private final String lastRefillDate;
    private final String eTreatmentType;
    private final String rxStatus;
    private final boolean showOutsideProvider;
    private final String outsideProviderName;
    private final String outsideProviderOhip;
    private final boolean showArchived;
    private final String archivedDate;
    private final String archivedReason;
    private final String protocol;
    private final String priorRxProtocol;
    private final String cdsCurrentness;
    private final String nonAuthoritative;
    private final String noSubs;
    private final List<String> problemCodes;
    private final String comment;

    /**
     * Constructs an immutable view model with all prescription record display fields.
     */
    RxRecordDetailsViewModel(Builder builder) {
        this.providerName = builder.providerName;
        this.patientName = builder.patientName;
        this.drugName = builder.drugName;
        this.brandName = builder.brandName;
        this.customName = builder.customName;
        this.rxDate = builder.rxDate;
        this.rxEndDate = builder.rxEndDate;
        this.uncertainDuration = builder.uncertainDuration;
        this.writtenDate = builder.writtenDate;
        this.createDate = builder.createDate;
        this.pharmacyName = builder.pharmacyName;
        this.atc = builder.atc;
        this.din = builder.din;
        this.rxText = builder.rxText;
        this.specialInstructions = builder.specialInstructions;
        this.dosage = builder.dosage;
        this.frequency = builder.frequency;
        this.duration = builder.duration;
        this.durationUnit = builder.durationUnit;
        this.quantity = builder.quantity;
        this.repeats = builder.repeats;
        this.refillDuration = builder.refillDuration;
        this.refillQuantity = builder.refillQuantity;
        this.dispenseInterval = builder.dispenseInterval;
        this.pickupDateTime = builder.pickupDateTime;
        this.unit = builder.unit;
        this.method = builder.method;
        this.route = builder.route;
        this.drugForm = builder.drugForm;
        this.strength = builder.strength;
        this.unitName = builder.unitName;
        this.longTermKey = builder.longTermKey;
        this.shortTerm = builder.shortTerm;
        this.pastMedKey = builder.pastMedKey;
        this.patientComplianceKey = builder.patientComplianceKey;
        this.lastRefillDate = builder.lastRefillDate;
        this.eTreatmentType = builder.eTreatmentType;
        this.rxStatus = builder.rxStatus;
        this.showOutsideProvider = builder.showOutsideProvider;
        this.outsideProviderName = builder.outsideProviderName;
        this.outsideProviderOhip = builder.outsideProviderOhip;
        this.showArchived = builder.showArchived;
        this.archivedDate = builder.archivedDate;
        this.archivedReason = builder.archivedReason;
        this.protocol = builder.protocol;
        this.priorRxProtocol = builder.priorRxProtocol;
        this.cdsCurrentness = builder.cdsCurrentness;
        this.nonAuthoritative = builder.nonAuthoritative;
        this.noSubs = builder.noSubs;
        this.problemCodes = List.copyOf(builder.problemCodes);
        this.comment = builder.comment;
    }

    static Builder builder() {
        return new Builder();
    }

    /** @return String prescriber display name */
    public String getProviderName() {
        return providerName;
    }

    /** @return String patient display name */
    public String getPatientName() {
        return patientName;
    }

    /** @return String trimmed drug name */
    public String getDrugName() {
        return drugName;
    }

    /** @return String brand name, or null when hidden */
    public String getBrandName() {
        return brandName;
    }

    /** @return String custom drug name, or null when hidden */
    public String getCustomName() {
        return customName;
    }

    /** @return String partial or full Rx start date, or null when unknown */
    public String getRxDate() {
        return rxDate;
    }

    /** @return String Rx end date, or null when unknown */
    public String getRxEndDate() {
        return rxEndDate;
    }

    /** @return boolean true when duration precision is uncertain */
    public boolean isUncertainDuration() {
        return uncertainDuration;
    }

    /** @return String partial or full written date, or null when unknown */
    public String getWrittenDate() {
        return writtenDate;
    }

    /** @return String formatted creation timestamp */
    public String getCreateDate() {
        return createDate;
    }

    /** @return String preferred pharmacy name, or empty string */
    public String getPharmacyName() {
        return pharmacyName;
    }

    /** @return String trimmed ATC code */
    public String getAtc() {
        return atc;
    }

    /** @return String trimmed DIN / regional identifier */
    public String getDin() {
        return din;
    }

    /** @return String prescription text (special) */
    public String getRxText() {
        return rxText;
    }

    /** @return String special instructions text */
    public String getSpecialInstructions() {
        return specialInstructions;
    }

    /** @return String formatted dosage display text */
    public String getDosage() {
        return dosage;
    }

    /** @return String frequency code */
    public String getFrequency() {
        return frequency;
    }

    /** @return String duration text */
    public String getDuration() {
        return duration;
    }

    /** @return String duration unit text */
    public String getDurationUnit() {
        return durationUnit;
    }

    /** @return String quantity text */
    public String getQuantity() {
        return quantity;
    }

    /** @return String repeat count, or empty string when null */
    public String getRepeats() {
        return repeats;
    }

    /** @return String refill duration, or empty string when null */
    public String getRefillDuration() {
        return refillDuration;
    }

    /** @return String refill quantity, or empty string when null */
    public String getRefillQuantity() {
        return refillQuantity;
    }

    /** @return String dispense interval text */
    public String getDispenseInterval() {
        return dispenseInterval;
    }

    /** @return String formatted pickup date or date/time */
    public String getPickupDateTime() {
        return pickupDateTime;
    }

    /** @return String trimmed unit */
    public String getUnit() {
        return unit;
    }

    /** @return String trimmed administration method */
    public String getMethod() {
        return method;
    }

    /** @return String trimmed route */
    public String getRoute() {
        return route;
    }

    /** @return String trimmed drug form */
    public String getDrugForm() {
        return drugForm;
    }

    /** @return String trimmed strength (dosage) */
    public String getStrength() {
        return strength;
    }

    /** @return String trimmed unit name, or null when hidden */
    public String getUnitName() {
        return unitName;
    }

    /** @return String resource bundle key for long-term flag */
    public String getLongTermKey() {
        return longTermKey;
    }

    /** @return String short-term flag text, or empty string when null */
    public String getShortTerm() {
        return shortTerm;
    }

    /** @return String resource bundle key for past medication flag */
    public String getPastMedKey() {
        return pastMedKey;
    }

    /** @return String resource bundle key for patient compliance flag */
    public String getPatientComplianceKey() {
        return patientComplianceKey;
    }

    /** @return String formatted last refill timestamp */
    public String getLastRefillDate() {
        return lastRefillDate;
    }

    /** @return String trimmed eTreatment type */
    public String geteTreatmentType() {
        return eTreatmentType;
    }

    /** @return String trimmed prescription status */
    public String getRxStatus() {
        return rxStatus;
    }

    /** @return boolean true when outside provider details should be shown */
    public boolean isShowOutsideProvider() {
        return showOutsideProvider;
    }

    /** @return String trimmed outside provider name */
    public String getOutsideProviderName() {
        return outsideProviderName;
    }

    /** @return String trimmed outside provider OHIP number */
    public String getOutsideProviderOhip() {
        return outsideProviderOhip;
    }

    /** @return boolean true when archived details should be shown */
    public boolean isShowArchived() {
        return showArchived;
    }

    /** @return String formatted archived timestamp */
    public String getArchivedDate() {
        return archivedDate;
    }

    /** @return String trimmed archived reason */
    public String getArchivedReason() {
        return archivedReason;
    }

    /** @return String trimmed protocol reference */
    public String getProtocol() {
        return protocol;
    }

    /** @return String trimmed prior prescription reference */
    public String getPriorRxProtocol() {
        return priorRxProtocol;
    }

    /** @return String imported medication currentness, or null when absent */
    public String getCdsCurrentness() {
        return cdsCurrentness;
    }

    /** @return String non-authoritative display value */
    public String getNonAuthoritative() {
        return nonAuthoritative;
    }

    /** @return String substitution-not-allowed display value */
    public String getNoSubs() {
        return noSubs;
    }

    /** @return List<String> raw problem code descriptions */
    public List<String> getProblemCodes() {
        return problemCodes;
    }

    /** @return String prescription comment text */
    public String getComment() {
        return comment;
    }

    static final class Builder {
        String providerName = "";
        String patientName = "";
        String drugName = "";
        String brandName;
        String customName;
        String rxDate;
        String rxEndDate;
        boolean uncertainDuration;
        String writtenDate;
        String createDate = "";
        String pharmacyName = "";
        String atc = "";
        String din = "";
        String rxText = "";
        String specialInstructions = "";
        String dosage = "";
        String frequency = "";
        String duration = "";
        String durationUnit = "";
        String quantity = "";
        String repeats = "";
        String refillDuration = "";
        String refillQuantity = "";
        String dispenseInterval = "";
        String pickupDateTime = "";
        String unit = "";
        String method = "";
        String route = "";
        String drugForm = "";
        String strength = "";
        String unitName;
        String longTermKey = "WriteScript.msgUnset";
        String shortTerm = "";
        String pastMedKey = "WriteScript.msgUnset";
        String patientComplianceKey = "WriteScript.msgUnset";
        String lastRefillDate = "";
        String eTreatmentType = "";
        String rxStatus = "";
        boolean showOutsideProvider;
        String outsideProviderName = "";
        String outsideProviderOhip = "";
        boolean showArchived;
        String archivedDate = "";
        String archivedReason = "";
        String protocol = "";
        String priorRxProtocol = "";
        String cdsCurrentness;
        String nonAuthoritative = "";
        String noSubs = "";
        List<String> problemCodes = List.of();
        String comment = "";

        RxRecordDetailsViewModel build() {
            return new RxRecordDetailsViewModel(this);
        }
    }
}
