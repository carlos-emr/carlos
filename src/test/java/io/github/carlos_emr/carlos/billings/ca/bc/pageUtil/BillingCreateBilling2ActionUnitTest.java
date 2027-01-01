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

import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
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
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The BC bill form's Continue (billing/CA/BC/CreateBilling): its warnings read reference tables
 * that a Flyway-built BC install ships empty, and the typed lookup
 * answers {@code null} for no rows. Continue answered HTTP 500 for every bill (issue #4716).
 * Continue also continues only the bill its form names and keeps the billing form the window
 * shows (issue #4673), and bills a WCB form only when it is the bill's own patient's. A refused
 * Continue keeps its reasons with the bill for the form it returns to (issue #4864 item 10, finding
 * 432); they were request attributes, which its redirect dropped.
 */
@DisplayName("BillingCreateBilling2Action")
@Tag("unit")
@Tag("billing")
class BillingCreateBilling2ActionUnitTest extends CarlosUnitTestBase {

    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
    private MockedStatic<ServletActionContext> servletActionContextMock;
    private BillingmasterDAO billingmasterDao;
    private DemographicManager stagedPatients;


    @BeforeEach
    void setUp() {
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(GstSettingsService.class, mock(GstSettingsService.class));
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        registerMock(BillingServiceDao.class, mock(BillingServiceDao.class));
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) servletActionContextMock.close();
    }

    @ParameterizedTest
    @CsvSource({"WCB,", "WCB,7", "MSP,7", "MSP,"})
    void shouldNotLoadPatientOrReport_whenChartLocksBeforeContinue(String type, String reportId) {
        openBillForPatient(patient("9000000001", ""));
        BillingSessionBean bill = BcBillStaging.resume(request);
        bill.setBillingType("WCB");
        BcBillStaging.save(request, bill);
        request.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(request));
        if (reportId != null) request.setParameter("WCBid", reportId);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(false);

        org.assertj.core.api.Assertions.assertThatThrownBy(continueBill(type)::execute)
                .isInstanceOf(SecurityException.class).hasMessage("Patient record access denied");
        verifyNoInteractions(stagedPatients, billingmasterDao);
    }

    @Test
    void shouldAddNoTimeWarning_whenNoServiceCodeNeedsATime() throws Exception {
        BillingCreateBilling2Action action = new BillingCreateBilling2Action();
        org.springframework.test.util.ReflectionTestUtils.setField(action, "timeRules", List.of());
        ArrayList<BillingItem> items = new ArrayList<>();
        items.add(new BillingBillingManager().new BillingItem("00100", "1"));
        List<String> errors = new ArrayList<>();
        Method validate = BillingCreateBilling2Action.class
                .getDeclaredMethod("validateServiceCodeTimes", ArrayList.class, List.class);
        validate.setAccessible(true);

        assertThatCode(() -> validate.invoke(action, items, errors)).doesNotThrowAnyException();
        assertThat(errors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"MSP", "ICBC", "WCB"})
    void shouldRefuseAnUnknownDiagnosticCode_whenTheChosenBillTypeIsAnInsurer(String billingType) throws Exception {
        BillingCreateBilling2Action action = dxCheckingAction();

        List<String> errors = validateDiagnosticCodes(action, billingType);

        assertThat(errors).containsExactly("oscar.billing.CA.BC.billingBC.error.invaliddxcode");
        assertThat(action.getActionErrors()).containsExactly("Diagnostic code: ZZZZ doesn't exist in database");
    }

    @Test
    void shouldNotCheckDiagnosticCodes_whenTheChosenBillTypeIsPrivate() throws Exception {
        BillingCreateBilling2Action action = dxCheckingAction();

        assertThat(validateDiagnosticCodes(action, "Pri")).isEmpty();
        assertThat(action.getActionErrors()).isEmpty();
    }

    /** An action whose message lookup needs no Struts context. */
    private static BillingCreateBilling2Action dxCheckingAction() {
        BillingCreateBilling2Action action = spy(new BillingCreateBilling2Action());
        doReturn("Diagnostic code: ZZZZ doesn't exist in database").when(action)
                .getText(eq("oscar.billing.CA.BC.billingBC.error.invaliddxcode"), any(String[].class));
        return action;
    }

    /**
     * Checks a bill with one known and one unknown code. Its bill type holds the form's "Pri" default, as
     * billingBC.jsp leaves it; the type the clinician chose is the billing type Continue stores.
     */
    private static List<String> validateDiagnosticCodes(BillingCreateBilling2Action action, String billingType)
            throws Exception {
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillType("Pri");
        bill.setBillingType(billingType);
        bill.setDx1("250");
        bill.setDx2("ZZZZ");
        bill.setDx3("");
        List<String> errors = new ArrayList<>();
        Method validate = BillingCreateBilling2Action.class
                .getDeclaredMethod("validateDxCodeList", BillingSessionBean.class, List.class);
        validate.setAccessible(true);
        try (var codes = mockConstruction(BillingAssociationPersistence.class,
                (lookup, context) -> when(lookup.dxcodeExists("250")).thenReturn(true))) {
            validate.invoke(action, bill, errors);
        }
        return errors;
    }

    @Test
    void shouldTellTheWindowItsBillingSessionExpired_whenItsBillIsNoLongerOpen() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        request.setSession(new MockHttpSession());
        // A well-formed key whose bill was dropped for newer ones (or never opened).
        request.setParameter(BcBillStaging.KEY_PARAMETER, "AAAAAAAAAAAAAAAAAAAAAA");

        assertThat(new BillingCreateBilling2Action().execute()).isEqualTo(ActionSupport.NONE);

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

        assertThat(BillingCreateBilling2Action.patientsWcbForm(dao, "7", 101)).isSameAs(own);
    }

    @Test
    void shouldRefuseTheWcbForm_whenItIsAnotherPatientsOrMissing() {
        BillingmasterDAO dao = mock(BillingmasterDAO.class);
        WCB other = new WCB();
        other.setDemographic_no(202);
        when(dao.getWCBForm("7")).thenReturn(other);

        assertThat(BillingCreateBilling2Action.patientsWcbForm(dao, "7", 101)).isNull();
        assertThat(BillingCreateBilling2Action.patientsWcbForm(dao, "8", 101)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-7", "07", "+7", " 7", "7x", "2147483648", "12345678901"})
    void shouldRefuseTheWcbForm_whenItsIdIsMalformed(String wcbId) {
        BillingmasterDAO dao = mock(BillingmasterDAO.class);

        assertThat(BillingCreateBilling2Action.patientsWcbForm(dao, wcbId, 101)).isNull();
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

        assertThat(continueBill("WCB").execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.takeRefusalMessages()).containsExactly("A WCB Form must be selected.");
        assertThat(staged.getBillingType()).isEqualTo("WCB");
        verifyNoInteractions(billingmasterDao);
    }

    @ParameterizedTest
    @CsvSource({"MSP,2026-05-15,10.00", "MSP,2026-06-01,12.00", "Pri,2026-02-28,20.00", "Pri,2026-12-01,25.00"})
    void shouldStageTheDisplayedFee_whenContinuingWithDatedPrices(String type, String day, String price) throws Exception {
        openBillForPatient(patient("9000000001", ""));
        registerMock(BillingServiceDao.class, FeeRows.schedule());
        var groups = createAndRegisterMock(BillingBCDao.class);
        when(groups.findBillingServices("BC", "Group1", "GP")).thenReturn(List.of(
                new Object[]{"00100", "FAKE", "10.00", ""}, new Object[]{"00100", "FAKE", "12.00", ""}));
        var shown = new BillingFormData().getServiceList("Group1", "GP", "BC", java.time.LocalDate.parse(day), "Pri".equals(type));
        assertThat(shown).extracting(BillingFormData.BillingService::getPrice).containsExactly(price);

        BillingCreateBilling2Action action = continueBill(type);
        action.setXml_other1(shown[0].getServiceCode());
        action.setXml_other1_unit("1");
        action.setXml_appointment_date(day);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(BcBillStaging.resume(request).getBillItem()).extracting(BillingItem::getDispPrice).containsExactly(price);
    }

    /** Even with the warnings confirmed: a bill whose price is not known cannot be made. */
    @Test
    void shouldReturnToTheBillFormNamingTheCode_whenItsPriceIsNotAnAmount() throws Exception {
        String key = openBillForPatient(patient("9000000001", ""));
        BillingService mistyped = new BillingService();
        mistyped.setRegion("BC");
        mistyped.setServiceCode("FAKE1");
        mistyped.setValue("12,50");
        mistyped.setGstFlag(false);
        when(SpringUtils.getBean(BillingServiceDao.class).findByServiceCode("FAKE1")).thenReturn(List.of(mistyped));
        BillingCreateBilling2Action action = continueBill("MSP");
        doAnswer(call -> call.getArgument(0) + ": " + String.join(",", call.<String[]>getArgument(1))).when(action)
                .getText(anyString(), any(String[].class));
        action.setXml_other1("FAKE1");
        action.setXml_other1_unit("1");
        action.setXml_provider("999998");
        action.setXml_appointment_date("2026-12-01");

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.takeRefusalMessages())
                .containsExactly("oscar.billing.CA.BC.billingBC.error.codeWithoutPrice: FAKE1");
        // What the form shows again.
        assertThat(staged.getBillingProvider()).isEqualTo("999998");
        assertThat(staged.getServiceDate()).isEqualTo("2026-12-01");
    }

    @ParameterizedTest
    @ValueSource(strings = {"MSP", "ICBC", "Pri"})
    void shouldNotAskForAWcbForm_whenTheBillIsNotAWcbBill(String billType) throws Exception {
        openBillForPatient(patient("9000000001", ""));

        assertThat(continueBill(billType).execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest
    @CsvSource(value = {"9000000001,NULL,9000000001", "9000000001,'',9000000001", "123456789,AB,123456789", "NULL,NULL,''"},
            nullValues = "NULL")
    @DisplayName("should keep a local card version out of the PHN")
    void shouldBillTheHealthNumberAlone_whenTheCardIsLocal(String hin, String version, String billed)
            throws Exception {
        openBillForPatient(patient(hin, version));

        assertThat(continueBill("MSP").execute()).isEqualTo(ActionSupport.SUCCESS);

        assertThat(BcBillStaging.resume(request).getPatientPHN()).isEqualTo(billed);
    }

    @Test
    void shouldNotReadTheReport_whenContinueNoLongerHasPatientAccess() {
        openBillForPatient(patient("9000000001", ""));
        request.setParameter("WCBid", "2147483647");
        when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("r"), eq("101"))).thenReturn(false);
        org.assertj.core.api.Assertions.assertThatThrownBy(continueBill("WCB")::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(billingmasterDao);
    }

    @Test
    void shouldRefuseAStaleContinue_whenAnotherEditorAlreadyUpdatedTheBill() throws Exception {
        openBillForPatient(patient("9000000001", ""));
        request.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(request));
        BillingSessionBean updated = BcBillStaging.resume(request);
        updated.setBillingProvider("222");
        BcBillStaging.save(request, updated);

        assertThat(continueBill("WCB").execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("global.formSubmission.stale");
        assertThat(BcBillStaging.resume(request).getBillingProvider()).isEqualTo("222");
    }

    @Test
    void shouldRefuseAKeyOnlyPost_whenTheEditorRevisionIsMissing() throws Exception {
        openBillForPatient(patient("9000000001", ""));
        request.removeParameter(BcBillStaging.REVISION_PARAMETER);
        assertThat(continueBill("MSP").execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("global.formSubmission.stale");
    }

    @Test
    void shouldPreserveAnotherEditorsChanges_whenTwoContinuesResumeTheSameRevision() throws Exception {
        String key = openBillForPatient(patient("9000000001", ""));
        var first = continueBill("MSP");
        first.setXml_provider("333");
        var other = new MockHttpServletRequest();
        other.setSession(request.getSession());
        other.setParameter(BcBillStaging.KEY_PARAMETER, key);
        other.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(request));
        other.setParameter("ignoreWarn", "true");
        var second = continueBill("MSP");
        second.request = other;
        second.response = new MockHttpServletResponse();
        // Run the first Continue after the second has obtained its copy but before its store.
        org.mockito.Mockito.doAnswer(invocation -> {
            assertThat(first.execute()).isEqualTo(ActionSupport.SUCCESS);
            return "444";
        }).doReturn("444").when(second).getXml_provider();
        assertThat(second.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(((MockHttpServletResponse) second.response).getStatus()).isEqualTo(409);
        assertThat(other.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("global.formSubmission.stale");
        assertThat(BcBillStaging.resume(other).getBillingProvider()).isEqualTo("333");
    }

    @Test
    void shouldNotStoreARefusal_whenTheReviewHasAlreadyAdvanced() throws Exception {
        String key = openBillForPatient(patient("9000000001", ""));
        var other = new MockHttpServletRequest();
        other.setSession(request.getSession());
        other.setParameter(BcBillStaging.KEY_PARAMETER, key);
        var first = BcBillStaging.resume(request);
        var advanced = BcBillStaging.resume(other);
        advanced.setBillingProvider("444");
        BcBillStaging.save(other, advanced);
        assertThat(new BillingCreateBilling2Action().refuse(first, List.of())).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("global.formSubmission.stale");
        assertThat(BcBillStaging.resume(other).getBillingProvider()).isEqualTo("444");
    }

    /** Stages a bill for the patient, as opening the bill form does, and names it in the request. */
    private String openBillForPatient(Demographic patient) {
        when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.hasPrivilege(any(), eq("_billing"), eq("r"), eq("101"))).thenReturn(true);
        org.mockito.Mockito.lenient().when(securityInfoManager.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(true);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(DxresearchDAO.class);
        createAndRegisterMock(DiagnosticCodeDao.class);
        createAndRegisterMock(BillingCdmServiceCodesDao.class);
        createAndRegisterMock(BillingPaymentTypeDao.class);
        createAndRegisterMock(ProviderDao.class);
        stagedPatients = createAndRegisterMock(DemographicManager.class);
        when(stagedPatients.getDemographic(any(), eq("101"))).thenReturn(patient);
        when(stagedPatients.getDemographic(any(), eq(101))).thenReturn(patient);
        request.setContextPath("/carlos");
        request.setSession(new MockHttpSession());
        BillingSessionBean bill = new BillingSessionBean();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), mock(LoggedInInfo.class));
        bill.setPatientNo("101");
        String key = BcBillStaging.open(request, bill);
        request.setParameter(BcBillStaging.KEY_PARAMETER, key);
        request.setParameter(BcBillStaging.REVISION_PARAMETER, BcBillStaging.revision(request));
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

    private BillingCreateBilling2Action continueBill(String billType) {
        billingmasterDao = createAndRegisterMock(BillingmasterDAO.class);
        BillingCreateBilling2Action action = spy(new BillingCreateBilling2Action());
        doReturn("A WCB Form must be selected.").when(action)
                .getText("oscar.billing.CA.BC.billingBC.wcb.error.formRequired");
        action.setXml_billtype(billType);
        action.setXml_encounter("O");
        return action;
    }

    @Test
    @DisplayName("should keep a refused Continue's reasons with its bill for the form it returns to")
    void shouldHoldTheRefusalReasons_whenContinueIsRefused() throws Exception {
        request.setContextPath("/carlos");
        request.setSession(new MockHttpSession());
        BillingSessionBean bill = new BillingSessionBean();
        String key = BcBillStaging.open(request, bill);
        BillingCreateBilling2Action action = new BillingCreateBilling2Action();
        action.addActionError("Diagnostic code: 9999 doesn't exist in database<br/>");
        action.addActionError("Service code: FAKE1 requires a start time<br />");

        assertThat(action.refuse(bill, List.of("oscar.billing.CA.BC.billingBC.wcb.error.enterfee")))
                .isEqualTo(ActionSupport.NONE);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/billing?billKey=" + key);
        MockHttpServletRequest formRender = new MockHttpServletRequest("GET", "/carlos/billing");
        formRender.setSession(request.getSession());
        formRender.setParameter(BcBillStaging.KEY_PARAMETER, key);
        BillingSessionBean staged = BcBillStaging.resume(formRender);
        // Each message is listed on its own, so the break that ended each one is dropped.
        assertThat(staged.takeRefusalMessages()).containsExactly(
                "Diagnostic code: 9999 doesn't exist in database", "Service code: FAKE1 requires a start time");
        assertThat(staged.takeWcbFormNeeds()).containsExactly("oscar.billing.CA.BC.billingBC.wcb.error.enterfee");
    }

    @Test
    void shouldRecordTheBillingFormTheWindowShows_whenContinuing() {
        BillingCreateBilling2Action action = new BillingCreateBilling2Action();
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillForm("GP");
        BillingFormData forms = mock(BillingFormData.class);
        when(forms.serviceExists("SPEC")).thenReturn(true);
        action.setBillForm("SPEC");

        action.keepChosenBillForm(bill, forms);

        assertThat(bill.getBillForm()).isEqualTo("SPEC");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"UNKNOWN", "GP' OR '1'='1", "AAAAAAAAAAAAAAAAAAAAAAAAA"})
    void shouldKeepTheBillsForm_whenThePostedFormIsNotAKnownForm(String posted) {
        BillingCreateBilling2Action action = new BillingCreateBilling2Action();
        BillingSessionBean bill = new BillingSessionBean();
        bill.setBillForm("GP");
        BillingFormData forms = mock(BillingFormData.class);
        action.setBillForm(posted);

        action.keepChosenBillForm(bill, forms);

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
        assertThat(continueBill("MSP").execute()).isEqualTo(ActionSupport.SUCCESS);
        BillingSessionBean staged = BcBillStaging.resume(request);
        assertThat(staged.getPatientPHN()).isEqualTo(number);
        assertThat(staged.getDependent()).isEqualTo(dependent);
    }
}
