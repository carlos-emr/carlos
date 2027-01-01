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
 * Immutable view model for {@code billingOHIPsimulation.jsp}, the
 * OHIP-extract simulation admin form.
 *
 * <p>Populated by
 * {@link io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler}
 * and exposed to the JSP as request attribute {@code simulationModel}. The preview is
 * empty until a report is asked for; the JSP then renders only the form.</p>
 *
 * @since 2026-04-25
 */
public final class BillingOhipSimulationViewModel {

    /** A single provider dropdown row: {@code provider_no | last | first}. */
    public record ProviderOption(String providerNo, String lastName, String firstName) { }

    private final boolean multisites;
    private final String billCenter;
    private final String healthOffice;
    private final String monthCode;
    private final String nowDate;
    private final String userNo;
    private final String providerView;
    private final String startDate;
    private final String endDate;
    private final boolean summaryView;
    private final List<ProviderOption> providers;
    private final SimulationPreview preview;

    /** One claim row rendered inside a simulation section. */
    public record SimulationRow(
            boolean firstOfClaim,
            String styleClass,
            String ohipNo,
            String billId,
            String demoNo,
            String demoName,
            String roster,
            String dob,
            String sex,
            String hinVer,
            String billDate,
            String serviceCode,
            String fee,
            String dx,
            String flags,
            String siteName,
            String siteBgColor) { }

    /** Pass/fail verdict and error lines for one provider section in a simulation. */
    public record SimulationVerdict(
            boolean passed,
            List<String> initialErrors,
            List<String> remainingErrors) {
        public SimulationVerdict {
            initialErrors = initialErrors == null ? Collections.emptyList() : List.copyOf(initialErrors);
            remainingErrors = remainingErrors == null ? Collections.emptyList() : List.copyOf(remainingErrors);
        }
    }

    /** One provider's structured simulation table (used for both solo and multisite previews). */
    public record SimulationSection(
            boolean multisite,
            boolean summaryView,
            String providerDomToken,
            String providerRegNum,
            String paymentDate,
            String ohipNo,
            int recordCount,
            String total,
            List<SimulationRow> rows,
            SimulationVerdict verdict) {
        public SimulationSection {
            providerDomToken = BillingViewStrings.nullToEmpty(providerDomToken);
            providerRegNum = BillingViewStrings.nullToEmpty(providerRegNum);
            paymentDate = BillingViewStrings.nullToEmpty(paymentDate);
            ohipNo = BillingViewStrings.nullToEmpty(ohipNo);
            total = BillingViewStrings.nullToEmpty(total);
            rows = rows == null ? Collections.emptyList() : List.copyOf(rows);
            verdict = verdict == null ? new SimulationVerdict(true, List.of(), List.of()) : verdict;
        }
    }

    /** OHIP simulation result data rendered by the JSP. */
    public record SimulationPreview(
            boolean present,
            boolean multisite,
            boolean summaryView,
            List<String> errorMessages,
            String bodyMarkup,
            int recordCount,
            int errorCount,
            String total,
            List<SimulationSection> sections) {
        public static final SimulationPreview EMPTY = new SimulationPreview(
                false, false, false, List.of(), "", 0, 0, "", List.of());

        public SimulationPreview(
                boolean present,
                boolean multisite,
                boolean summaryView,
                List<String> errorMessages,
                String bodyMarkup,
                int recordCount,
                int errorCount,
                String total) {
            this(present, multisite, summaryView, errorMessages, bodyMarkup, recordCount, errorCount, total, List.of());
        }

        public SimulationPreview {
            errorMessages = errorMessages == null ? Collections.emptyList() : List.copyOf(errorMessages);
            bodyMarkup = BillingViewStrings.nullToEmpty(bodyMarkup);
            total = BillingViewStrings.nullToEmpty(total);
            sections = sections == null ? Collections.emptyList() : List.copyOf(sections);
        }
    }

    private BillingOhipSimulationViewModel(Builder b) {
        this.multisites = b.multisites;
        this.billCenter = BillingViewStrings.nullToEmpty(b.billCenter);
        this.healthOffice = BillingViewStrings.nullToEmpty(b.healthOffice);
        this.monthCode = BillingViewStrings.nullToEmpty(b.monthCode);
        this.nowDate = BillingViewStrings.nullToEmpty(b.nowDate);
        this.userNo = BillingViewStrings.nullToEmpty(b.userNo);
        this.providerView = BillingViewStrings.nullToEmpty(b.providerView);
        this.startDate = BillingViewStrings.nullToEmpty(b.startDate);
        this.endDate = BillingViewStrings.nullToEmpty(b.endDate);
        this.summaryView = b.summaryView;
        this.providers = b.providers == null
                ? Collections.emptyList() : List.copyOf(b.providers);
        this.preview = b.preview == null ? SimulationPreview.EMPTY : b.preview;
    }

    public static Builder builder() { return new Builder(); }

    public boolean isMultisites() { return multisites; }
    public String getBillCenter() { return billCenter; }
    public String getHealthOffice() { return healthOffice; }
    public String getMonthCode() { return monthCode; }
    public String getNowDate() { return nowDate; }
    public String getUserNo() { return userNo; }
    public String getProviderView() { return providerView; }
    public String getStartDate() { return startDate; }
    public String getEndDate() { return endDate; }
    public boolean isSummaryView() { return summaryView; }
    public List<ProviderOption> getProviders() { return providers; }
    public SimulationPreview getPreview() { return preview; }

    public static final class Builder {
        private boolean multisites;
        private String billCenter;
        private String healthOffice;
        private String monthCode;
        private String nowDate;
        private String userNo;
        private String providerView;
        private String startDate;
        private String endDate;
        private boolean summaryView;
        private List<ProviderOption> providers;
        private SimulationPreview preview;

        public Builder multisites(boolean v) { this.multisites = v; return this; }
        public Builder billCenter(String v) { this.billCenter = v; return this; }
        public Builder healthOffice(String v) { this.healthOffice = v; return this; }
        public Builder monthCode(String v) { this.monthCode = v; return this; }
        public Builder nowDate(String v) { this.nowDate = v; return this; }
        public Builder userNo(String v) { this.userNo = v; return this; }
        public Builder providerView(String v) { this.providerView = v; return this; }
        public Builder startDate(String v) { this.startDate = v; return this; }
        public Builder endDate(String v) { this.endDate = v; return this; }
        public Builder summaryView(boolean v) { this.summaryView = v; return this; }
        public Builder providers(List<ProviderOption> v) { this.providers = v; return this; }
        public Builder preview(SimulationPreview v) { this.preview = v; return this; }

        public BillingOhipSimulationViewModel build() {
            return new BillingOhipSimulationViewModel(this);
        }
    }
}
