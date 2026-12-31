/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.BillingBillingManager.BillingItem;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.commn.dao.BillingCdmServiceCodesDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The BC bill form's Continue (billing/CA/BC/CreateBilling): its warnings read reference tables
 * that a Flyway-built BC install ships empty, and the typed lookup
 * answers {@code null} for no rows. Continue answered HTTP 500 for every bill (issue #4716).
 * Continue also continues only the bill its form names and keeps the billing form the window
 * shows (issue #4673), and bills a WCB form only when it is the bill's own patient's. A refused
 * Continue keeps its reasons with the bill for the form it returns to (issue #4864 item 10, finding
 * 432); they were request attributes, which its redirect dropped.
 */
@DisplayName("BillingCreateBillingController")
@Tag("unit")
@Tag("billing")
class BillingCreateBillingControllerUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private BillingmasterDAO billingmasterDao;
    /** The form of the controller that was made last. */
    private CreateBillingForm form;


    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(GstSettingsService.class, mock(GstSettingsService.class));
        registerMock(BillingServiceDao.class, mock(BillingServiceDao.class));
        ServiceCodeAssociationService codes = createAndRegisterMock(ServiceCodeAssociationService.class);
        when(codes.diagnosisExists("250")).thenReturn(true);
    }

    @Test
    void shouldAddNoTimeWarning_whenNoServiceCodeNeedsATime() throws Exception {
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        org.springframework.test.util.ReflectionTestUtils.setField(action, "timeRules", List.of());
        ArrayList<BillingItem> items = new ArrayList<>();
        items.add(new BillingBillingManager().new BillingItem("00100", "1"));
        List<String> errors = new ArrayList<>();
        Method validate = BillingCreateBillingController.class
                .getDeclaredMethod("validateServiceCodeTimes", CreateBillingForm.class, PageMessages.class, ArrayList.class, List.class);
        validate.setAccessible(true);

        assertThatCode(() -> validate.invoke(action, new CreateBillingForm(), PageRequests.messages(), items, errors)).doesNotThrowAnyException();
        assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MSP", "ICBC", "WCB"})
    void shouldRefuseAnUnknownDiagnosticCode_whenTheChosenBillTypeIsAnInsurer(String billingType) throws Exception {
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        PageMessages messages = PageRequests.messages();

        List<String> errors = validateDiagnosticCodes(action, messages, billingType);

        assertThat(errors).containsExactly("oscar.billing.CA.BC.billingBC.error.invaliddxcode");
        assertThat(messages.errors()).containsExactly("Diagnostic code: ZZZZ doesn't exist in database");
    }

    @Test
    void shouldNotCheckDiagnosticCodes_whenTheChosenBillTypeIsPrivate() throws Exception {
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        PageMessages messages = PageRequests.messages();

        assertThat(validateDiagnosticCodes(action, messages, "Pri")).isEmpty();
        assertThat(messages.errors()).isEmpty();
    }

    /**
     * Checks a bill with one known and one unknown code. Its bill type holds the form's "Pri" default, as
     * billingBC.jsp leaves it; the type the clinician chose is the billing type Continue stores.
     */
    private static List<String> validateDiagnosticCodes(BillingCreateBillingController action, PageMessages messages, String billingType)
            throws Exception {
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillType("Pri");
        bill.setBillingType(billingType);
        bill.setDx1("250");
        bill.setDx2("ZZZZ");
        bill.setDx3("");
        List<String> errors = new ArrayList<>();
        Method validate = BillingCreateBillingController.class
                .getDeclaredMethod("validateDxCodeList", PageMessages.class, BillingSessionBean.class, List.class);
        validate.setAccessible(true);
        validate.invoke(action, messages, bill, errors);
        return errors;
    }

    @Test
    void shouldTellTheWindowItsBillingSessionExpired_whenItsBillIsNoLongerOpen() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        request.setSession(new MockHttpSession());
        // A well-formed key whose bill was dropped for newer ones (or never opened).
        request.setParameter(BcBillStaging.KEY_PARAMETER, "AAAAAAAAAAAAAAAAAAAAAA");

        assertThat(newController(BillingCreateBillingController.class).execute(request, response, new CreateBillingForm(), PageRequests.messages())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("Billing session expired.");
    }

    @Test
    void shouldBillTheWcbForm_whenItIsThePatientsOwn() {
        BillingmasterDAO dao = mock(BillingmasterDAO.class);
        WCB own = new WCB();
        own.setDemographic_no(101);
        when(dao.getWCBForm("7")).thenReturn(own);

        assertThat(BillingCreateBillingController.patientsWcbForm(dao, "7", 101)).isSameAs(own);
    }

    @Test
    void shouldRefuseTheWcbForm_whenItIsAnotherPatientsOrMissing() {
        BillingmasterDAO dao = mock(BillingmasterDAO.class);
        WCB other = new WCB();
        other.setDemographic_no(202);
        when(dao.getWCBForm("7")).thenReturn(other);

        assertThat(BillingCreateBillingController.patientsWcbForm(dao, "7", 101)).isNull();
        assertThat(BillingCreateBillingController.patientsWcbForm(dao, "8", 101)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-7", "7x", "12345678901"})
    void shouldRefuseTheWcbForm_whenItsIdIsMalformed(String wcbId) {
        BillingmasterDAO dao = mock(BillingmasterDAO.class);

        assertThat(BillingCreateBillingController.patientsWcbForm(dao, wcbId, 101)).isNull();
        verify(dao, never()).getWCBForm(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = " ")
    @DisplayName("should send a WCB bill without a WCB form back to the bill form, saying that one is needed")
    void shouldReturnToTheBillForm_whenAWcbBillNamesNoWcbForm(String wcbId) throws Exception {
        String key = openBillForPatient(patient("9000000001", ""));
        if (wcbId != null) {
            request.setParameter("WCBid", wcbId);
        }

        assertThat(continueBill("WCB").execute(request, response, form, PageRequests.messages())).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.takeRefusalMessages()).containsExactly("A WCB Form must be selected.");
        assertThat(staged.getBillingType()).isEqualTo("WCB");
        verifyNoInteractions(billingmasterDao);
    }

    /** Even with the warnings confirmed: a bill whose price is not known cannot be made. */
    @Test
    void shouldReturnToTheBillFormNamingTheCode_whenItsPriceIsNotAnAmount() throws Exception {
        String key = openBillForPatient(patient("9000000001", ""));
        BillingService mistyped = new BillingService();
        mistyped.setServiceCode("FAKE1");
        mistyped.setValue("12,50");
        mistyped.setGstFlag(false);
        when(SpringUtils.getBean(BillingServiceDao.class).findByServiceCode("FAKE1")).thenReturn(List.of(mistyped));
        BillingCreateBillingController action = continueBill("MSP");
        form.setXml_other1("FAKE1");
        form.setXml_other1_unit("1");
        form.setXml_provider("999998");
        form.setXml_appointment_date("2026-12-01");

        assertThat(action.execute(request, response, form, PageRequests.messageKeys())).isEqualTo(PageSupport.NONE);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.takeRefusalMessages())
                .containsExactly("oscar.billing.CA.BC.billingBC.error.codeWithoutPrice:FAKE1");
        // What the form shows again.
        assertThat(staged.getBillingProvider()).isEqualTo("999998");
        assertThat(staged.getServiceDate()).isEqualTo("2026-12-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"MSP", "ICBC", "Pri"})
    void shouldNotAskForAWcbForm_whenTheBillIsNotAWcbBill(String billType) throws Exception {
        openBillForPatient(patient("9000000001", ""));

        assertThat(continueBill(billType).execute(request, response, form, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"9000000001,NULL,9000000001", "9000000001,'',9000000001", "123456789,AB,123456789", "NULL,NULL,''"},
            nullValues = "NULL")
    @DisplayName("should keep a local card version out of the PHN")
    void shouldBillTheHealthNumberAlone_whenTheCardIsLocal(String hin, String version, String billed)
            throws Exception {
        openBillForPatient(patient(hin, version));

        assertThat(continueBill("MSP").execute(request, response, form, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);

        assertThat(BcBillStaging.resume(request).getPatientPHN()).isEqualTo(billed);
    }

    /** Stages a bill for the patient, as opening the bill form does, and names it in the request. */
    private String openBillForPatient(Demographic patient) {
        when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DxresearchDAO.class);
        createAndRegisterMock(DiagnosticCodeDao.class);
        createAndRegisterMock(BillingCdmServiceCodesDao.class);
        createAndRegisterMock(BillingPaymentTypeDao.class);
        createAndRegisterMock(ProviderDao.class);
        DemographicManager patients = createAndRegisterMock(DemographicManager.class);
        when(patients.getDemographic(any(), eq("101"))).thenReturn(patient);
        when(patients.getDemographic(any(), eq(101))).thenReturn(patient);
        request.setContextPath("/carlos");
        request.setSession(new MockHttpSession());
        BillingSessionBean bill = new BillingSessionBean();
        bill.setPatientNo("101");
        String key = BcBillStaging.open(request, bill);
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        // The billing rules have their own tests; this Continue confirms their warnings.
        request.setParameter("ignoreWarn", "true");
        return key;
    }

    private static Demographic patient(String hin, String version) {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        patient.setHin(hin);
        patient.setVer(version);
        return patient;
    }

    private BillingCreateBillingController continueBill(String billType) {
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        form = new CreateBillingForm();
        form.setXml_billtype(billType);
        form.setXml_encounter("O");
        return action;
    }

    @Test
    @DisplayName("should keep a refused Continue's reasons with its bill for the form it returns to")
    void shouldHoldTheRefusalReasons_whenContinueIsRefused() throws Exception {
        request.setContextPath("/carlos");
        request.setSession(new MockHttpSession());
        BillingSessionBean bill = new BillingSessionBean();
        String key = BcBillStaging.open(request, bill);
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        PageMessages messages = PageRequests.messages();
        messages.addErrorText("Diagnostic code: 9999 doesn't exist in database");
        messages.addErrorText("Service code: FAKE1 requires a start time");

        assertThat(action.refuse(request, response, messages, bill, List.of("oscar.billing.CA.BC.billingBC.wcb.error.enterfee")))
                .isEqualTo(PageSupport.NONE);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        MockHttpServletRequest formRender = new MockHttpServletRequest("GET", "/carlos/billing");
        formRender.setSession(request.getSession());
        formRender.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean staged = BcBillStaging.resume(formRender);
        assertThat(staged.takeRefusalMessages()).containsExactly(
                "Diagnostic code: 9999 doesn't exist in database", "Service code: FAKE1 requires a start time");
        assertThat(staged.takeWcbFormNeeds()).containsExactly("oscar.billing.CA.BC.billingBC.wcb.error.enterfee");
    }

    @Test
    void shouldRecordTheBillingFormTheWindowShows_whenContinuing() {
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        CreateBillingForm actionForm = new CreateBillingForm();
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillForm("GP");
        BillingFormData forms = mock(BillingFormData.class);
        when(forms.serviceExists("SPEC")).thenReturn(true);
        actionForm.setBillForm("SPEC");

        action.keepChosenBillForm(actionForm, bill, forms);

        assertThat(bill.getBillForm()).isEqualTo("SPEC");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"UNKNOWN", "GP' OR '1'='1", "AAAAAAAAAAAAAAAAAAAAAAAAA"})
    void shouldKeepTheBillsForm_whenThePostedFormIsNotAKnownForm(String posted) {
        BillingCreateBillingController action = newController(BillingCreateBillingController.class);
        CreateBillingForm actionForm = new CreateBillingForm();
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillForm("GP");
        BillingFormData forms = mock(BillingFormData.class);
        actionForm.setBillForm(posted);

        action.keepChosenBillForm(actionForm, bill, forms);

        assertThat(bill.getBillForm()).isEqualTo("GP");
        if (!"UNKNOWN".equals(posted)) {
            // Malformed values never reach the lookup.
            verify(forms, never()).serviceExists(any());
        }
    }

    @ParameterizedTest
    @CsvSource({"BC,66,9012372173,66", "'',66,9012372173,66", "ON,AB,9012372173AB,00"})
    void shouldSeparateDependentAndRegistration_whenStagingClaim(String province, String version,
                                                                 String number, String dependent) throws Exception {
        Demographic chart = patient("9012372173", version);
        chart.setHcType(province);
        openBillForPatient(chart);
        assertThat(continueBill("MSP").execute(request, response, form, PageRequests.messages())).isEqualTo(PageSupport.SUCCESS);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.getPatientPHN()).isEqualTo(number);
        assertThat(staged.getDependent()).isEqualTo(dependent);
    }
}
