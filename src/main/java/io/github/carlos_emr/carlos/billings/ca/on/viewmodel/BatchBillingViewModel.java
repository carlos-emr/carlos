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

/**
 * Immutable view model for {@code billing/CA/ON/batchBilling.jsp}, the
 * provider/service-code-filtered batch-billing review page.
 *
 * <p>Bundles the provider dropdown, service-code dropdown, clinic-location
 * dropdown, and batch-bill rows the JSP renders, plus the user-no /
 * current-date / current-time hidden form values it forwards on submit.
 * Populated by
 * {@link io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillController}
 * (invoked from
 * {@link io.github.carlos_emr.carlos.billings.ca.on.web.BatchBillController})
 * and exposed as request attribute {@code batchModel}.</p>
 *
 * @since 2026-04-25
 */
public final class BatchBillingViewModel {

    private final String userNo;
    private final String nowDate;
    private final String nowTime;
    private final String defaultBillDate;

    private final String providerView;
    private final String serviceCode;
    private final String clinicView;

    private final List<ProviderOption> providers;
    private final List<String> serviceCodes;
    private final List<ClinicOption> clinicLocations;

    private final boolean rowsAvailable;
    private final boolean filterApplied;
    private final List<Row> rows;
    private final String refusalMessage;
    private final String refusedRowLabelKey;

    private BatchBillingViewModel(Builder b) {
        this.userNo = BillingViewStrings.nullToEmpty(b.userNo);
        this.nowDate = BillingViewStrings.nullToEmpty(b.nowDate);
        this.nowTime = BillingViewStrings.nullToEmpty(b.nowTime);
        this.defaultBillDate = BillingViewStrings.nullToEmpty(b.defaultBillDate);
        this.providerView = BillingViewStrings.nullToEmpty(b.providerView);
        this.serviceCode = BillingViewStrings.nullToEmpty(b.serviceCode);
        this.clinicView = BillingViewStrings.nullToEmpty(b.clinicView);
        this.providers = b.providers == null ? Collections.<ProviderOption>emptyList()
                : List.copyOf(b.providers);
        this.serviceCodes = b.serviceCodes == null ? Collections.<String>emptyList()
                : List.copyOf(b.serviceCodes);
        this.clinicLocations = b.clinicLocations == null ? Collections.<ClinicOption>emptyList()
                : List.copyOf(b.clinicLocations);
        this.rowsAvailable = b.rowsAvailable;
        this.filterApplied = b.filterApplied;
        this.rows = b.rows == null ? Collections.<Row>emptyList()
                : List.copyOf(b.rows);
        this.refusalMessage = BillingViewStrings.nullToEmpty(b.refusalMessage);
        this.refusedRowLabelKey = BillingViewStrings.nullToEmpty(b.refusedRowLabelKey);
    }

    public static Builder builder() { return new Builder(); }

    public String getUserNo() { return userNo; }
    public String getNowDate() { return nowDate; }
    public String getNowTime() { return nowTime; }
    public String getDefaultBillDate() { return defaultBillDate; }
    public String getProviderView() { return providerView; }
    public String getServiceCode() { return serviceCode; }
    public String getClinicView() { return clinicView; }
    public List<ProviderOption> getProviders() { return providers; }
    public List<String> getServiceCodes() { return serviceCodes; }
    public List<ClinicOption> getClinicLocations() { return clinicLocations; }
    /** Whether there are any current or removed submitted rows to show. */
    public boolean isRowsAvailable() { return rowsAvailable; }
    /** Whether any current row can be selected to submit or remove. */
    public boolean isSelectableRowsAvailable() {
        return rows.stream().anyMatch(row -> row.getRemovedSelectionNumber() == 0);
    }
    /**
     * {@code true} when the user submitted a non-default provider/service-code
     * filter selection. Distinguishes "no rows match" (filterApplied=true,
     * rowsAvailable=false) from "no filter yet" (filterApplied=false). The
     * legacy JSP rendered different hint text in each case.
     */
    public boolean isFilterApplied() { return filterApplied; }
    public List<Row> getRows() { return rows; }

    /**
     * Why the submitted batch was refused, nothing in it billed, when the form is shown again after a refusal; empty
     * otherwise. The text names rows by count only, never by patient or fee code.
     */
    public String getRefusalMessage() { return refusalMessage; }

    /** The message key of the label beside each refused row ({@link Row#isRefused()}); empty when none are. */
    public String getRefusedRowLabelKey() { return refusedRowLabelKey; }

    /** Provider dropdown option. */
    public static final class ProviderOption {
        private final String providerNo;
        private final String firstName;
        private final String lastName;

        public ProviderOption(String providerNo, String firstName, String lastName) {
            this.providerNo = BillingViewStrings.nullToEmpty(providerNo);
            this.firstName = BillingViewStrings.nullToEmpty(firstName);
            this.lastName = BillingViewStrings.nullToEmpty(lastName);
        }

        public String getProviderNo() { return providerNo; }
        public String getFirstName() { return firstName; }
        public String getLastName() { return lastName; }
    }

    /** Clinic-location dropdown option. */
    public static final class ClinicOption {
        private final String code;
        private final String name;

        public ClinicOption(String code, String name) {
            this.code = BillingViewStrings.nullToEmpty(code);
            this.name = BillingViewStrings.nullToEmpty(name);
        }

        public String getCode() { return code; }
        public String getName() { return name; }
    }

    /** Per-row projection used by the batch-billing review table. */
    public static final class Row {
        private final String checkboxValue;
        private final String demoName;
        private final String providerName;
        private final String serviceCode;
        private final String billingAmount;
        private final String diagnosticCode;
        private final String lastBilledDate;
        private final boolean selected;
        private final boolean refused;
        private final int removedSelectionNumber;

        public Row(String checkboxValue, String demoName, String providerName, String serviceCode,
                   String billingAmount, String diagnosticCode, String lastBilledDate) {
            this(checkboxValue, demoName, providerName, serviceCode, billingAmount, diagnosticCode, lastBilledDate,
                    false, false);
        }

        /**
         * @param selected whether the row was ticked in a batch that was refused; the form shows it ticked again
         *                 unless it was itself refused
         * @param refused  whether the row is one the refusal was about; the form marks it and leaves it unticked,
         *                 so a second submit bills the other rows
         */
        public Row(String checkboxValue, String demoName, String providerName, String serviceCode,
                   String billingAmount, String diagnosticCode, String lastBilledDate, boolean selected,
                   boolean refused) {
            this(checkboxValue, demoName, providerName, serviceCode, billingAmount, diagnosticCode, lastBilledDate,
                    selected, refused, 0);
        }

        private Row(String checkboxValue, String demoName, String providerName, String serviceCode,
                    String billingAmount, String diagnosticCode, String lastBilledDate, boolean selected,
                    boolean refused, int removedSelectionNumber) {
            this.checkboxValue = BillingViewStrings.nullToEmpty(checkboxValue);
            this.demoName = BillingViewStrings.nullToEmpty(demoName);
            this.providerName = BillingViewStrings.nullToEmpty(providerName);
            this.serviceCode = BillingViewStrings.nullToEmpty(serviceCode);
            this.billingAmount = BillingViewStrings.nullToEmpty(billingAmount);
            this.diagnosticCode = BillingViewStrings.nullToEmpty(diagnosticCode);
            this.lastBilledDate = BillingViewStrings.nullToEmpty(lastBilledDate);
            this.selected = selected;
            this.refused = refused;
            this.removedSelectionNumber = removedSelectionNumber;
        }

        /** A removed submission row has only its checkbox identity and ordinal, with no patient data lookup. */
        public static Row removedSelection(String checkboxValue, int selectionNumber) {
            return new Row(checkboxValue, "", "", "", "", "", "", false, true, selectionNumber);
        }

        public String getCheckboxValue() { return checkboxValue; }
        public String getDemoName() { return demoName; }
        public String getProviderName() { return providerName; }
        public String getServiceCode() { return serviceCode; }
        public String getBillingAmount() { return billingAmount; }
        public String getDiagnosticCode() { return diagnosticCode; }
        public String getLastBilledDate() { return lastBilledDate; }
        /** Whether the form shows the row ticked: one ticked in a refused batch that was not itself refused. */
        public boolean isChecked() { return selected && !refused; }
        /** Whether the row is one a refused batch was refused for. */
        public boolean isRefused() { return refused; }
        /** The row's position in the submitted selection, or zero for a current batch row. */
        public int getRemovedSelectionNumber() { return removedSelectionNumber; }
    }

    public static final class Builder {
        private String userNo;
        private String nowDate;
        private String nowTime;
        private String defaultBillDate;
        private String providerView;
        private String serviceCode;
        private String clinicView;
        private List<ProviderOption> providers;
        private List<String> serviceCodes;
        private List<ClinicOption> clinicLocations;
        private boolean rowsAvailable;
        private boolean filterApplied;
        private List<Row> rows;
        private String refusalMessage;
        private String refusedRowLabelKey;

        public Builder userNo(String v) { this.userNo = v; return this; }
        public Builder nowDate(String v) { this.nowDate = v; return this; }
        public Builder nowTime(String v) { this.nowTime = v; return this; }
        public Builder defaultBillDate(String v) { this.defaultBillDate = v; return this; }
        public Builder providerView(String v) { this.providerView = v; return this; }
        public Builder serviceCode(String v) { this.serviceCode = v; return this; }
        public Builder clinicView(String v) { this.clinicView = v; return this; }
        public Builder providers(List<ProviderOption> v) { this.providers = v; return this; }
        public Builder serviceCodes(List<String> v) { this.serviceCodes = v; return this; }
        public Builder clinicLocations(List<ClinicOption> v) { this.clinicLocations = v; return this; }
        public Builder rowsAvailable(boolean v) { this.rowsAvailable = v; return this; }
        public Builder filterApplied(boolean v) { this.filterApplied = v; return this; }
        public Builder rows(List<Row> v) { this.rows = v; return this; }
        public Builder refusalMessage(String v) { this.refusalMessage = v; return this; }
        public Builder refusedRowLabelKey(String v) { this.refusedRowLabelKey = v; return this; }

        public BatchBillingViewModel build() { return new BatchBillingViewModel(this); }
    }
}
