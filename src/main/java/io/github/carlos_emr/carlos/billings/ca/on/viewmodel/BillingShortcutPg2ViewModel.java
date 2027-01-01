/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.viewmodel;

import io.github.carlos_emr.carlos.billings.ca.on.support.BillingViewStrings;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The confirmation page of a hospital bill ({@code billingShortcutPg2.jsp}): the patient, the billing doctor, the referring
 * doctor, what each service date costs, and the warnings and errors.
 *
 * @since 2026-04-26
 */
public final class BillingShortcutPg2ViewModel {

    private final String demoFirst;
    private final String demoLast;
    private final String demoSex;
    private final String demoDobYy;
    private final String demoDobMm;
    private final String demoDobDd;
    private final String demoHin;
    private final String demoHcType;

    private final String referralDoctor;
    private final String referralDoctorOhip;

    private final String providerOhipNo;
    private final String providerRmaNo;

    private final String errorMsg;
    private final String warningMsg;
    private final List<NoticeLine> notices;
    private final boolean errorFlagged;

    /** True when the Confirmation names something that stops this bill being saved: a service date
     *  on which a requested code has no fee, a service date that is missing or not a date, or a
     *  service unit Ministry claims cannot carry. The page then offers Back to Edit only, as the
     *  save would be refused. */
    private final boolean saveRefused;

    /** Pre-rendered calculation-table HTML rows (the {@code msg} variable
     *  in the legacy JSP). The table assembly mixes per-line-item rows,
     *  percentage-base lines, adjust-to-min/max rows, and the running total
     *  — building this incrementally in the view-layer is fragile, so we
     *  hand the JSP a pre-rendered string. */
    private final String calculationHtml;
    private final List<CalculationRow> calculationRows;

    private final String totalAmount;

    private final String displaySex;

    /** Pre-resolved request-param echoes — the hidden-input loop in the JSP
     *  iterates {@code request.getParameterNames()} and emits one
     *  {@code <input type="hidden">} per param. The assembler captures every
     *  request parameter into this map so the JSP renders a single
     *  {@code <c:forEach>} over a known map. */
    private final Map<String, String> requestParamEchoes;
    /** Pre-rendered billDate column HTML — the legacy JSP joined the
     *  newline-split {@code billDate} param with {@code <br>}. The HTML
     *  fragment is encoded by the assembler before joining; the JSP outputs
     *  it untouched. */
    private final String billDateHtml;
    private final List<String> billDates;
    /** Resolved billing-physician label — the legacy JSP read this from a
     *  session-scoped {@code providerBean} keyed by {@code xml_provider}. */
    private final String billingProviderLabel;
    /** Resolved assigned-physician label — keyed by {@code assgProvider_no}. */
    private final String assignedProviderLabel;
    /** Visit-type label (text after the {@code |} delimiter in
     *  {@code xml_visittype}). Empty when no pipe present. */
    private final String visitTypeLabel;
    /** Billing-type label (text after the {@code |} in {@code xml_billtype}). */
    private final String billTypeLabel;
    /** Visit-location label (text after the {@code |} in {@code xml_location}). */
    private final String visitLocationLabel;
    /** SLI code (text after the {@code |} in {@code xml_slicode}). */
    private final String sliCode;
    /** When true, render "Not Applicable" for SLI; otherwise render
     *  {@link #sliCode}. The legacy logic: if the resolved sliCode starts
     *  with the configured {@code clinic_no} property, the field is N/A. */
    private final boolean sliNotApplicable;
    /** Admission date echo (the {@code xml_vdate} param). */
    private final String admissionDate;
    /** {@code demographic_name} request-param echo (rendered in the patient
     *  header). */
    private final String demographicName;
    /** {@code dxCode} request-param echo. */
    private final String dxCode;
    /** {@code rulePerc} request-param echo. */
    private final String rulePerc;
    /** {@code referralDocName} request-param echo (referral-doctor display). */
    private final String referralDocName;
    /** {@code referralCode} request-param echo (referral-doctor #). */
    private final String referralCodeParam;

    /**
     * Plain-text error or warning line displayed in the confirmation banner.
     *
     * @param kind String {@code "error"} or {@code "warning"}
     * @param text String unencoded notice text
     * @since 2027-01-01
     */
    public record NoticeLine(String kind, String text) { }

    /**
     * Structured row in the confirmation calculation table.
     *
     * @param kind String one of {@code heading}, {@code line}, {@code percentage}, {@code adjust}, {@code unpriced}, {@code total}, or {@code grandTotal}
     * @param code String unencoded service code label when applicable
     * @param description String unencoded row description or total label
     * @param amount String adjusted amount for {@code adjust} rows
     * @since 2027-01-01
     */
    public record CalculationRow(String kind, String code, String description, String amount) { }

    private BillingShortcutPg2ViewModel(Builder b) {
        this.demoFirst = BillingViewStrings.nullToEmpty(b.demoFirst);
        this.demoLast = BillingViewStrings.nullToEmpty(b.demoLast);
        this.demoSex = BillingViewStrings.nullToEmpty(b.demoSex);
        this.demoDobYy = BillingViewStrings.nullToEmpty(b.demoDobYy);
        this.demoDobMm = BillingViewStrings.nullToEmpty(b.demoDobMm);
        this.demoDobDd = BillingViewStrings.nullToEmpty(b.demoDobDd);
        this.demoHin = BillingViewStrings.nullToEmpty(b.demoHin);
        this.demoHcType = BillingViewStrings.nullToEmpty(b.demoHcType);
        this.referralDoctor = BillingViewStrings.nullToEmpty(b.referralDoctor);
        this.referralDoctorOhip = BillingViewStrings.nullToEmpty(b.referralDoctorOhip);
        this.providerOhipNo = BillingViewStrings.nullToEmpty(b.providerOhipNo);
        this.providerRmaNo = BillingViewStrings.nullToEmpty(b.providerRmaNo);
        this.errorMsg = BillingViewStrings.nullToEmpty(b.errorMsg);
        this.warningMsg = BillingViewStrings.nullToEmpty(b.warningMsg);
        this.notices = b.notices == null ? Collections.emptyList() : List.copyOf(b.notices);
        this.errorFlagged = b.errorFlagged;
        this.saveRefused = b.saveRefused;
        this.calculationHtml = BillingViewStrings.nullToEmpty(b.calculationHtml);
        this.calculationRows = b.calculationRows == null ? Collections.emptyList() : List.copyOf(b.calculationRows);
        this.totalAmount = BillingViewStrings.nullToEmpty(b.totalAmount);
        this.displaySex = BillingViewStrings.nullToEmpty(b.displaySex);
        this.requestParamEchoes = b.requestParamEchoes == null
                ? Collections.emptyMap() : Map.copyOf(b.requestParamEchoes);
        this.billDateHtml = BillingViewStrings.nullToEmpty(b.billDateHtml);
        this.billDates = b.billDates == null ? Collections.emptyList() : List.copyOf(b.billDates);
        this.billingProviderLabel = BillingViewStrings.nullToEmpty(b.billingProviderLabel);
        this.assignedProviderLabel = BillingViewStrings.nullToEmpty(b.assignedProviderLabel);
        this.visitTypeLabel = BillingViewStrings.nullToEmpty(b.visitTypeLabel);
        this.billTypeLabel = BillingViewStrings.nullToEmpty(b.billTypeLabel);
        this.visitLocationLabel = BillingViewStrings.nullToEmpty(b.visitLocationLabel);
        this.sliCode = BillingViewStrings.nullToEmpty(b.sliCode);
        this.sliNotApplicable = b.sliNotApplicable;
        this.admissionDate = BillingViewStrings.nullToEmpty(b.admissionDate);
        this.demographicName = BillingViewStrings.nullToEmpty(b.demographicName);
        this.dxCode = BillingViewStrings.nullToEmpty(b.dxCode);
        this.rulePerc = BillingViewStrings.nullToEmpty(b.rulePerc);
        this.referralDocName = BillingViewStrings.nullToEmpty(b.referralDocName);
        this.referralCodeParam = BillingViewStrings.nullToEmpty(b.referralCodeParam);
    }

    public static Builder builder() { return new Builder(); }

    public String getDemoFirst() { return demoFirst; }
    public String getDemoLast() { return demoLast; }
    public String getDemoSex() { return demoSex; }
    public String getDemoDobYy() { return demoDobYy; }
    public String getDemoDobMm() { return demoDobMm; }
    public String getDemoDobDd() { return demoDobDd; }
    public String getDemoHin() { return demoHin; }
    public String getDemoHcType() { return demoHcType; }
    public String getReferralDoctor() { return referralDoctor; }
    public String getReferralDoctorOhip() { return referralDoctorOhip; }
    public String getProviderOhipNo() { return providerOhipNo; }
    public String getProviderRmaNo() { return providerRmaNo; }
    public String getErrorMsg() { return errorMsg; }
    public String getWarningMsg() { return warningMsg; }
    /**
     * Returns structured error and warning lines for encoded JSP rendering.
     *
     * @return List&lt;NoticeLine&gt; immutable list of notices
     * @since 2027-01-01
     */
    public List<NoticeLine> getNotices() { return notices; }
    public boolean isErrorFlagged() { return errorFlagged; }
    public boolean isSaveRefused() { return saveRefused; }
    public String getCalculationHtml() { return calculationHtml; }
    /**
     * Returns structured calculation rows for encoded JSP rendering.
     *
     * @return List&lt;CalculationRow&gt; immutable list of calculation rows
     * @since 2027-01-01
     */
    public List<CalculationRow> getCalculationRows() { return calculationRows; }
    public String getTotalAmount() { return totalAmount; }
    public String getDisplaySex() { return displaySex; }
    public Map<String, String> getRequestParamEchoes() { return requestParamEchoes; }
    public String getBillDateHtml() { return billDateHtml; }
    /**
     * Returns the newline-split service date lines for encoded JSP rendering.
     *
     * @return List&lt;String&gt; immutable list of service date strings
     * @since 2027-01-01
     */
    public List<String> getBillDates() { return billDates; }
    public String getBillingProviderLabel() { return billingProviderLabel; }
    public String getAssignedProviderLabel() { return assignedProviderLabel; }
    public String getVisitTypeLabel() { return visitTypeLabel; }
    public String getBillTypeLabel() { return billTypeLabel; }
    public String getVisitLocationLabel() { return visitLocationLabel; }
    public String getSliCode() { return sliCode; }
    public boolean isSliNotApplicable() { return sliNotApplicable; }
    public String getAdmissionDate() { return admissionDate; }
    public String getDemographicName() { return demographicName; }
    public String getDxCode() { return dxCode; }
    public String getRulePerc() { return rulePerc; }
    public String getReferralDocName() { return referralDocName; }
    public String getReferralCodeParam() { return referralCodeParam; }

    public String getCombinedMsgs() { return errorMsg + warningMsg; }

    public static final class Builder {
        private String demoFirst;
        private String demoLast;
        private String demoSex;
        private String demoDobYy;
        private String demoDobMm;
        private String demoDobDd;
        private String demoHin;
        private String demoHcType;
        private String referralDoctor;
        private String referralDoctorOhip;
        private String providerOhipNo;
        private String providerRmaNo;
        private String errorMsg;
        private String warningMsg;
        private List<NoticeLine> notices;
        private boolean errorFlagged;
        private boolean saveRefused;
        private String calculationHtml;
        private List<CalculationRow> calculationRows;
        private String totalAmount;
        private String displaySex;
        private Map<String, String> requestParamEchoes;
        private String billDateHtml;
        private List<String> billDates;
        private String billingProviderLabel;
        private String assignedProviderLabel;
        private String visitTypeLabel;
        private String billTypeLabel;
        private String visitLocationLabel;
        private String sliCode;
        private boolean sliNotApplicable;
        private String admissionDate;
        private String demographicName;
        private String dxCode;
        private String rulePerc;
        private String referralDocName;
        private String referralCodeParam;

        public Builder demoFirst(String v) { this.demoFirst = v; return this; }
        public Builder demoLast(String v) { this.demoLast = v; return this; }
        public Builder demoSex(String v) { this.demoSex = v; return this; }
        public Builder demoDobYy(String v) { this.demoDobYy = v; return this; }
        public Builder demoDobMm(String v) { this.demoDobMm = v; return this; }
        public Builder demoDobDd(String v) { this.demoDobDd = v; return this; }
        public Builder demoHin(String v) { this.demoHin = v; return this; }
        public Builder demoHcType(String v) { this.demoHcType = v; return this; }
        public Builder referralDoctor(String v) { this.referralDoctor = v; return this; }
        public Builder referralDoctorOhip(String v) { this.referralDoctorOhip = v; return this; }
        public Builder providerOhipNo(String v) { this.providerOhipNo = v; return this; }
        public Builder providerRmaNo(String v) { this.providerRmaNo = v; return this; }
        public Builder errorMsg(String v) { this.errorMsg = v; return this; }
        public Builder warningMsg(String v) { this.warningMsg = v; return this; }
        /**
         * Sets structured notice lines for encoded JSP rendering.
         *
         * @param v List&lt;NoticeLine&gt; notices to copy, or {@code null} for empty
         * @return Builder this builder
         * @since 2027-01-01
         */
        public Builder notices(List<NoticeLine> v) { this.notices = v == null ? null : List.copyOf(v); return this; }
        public Builder errorFlagged(boolean v) { this.errorFlagged = v; return this; }
        public Builder saveRefused(boolean v) { this.saveRefused = v; return this; }
        public Builder calculationHtml(String v) { this.calculationHtml = v; return this; }
        /**
         * Sets structured calculation rows for encoded JSP rendering.
         *
         * @param v List&lt;CalculationRow&gt; rows to copy, or {@code null} for empty
         * @return Builder this builder
         * @since 2027-01-01
         */
        public Builder calculationRows(List<CalculationRow> v) {
            this.calculationRows = v == null ? null : List.copyOf(v); return this;
        }
        public Builder totalAmount(String v) { this.totalAmount = v; return this; }
        public Builder displaySex(String v) { this.displaySex = v; return this; }
        public Builder requestParamEchoes(Map<String, String> v) { this.requestParamEchoes = v == null ? null : Map.copyOf(v); return this; }
        public Builder billDateHtml(String v) { this.billDateHtml = v; return this; }
        /**
         * Sets the service date lines for encoded JSP rendering.
         *
         * @param v List&lt;String&gt; service date lines to copy, or {@code null} for empty
         * @return Builder this builder
         * @since 2027-01-01
         */
        public Builder billDates(List<String> v) { this.billDates = v == null ? null : List.copyOf(v); return this; }
        public Builder billingProviderLabel(String v) { this.billingProviderLabel = v; return this; }
        public Builder assignedProviderLabel(String v) { this.assignedProviderLabel = v; return this; }
        public Builder visitTypeLabel(String v) { this.visitTypeLabel = v; return this; }
        public Builder billTypeLabel(String v) { this.billTypeLabel = v; return this; }
        public Builder visitLocationLabel(String v) { this.visitLocationLabel = v; return this; }
        public Builder sliCode(String v) { this.sliCode = v; return this; }
        public Builder sliNotApplicable(boolean v) { this.sliNotApplicable = v; return this; }
        public Builder admissionDate(String v) { this.admissionDate = v; return this; }
        public Builder demographicName(String v) { this.demographicName = v; return this; }
        public Builder dxCode(String v) { this.dxCode = v; return this; }
        public Builder rulePerc(String v) { this.rulePerc = v; return this; }
        public Builder referralDocName(String v) { this.referralDocName = v; return this; }
        public Builder referralCodeParam(String v) { this.referralCodeParam = v; return this; }

        public BillingShortcutPg2ViewModel build() {
            return new BillingShortcutPg2ViewModel(this);
        }
    }
}
