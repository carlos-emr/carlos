/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceAgeRulesDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceSexRulesDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The clinic bills privately unless somebody says otherwise: its billing form is PRI. */
@DisplayName("Prices on the BC bill form")
@Tag("integration")
@Tag("billing")
class BcBillFormPricesJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/billingBC.jsp";
    private static final String MSP_PRICE = "12.00";
    private static final String PRIVATE_PRICE = "25.00";

    @TempDir
    static Path directory;
    private static ClinicSettings settings;
    private static JspRenderServer server;
    private static BillingBcFormViewModelAssembler assembler;

    @BeforeAll
    static void startServer() throws Exception {
        settings = new ClinicSettings().set("billregion", "BC").set("visittype", "A").set("visitlocation", "00|FAKE");
        PropertyDao preferences = mock(PropertyDao.class);
        Property privateForm = new Property();
        privateForm.setValue("PRI");
        when(preferences.findGlobalByName("default_billing_form")).thenReturn(List.of(privateForm));
        CtlBillingServiceDao forms = mock(CtlBillingServiceDao.class);
        when(forms.getAllServiceTypes()).thenReturn(List.of(new Object[] {"FAKE MSP", "GP"}, new Object[] {"FAKE Private", "PRI"}));
        BillingBCDao services = mock(BillingBCDao.class);
        when(services.findBillingServices(any(), eq("Group1"), anyString(), anyString()))
                .thenAnswer(call -> List.<Object[]>of(new Object[] {"00100", "FAKE Visit", "", ""}));
        Demographic patient = new Demographic();
        patient.setDemographicNo(7);
        patient.setLastName("FAKE-Last");
        patient.setFirstName("FAKE-First");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), eq("7"))).thenReturn(patient);
        BillingreferralDao referralDao = mock(BillingreferralDao.class);
        SupServiceCodeAssocDAO supDao = mock(SupServiceCodeAssocDAO.class);
        ServiceCodeAssociationService associations = mock(ServiceCodeAssociationService.class);
        BillingPreferencesDAO billingPrefs = mock(BillingPreferencesDAO.class);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        assembler = new BillingBcFormViewModelAssembler(
                preferences, patients, referralDao, supDao, associations, billingPrefs, security);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "w")
                .bean(PropertyDao.class, preferences).bean(CtlBillingServiceDao.class, forms)
                .bean(BillingBCDao.class, services).bean(BillingServiceDao.class, FeeRows.schedule())
                .bean(DemographicManager.class, patients)
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(CtlDiagCodeDao.class, mock(CtlDiagCodeDao.class))
                .bean(BillingreferralDao.class, referralDao)
                .bean(BillingPaymentTypeDao.class, mock(BillingPaymentTypeDao.class))
                .bean(SupServiceCodeAssocDAO.class, supDao)
                .bean(ServiceCodeAssociationService.class, associations)
                .bean(BillingPreferencesDAO.class, billingPrefs)
                .bean(BillingmasterDAO.class, mock(BillingmasterDAO.class))
                .bean(CtlBillingServiceSexRulesDao.class, mock(CtlBillingServiceSexRulesDao.class))
                .bean(CtlBillingServiceAgeRulesDao.class, mock(CtlBillingServiceAgeRulesDao.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
        settings.close();
    }

    private static BillingSessionBean bill() {
        BillingSessionBean bill = new BillingSessionBean();
        bill.setPatientNo("7");
        bill.setApptNo("0");
        bill.setApptProviderNo("999998");
        bill.setApptDate("2026-10-16");
        bill.setBillRegion("BC");
        return bill;
    }

    private static Document open(BillingSessionBean bill, Map<String, String> parameters) throws Exception {
        JspRenderServer.Request request = server.request(PAGE);
        parameters.forEach(request::parameter);
        return request.render(sent -> {
            PageServletFixture.signIn(sent.getSession());
            sent.getSession().setAttribute("userrole", "doctor");
            sent.getSession().setAttribute("user", "999998");
            sent.setAttribute("billingSessionBean", bill);
            sent.setAttribute("billKey", "FAKE");
            LoggedInInfo user = mock(LoggedInInfo.class);
            when(user.getLoggedInProviderNo()).thenReturn("999998");
            sent.setAttribute("billingBcForm", assembler.assemble(sent, user));
        }).assertOk().document();
    }

    private static String typeOn(Document form) {
        return form.select("#xml_billtype option[selected]").attr("value");
    }

    private static String priceOn(Document form) {
        return form.selectFirst("#billingFormTable input[name=service]").closest("tr").lastElementChild().text();
    }

    @Test
    void shouldShowThePrivatePriceBesidePrivate_whenTheBillIsOpenedAndComesBackFromTheReview() throws Exception {
        BillingSessionBean bill = bill();

        Document opened = open(bill, Map.of());
        assertThat(typeOn(opened)).isEqualTo("Pri");
        assertThat(priceOn(opened)).isEqualTo(PRIVATE_PRICE);

        Document again = open(bill, Map.of("loadFromSession", "yes", "billKey", "FAKE"));
        assertThat(typeOn(again)).isEqualTo("Pri");
        assertThat(priceOn(again)).isEqualTo(PRIVATE_PRICE);
        assertThat(again.getElementById("billingFormTable").attr("data-private-bill")).isEqualTo("true");
    }

    /** The form asks for the table alone and names the type that it shows, whatever the clinic's own is. */
    @ParameterizedTest
    @CsvSource({"MSP," + MSP_PRICE, "ICBC," + MSP_PRICE, "Pri," + PRIVATE_PRICE})
    void shouldShowThePricesOfTheNamedType_whenOnlyTheTableIsLoaded(String type, String price) throws Exception {
        BillingSessionBean bill = bill();
        bill.setBillForm("PRI");

        assertThat(priceOn(open(bill, Map.of("xml_provider", "none", "billForm", "PRI", "billType", type)))).isEqualTo(price);
    }
}
