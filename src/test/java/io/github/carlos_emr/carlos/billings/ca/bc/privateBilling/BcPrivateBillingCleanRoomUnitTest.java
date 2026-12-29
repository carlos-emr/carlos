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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.privateBilling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreference;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingViewController;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingViewBean;
import io.github.carlos_emr.carlos.clinic.ClinicData;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Clean-room render and contract tests for BC private billing {@code viewStatement.jsp},
 * {@code bc-private-billing-statements.js}, {@code billingPreferences.jsp}, and {@code billReceipt.jsp}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@Tag("cleanroom")
@DisplayName("Batch 8b2 BC Private Billing, Preferences, and Receipt clean-room tests")
class BcPrivateBillingCleanRoomUnitTest {

    private static final String VIEW_STATEMENT_JSP = "/WEB-INF/jsp/billing/CA/BC/privateBilling/viewStatement.jsp";
    private static final String PRINT_PREVIEW_JSP = "/WEB-INF/jsp/billing/CA/BC/privateBilling/printPreview.jsp";
    private static final String BILLING_PREFS_JSP = "/WEB-INF/jsp/billing/CA/BC/billingPreferences.jsp";
    private static final String BILL_RECEIPT_JSP = "/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp";

    @Test
    void shouldRenderSemanticCarlosSelectorsAndEscapedRows_inViewStatementJsp(@TempDir Path tempDir) throws Exception {
        String jspSource = Files.readString(
                Path.of("src/main/webapp" + VIEW_STATEMENT_JSP), StandardCharsets.UTF_8);
        assertThat(jspSource).doesNotContain("<%=").doesNotContain("<% ");

        String jsSource = Files.readString(
                Path.of("src/main/webapp/js/bc-private-billing-statements.js"), StandardCharsets.UTF_8);
        assertThat(jsSource)
                .contains("carlos-bc-provider-filter")
                .contains("carlos-bc-bill-to-clinic")
                .contains("carlos-bc-print-selected")
                .contains("carlos-bc-select-all")
                .contains("carlos-bc-statement-checkbox")
                .contains("addEventListener")
                .contains("URLSearchParams");

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");

        BcPrivateBillingSummary summary = new BcPrivateBillingSummary(
                1001,
                "FAKE <script>alert(1)</script> Patient",
                "999998",
                "FAKE Clinician",
                "55",
                "FAKE <b>Insurer</b>",
                "B",
                2,
                new BigDecimal("145.50"),
                "2026-12-19");

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(VIEW_STATEMENT_JSP)
                .grantRole("doctor", "r")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(VIEW_STATEMENT_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("providers", List.of(provider));
                req.setAttribute("providerId", "999998");
                req.setAttribute("bills", List.of(summary));
            }).assertOk();

            Document html = page.document();
            assertThat(html.getElementById("carlos-bc-provider-filter")).isNotNull();
            assertThat(html.getElementById("carlos-bc-bill-to-clinic")).isNotNull();
            assertThat(html.getElementById("carlos-bc-print-selected")).isNotNull();
            assertThat(html.getElementById("carlos-bc-select-all")).isNotNull();

            Element checkbox = html.selectFirst(".carlos-bc-statement-checkbox");
            assertThat(checkbox).isNotNull();
            assertThat(checkbox.attr("data-demographic-no")).isEqualTo("1001");
            assertThat(checkbox.attr("data-recipient-id")).isEqualTo("55");

            Element container = html.getElementById("carlos-bc-private-billing-container");
            assertThat(container).isNotNull();
            assertThat(container.attr("data-list-url")).endsWith("/billing/CA/BC/privateBilling/Statements");
            assertThat(container.attr("data-preview-url")).endsWith("/billing/CA/BC/privateBilling/StatementPreview");
            // The provider this list was made for, whatever the browser puts back into the select.
            assertThat(container.attr("data-provider-id")).isEqualTo("999998");

            Element reprocessLink = html.selectFirst("a[href*='/billing/CA/BC/reprocessBill']");
            assertThat(reprocessLink).isNotNull();
            assertThat(reprocessLink.attr("href"))
                    .contains("showPRIV=show")
                    .contains("demographicNo=1001")
                    .contains("filterPatient=true")
                    .contains("submitted=yes");

            assertThat(page.body())
                    .doesNotContain("<script>alert(1)</script>")
                    .contains("145.50")
                    .contains("/js/bc-private-billing-statements.js");
        }
    }

    /**
     * A taxable service is stored with GST already in its amount, and neither the tax nor the
     * registration number is kept. A GST column could only print zero, which tells the payer that
     * no tax was charged.
     */
    @Test
    void shouldSayAmountsIncludeGst_whenStatementIsPrinted(@TempDir Path tempDir) throws Exception {
        Document html = printStatement(tempDir, BigDecimal.ZERO);

        assertThat(html.select("th").eachText())
                .contains("Amount", "Received", "Total:", "Balance:")
                .doesNotContain("GST #", "GST Amount", "Subtotal:", "Total GST:", "Adjustments:");
        assertThat(html.select("tbody td").eachText()).contains("$105.00", "FAKE Taxable Report");
        assertThat(html.select("table").first().select("thead th"))
                .hasSameSizeAs(html.select("table").first().select("tbody tr").first().select("td"));
        assertThat(html.select(".statement-page").text()).contains("Amounts include GST where applicable.");
    }

    @Test
    void shouldListAdjustmentsApartFromPayments_whenABillIsPartlyWrittenOff(@TempDir Path tempDir) throws Exception {
        Document html = printStatement(tempDir, new BigDecimal("25.00"));

        assertThat(html.select("tr:has(> th[scope=row])").eachText())
                .contains("Payments: $0.00", "Adjustments: $25.00", "Balance: $80.00");
    }

    private static Document printStatement(Path tempDir, BigDecimal adjustments) throws Exception {
        BcPrivateBillingLineItem taxable = new BcPrivateBillingLineItem(
                5001, 6001, "2026-12-01", "999998", "FAKE Clinician", "", "A0001", "FAKE Taxable Report",
                BigDecimal.ZERO, new BigDecimal("105.00"), BigDecimal.ZERO, adjustments);
        BcPrivateBillingPreview statement = new BcPrivateBillingPreview(
                1001, "FAKE-Pat FAKE-Patient", "", "", "", "", "",
                new BcPrivateBillingRecipient("7", "FAKE Insurer", "200 Oak St", "Vancouver", "BC", "V6B2B2"),
                new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(false, "", "FAKE Clinic", "", "", ""),
                "", true, List.of(taxable), BcPrivateBillingTotals.fromLineItems(List.of(taxable)));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(PRINT_PREVIEW_JSP)
                .grantRole("doctor", "r")
                .start()) {
            return server.render(PRINT_PREVIEW_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("billIds", "[]");
                req.setAttribute("patientBills", List.of(statement));
            }).assertOk().document();
        }
    }

    /**
     * Go Back and Bill To Clinic need the provider the list was filtered to. One patient can have a statement for each
     * payee, and each has its own comment box and label.
     */
    @Test
    void shouldKeepTheProviderAndSeparateComments_whenAPatientHasTwoStatements(@TempDir Path tempDir) throws Exception {
        BcPrivateBillingPreview statement = new BcPrivateBillingPreview(
                1001, "FAKE-Pat FAKE-Patient", "", "", "", "", "",
                new BcPrivateBillingRecipient("", "FAKE-Pat FAKE-Patient", "", "", "", ""),
                new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(false, "", "FAKE Clinic", "", "", ""),
                "Dr. FAKE One", true, List.of(), BcPrivateBillingTotals.fromLineItems(List.of()));

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(PRINT_PREVIEW_JSP)
                .grantRole("doctor", "r")
                .start()) {
            Document html = server.render(PRINT_PREVIEW_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.setAttribute("billIds", "[]");
                req.setAttribute("providerId", "V\"1");
                req.setAttribute("patientBills", List.of(statement, statement));
            }).assertOk().document();

            assertThat(html.getElementById("bcPrivateBillingPreviewToolbar").attr("data-provider-id")).isEqualTo("V\"1");
            assertThat(html.select(".statement-page textarea").eachAttr("id")).hasSize(2).doesNotHaveDuplicates()
                    .isEqualTo(html.select(".statement-page label").eachAttr("for"));
        }
    }

    @Test
    void shouldRenderPayeeAndClinicPreview_inBillingPreferencesJsp(@TempDir Path tempDir) throws Exception {
        PropertyDao propertyDao = mock(PropertyDao.class);
        BillingPreferencesDAO preferencesDao = mock(BillingPreferencesDAO.class);
        BcPayeeAndClinicDisplayResolver resolver = mock(BcPayeeAndClinicDisplayResolver.class);
        ClinicDAO clinicDao = mock(ClinicDAO.class);

        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Clinic");
        clinic.setClinicAddress("100 Main St");
        clinic.setClinicCity("Vancouver");
        clinic.setClinicProvince("BC");
        clinic.setClinicPostal("V6B 1A1");
        clinic.setClinicPhone("604-555-0100");
        clinic.setClinicFax("604-555-0199");
        when(clinicDao.getClinic()).thenReturn(clinic);

        BillingPreference pref = new BillingPreference();
        pref.setProviderNo("999998");
        pref.setDefaultPayeeNo("CUSTOM");

        when(preferencesDao.getUserBillingPreference("999998")).thenReturn(pref);
        when(propertyDao.isActiveBooleanProperty(Property.PROPERTY_KEY.auto_populate_refer, "999998"))
                .thenReturn(false);
        when(propertyDao.findGlobalByName("auto_populate_refer")).thenReturn(List.of());
        when(resolver.resolvePayeeInfo(pref, "999998", false))
                .thenReturn("FAKE Payee <Corp>\nLine 2");
        when(resolver.shouldDisplayClinicInfo("999998")).thenReturn(true);
        when(resolver.resolveClinicDisplay(any(ClinicData.class)))
                .thenReturn(new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false,
                        "",
                        "FAKE Clinic",
                        "100 Main St, Vancouver, BC V6B 1A1",
                        "604-555-0100",
                        "604-555-0199"));

        Provider signedInProvider = new Provider();
        signedInProvider.setProviderNo("999998");
        signedInProvider.setFirstName("FAKE");
        signedInProvider.setLastName("Doctor");
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProvider()).thenReturn(signedInProvider);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(BILLING_PREFS_JSP)
                .bean("propertyDao", propertyDao)
                .bean("billingPreferencesDAO", preferencesDao)
                .bean("bcPayeeAndClinicDisplayResolver", resolver)
                .bean("clinicDAO", clinicDao)
                .grantRole("doctor", "r")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(BILLING_PREFS_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
                req.setAttribute("billingProviderList", List.of());
                req.setAttribute("billingFormList", List.of());
                req.setAttribute("serviceLocationList", List.of());
                req.setAttribute("providerList", List.of());
                req.setAttribute("invoicePayeeInfo", "FAKE Payee <Corp>");
            }).assertOk();

            assertThat(page.body())
                    .contains("Please Make Cheque Payable To:")
                    .contains("white-space: pre-line")
                    .contains("FAKE Payee &lt;Corp&gt;")
                    .contains("FAKE Clinic")
                    .contains("Telephone: 604-555-0100")
                    .contains("Fax: 604-555-0199");
        }
    }

    @Test
    void shouldRenderPayeeAndClinicWithPhoneAndFaxIds_inBillReceiptJsp(@TempDir Path tempDir) throws Exception {
        BcPayeeAndClinicDisplayResolver resolver = mock(BcPayeeAndClinicDisplayResolver.class);
        BillingPaymentTypeDao paymentTypeDao = mock(BillingPaymentTypeDao.class);
        BillingHistoryDao billingHistoryDao = mock(BillingHistoryDao.class);
        DemographicCustDao demographicCustDao = mock(DemographicCustDao.class);
        DemographicManager demographicManager = mock(DemographicManager.class);
        ClinicDAO clinicDao = mock(ClinicDAO.class);
        DiagnosticCodeDao diagnosticCodeDao = mock(DiagnosticCodeDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);

        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Receipt Clinic");
        clinic.setClinicAddress("200 Broadway");
        clinic.setClinicCity("Vancouver");
        clinic.setClinicProvince("BC");
        clinic.setClinicPostal("V5Y 1P5");
        clinic.setClinicPhone("604-555-0200");
        clinic.setClinicFax("604-555-0299");
        when(clinicDao.getClinic()).thenReturn(clinic);

        when(paymentTypeDao.findAll()).thenReturn(List.of());
        when(resolver.shouldDisplayClinicInfo(eq("999998"))).thenReturn(true);
        when(resolver.resolveClinicDisplay(any(ClinicData.class)))
                .thenReturn(new BcPayeeAndClinicDisplayResolver.ClinicDisplayBlock(
                        false,
                        "",
                        "FAKE Receipt Clinic",
                        "200 Broadway, Vancouver, BC V5Y 1P5",
                        "604-555-0200",
                        "604-555-0299"));

        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("FAKE");
        provider.setLastName("Clinician");
        when(providerDao.getProvider("999998")).thenReturn(provider);

        BillingViewBean bean = new BillingViewBean();
        bean.setBillingNo("5001");
        bean.setBillingMasterNo("5001");
        bean.setPatientNo("1001");
        bean.setApptProviderNo("999998");
        bean.setBillingProvider("999998");
        bean.setBillingType("PRI");
        bean.setBillItem(new ArrayList<>());
        bean.setDefaultPayeeInfo("Dr. FAKE <Payee>\nSuite 300");

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setFirstName("FAKE");
        demo.setLastName("Patient");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setAddress("10 Pine St");
        demo.setCity("Vancouver");
        demo.setProvince("BC");
        demo.setPostal("V6B 1A1");
        when(demographicManager.getDemographic(any(), eq(1001))).thenReturn(demo);
        when(demographicManager.getDemographic(any(), eq("1001"))).thenReturn(demo);

        BillingViewController formBean = mock(BillingViewController.class);
        when(formBean.getRecipientName()).thenReturn("FAKE Recipient");
        when(formBean.getRecipientAddress()).thenReturn("10 Pine St");
        when(formBean.getRecipientCity()).thenReturn("Vancouver");
        when(formBean.getRecipientProvince()).thenReturn("BC");
        when(formBean.getRecipientPostal()).thenReturn("V6B 1A1");
        when(formBean.getMessageNotes()).thenReturn("FAKE invoice note");

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (JspRenderServer server = JspRenderServer.builder(tempDir)
                .jsp(BILL_RECEIPT_JSP)
                .bean("bcPayeeAndClinicDisplayResolver", resolver)
                .bean("billingPaymentTypeDao", paymentTypeDao)
                .bean("billingHistoryDao", billingHistoryDao)
                .bean("demographicCustDao", demographicCustDao)
                .bean("demographicManager", demographicManager)
                .bean("clinicDAO", clinicDao)
                .bean("diagnosticCodeDao", diagnosticCodeDao)
                .bean("providerDao", providerDao)
                .grantRole("doctor", "r")
                .start()) {
            JspRenderServer.RenderedPage page = server.render(BILL_RECEIPT_JSP, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                LoggedInInfo.setLoggedInInfoIntoSession(req.getSession(), loggedInInfo);
                req.setAttribute("billingViewBean", bean);
                req.setAttribute("billingViewForm", formBean);
                req.setAttribute("receiptBillingNos", List.of("5001"));
            }).assertOk();

            Document html = page.document();
            Element phoneCell = html.getElementById("Phone");
            Element faxCell = html.getElementById("Fax");
            assertThat(phoneCell).isNotNull();
            assertThat(phoneCell.text()).contains("604-555-0200");
            assertThat(faxCell).isNotNull();
            assertThat(faxCell.text()).contains("604-555-0299");

            assertThat(page.body())
                    .contains("white-space: pre-line")
                    .contains("Please Make Cheque Payable")
                    .contains("Dr. FAKE &lt;Payee&gt;")
                    .doesNotContain("Dr. FAKE <Payee>");
        }
    }

    @Test
    void shouldDeclareExplicitSpringQualifiers_withCaseInsensitivePriQueries() throws Exception {
        var actionCtor = BcPrivateBillingStatementController.class.getDeclaredConstructors()[0];
        var actionParams = actionCtor.getParameters();
        var prefQualifier = actionParams[4].getAnnotation(org.springframework.beans.factory.annotation.Qualifier.class);
        assertThat(prefQualifier).isNotNull();
        assertThat(prefQualifier.value()).isEqualTo("BillingPreferencesDAO");

        var resolverCtor = io.github.carlos_emr.carlos.casemgmt.service.CaseManagementNoteProgramResolver.class
                .getDeclaredConstructors()[0];
        var defaultProgQualifier = resolverCtor.getParameters()[2]
                .getAnnotation(org.springframework.beans.factory.annotation.Qualifier.class);
        assertThat(defaultProgQualifier).isNotNull();
        assertThat(defaultProgQualifier.value()).isEqualTo("providerDefaultProgramDao");

        for (String fieldName : List.of(
                "SQL_UNPAID_SUMMARIES_ALL",
                "SQL_UNPAID_SUMMARIES_BY_PROVIDER",
                "SQL_LINE_ITEMS_NO_RECIPIENT",
                "SQL_LINE_ITEMS_BY_RECIPIENT")) {
            var field = BcPrivateBillingStatementRepository.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            String sql = (String) field.get(null);
            assertThat(sql).as(fieldName).contains("UPPER(b.billingtype) = 'PRI'");
            assertThat(sql).as(fieldName).contains("b.status <> 'A'");
        }
        var byRecipientField = BcPrivateBillingStatementRepository.class.getDeclaredField("SQL_LINE_ITEMS_BY_RECIPIENT");
        byRecipientField.setAccessible(true);
        String byRecipientSql = (String) byRecipientField.get(null);
        assertThat(byRecipientSql)
                .contains("COALESCE(br.name, '')")
                .doesNotContain("AND br.id = :recipientId");
    }

    @Test
    void shouldRecognizeOnAndTrue_forCustomClinicInfoPreference() {
        PropertyDao propertyDao = mock(PropertyDao.class);
        io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao sysPrefDao =
                mock(io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao.class);
        ProviderDao providerDao = mock(ProviderDao.class);

        var customInfoPref = new io.github.carlos_emr.carlos.commn.model.SystemPreferences();
        customInfoPref.setValue("FAKE Custom Clinic Line 1\nFAKE Custom Clinic Line 2");
        when(sysPrefDao.findPreferenceByName(
                io.github.carlos_emr.carlos.commn.model.SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_custom_clinic_info))
                .thenReturn(customInfoPref);

        BcPayeeAndClinicDisplayResolver resolver =
                new BcPayeeAndClinicDisplayResolver(propertyDao, sysPrefDao, providerDao);

        for (String enabledValue : List.of("on", "ON", " on ", "true", "TRUE")) {
            var flag = new io.github.carlos_emr.carlos.commn.model.SystemPreferences();
            flag.setValue(enabledValue);
            when(sysPrefDao.findPreferenceByName(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info))
                    .thenReturn(flag);
            var block = resolver.resolveClinicDisplay(mock(ClinicData.class));
            assertThat(block.custom()).as("value=%s", enabledValue).isTrue();
            assertThat(block.customText()).isEqualTo("FAKE Custom Clinic Line 1\nFAKE Custom Clinic Line 2");
        }

        for (String disabledValue : List.of("false", "off", "")) {
            var flag = new io.github.carlos_emr.carlos.commn.model.SystemPreferences();
            flag.setValue(disabledValue);
            when(sysPrefDao.findPreferenceByName(
                    io.github.carlos_emr.carlos.commn.model.SystemPreferences.GENERAL_SETTINGS_KEYS.invoice_use_custom_clinic_info))
                    .thenReturn(flag);
            ClinicData clinicData = mock(ClinicData.class);
            when(clinicData.getClinicName()).thenReturn("FAKE Default Clinic");
            var block = resolver.resolveClinicDisplay(clinicData);
            assertThat(block.custom()).as("value=%s", disabledValue).isFalse();
            assertThat(block.clinicName()).isEqualTo("FAKE Default Clinic");
        }
    }
}
