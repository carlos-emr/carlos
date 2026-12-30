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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billings.ca.on.BillingPaymentLedger;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnCorrectionVersion;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnCorrectionViewModel;
import io.github.carlos_emr.carlos.commn.dao.BillingONEAReportDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONErrorCodeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONExtDao;
import io.github.carlos_emr.carlos.commn.dao.BillingONPaymentDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao;
import io.github.carlos_emr.carlos.commn.dao.RaDetailDao;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONExt;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.BillingONPayment;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingOnCorrectionRenderComposer}. Exercise the
 * no-bill branch of {@code compose(...)}, which drives clinic-location loading,
 * the privilege-gated edit flag, and the first-party paid-block default — the
 * branches with no dependency on {@link io.github.carlos_emr.CarlosProperties}
 * state beyond defaultable scalar lookups.
 *
 * @since 2026-04-29
 */
@DisplayName("BillingOnCorrectionRenderComposer")
@Tag("unit")
@Tag("billing")
class BillingOnCorrectionRenderComposerUnitTest {

    private SecurityInfoManager securityInfoManager;
    private BillingServiceDao billingServiceDao;
    private BillingONExtDao bExtDao;
    private BillingONPaymentDao billingONPaymentDao;
    private BillingONEAReportDao billingONEAReportDao;
    private BillingONErrorCodeDao billingONErrorCodeDao;
    private RaDetailDao raDetailDao;
    private ClinicLocationDao clinicLocationDao;
    private ClinicNbrDao clinicNbrDao;
    private BillingThirdPartyRecordService thirdPartyRecordService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;

    private BillingOnCorrectionRenderComposer composer;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        billingServiceDao = mock(BillingServiceDao.class);
        bExtDao = mock(BillingONExtDao.class);
        billingONPaymentDao = mock(BillingONPaymentDao.class);
        billingONEAReportDao = mock(BillingONEAReportDao.class);
        billingONErrorCodeDao = mock(BillingONErrorCodeDao.class);
        raDetailDao = mock(RaDetailDao.class);
        clinicLocationDao = mock(ClinicLocationDao.class);
        clinicNbrDao = mock(ClinicNbrDao.class);
        thirdPartyRecordService = mock(BillingThirdPartyRecordService.class);
        loggedInInfo = mock(LoggedInInfo.class);

        request = new MockHttpServletRequest();

        composer = new BillingOnCorrectionRenderComposer(
                securityInfoManager, billingServiceDao, bExtDao, billingONPaymentDao,
                billingONEAReportDao, billingONErrorCodeDao, raDetailDao,
                clinicLocationDao, clinicNbrDao, thirdPartyRecordService);
    }


    @Test
    void shouldRenderFirstPartyDefaults_whenBCh1IsNull() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.<ClinicLocation>of());

        BillingOnCorrectionViewModel.Builder b = BillingOnCorrectionViewModel.builder();
        composer.compose(b, request, loggedInInfo,
                /*bCh1*/ null,
                /*billNo*/ null,
                /*multiSiteProvider*/ false,
                /*payProgram*/ null);
        BillingOnCorrectionViewModel vm = b.build();

        // Privilege gate flips canEditBilling.
        assertThat(vm.isCanEditBilling()).isTrue();
        // No bill loaded → can never be a third-party invoice.
        assertThat(vm.isThirdParty()).isFalse();
        assertThat(vm.getPaymentBlock().firstPartyInputs()).isTrue();
        assertThat(vm.getPaymentBlock().payment()).isEqualTo("0.00");
        assertThat(vm.getPaymentBlock().oldPayment()).isEqualTo("0.00");
        assertThat(vm.getPaymentBlock().refund()).isEqualTo("0.00");
        assertThat(vm.getPayer()).isEmpty();
        // No bill → no error-report DAO calls and an empty entries list.
        assertThat(vm.getErrorReportEntries()).isEmpty();
        verifyNoInteractions(billingONEAReportDao, billingONErrorCodeDao, raDetailDao);
        // Clinic-location dropdown is loaded regardless of bill state.
        verify(clinicLocationDao).findByClinicNo(1);
        // No bill → no version to post back (#7154 A18).
        assertThat(vm.getCorrectionVersion()).isEmpty();
    }

    @Test
    void shouldDenyEdit_whenPrivilegeMissing() {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.<ClinicLocation>of());

        BillingOnCorrectionViewModel.Builder b = BillingOnCorrectionViewModel.builder();
        composer.compose(b, request, loggedInInfo, null, null, false, null);
        BillingOnCorrectionViewModel vm = b.build();

        assertThat(vm.isCanEditBilling()).isFalse();
    }

    @Test
    void shouldDenyEdit_whenLoggedInInfoIsNull() {
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.<ClinicLocation>of());

        BillingOnCorrectionViewModel.Builder b = BillingOnCorrectionViewModel.builder();
        composer.compose(b, request, /*loggedInInfo*/ null, null, null, false, null);
        BillingOnCorrectionViewModel vm = b.build();

        // Null session must short-circuit the privilege check rather than
        // reaching SecurityInfoManager (which would NPE on null principal).
        assertThat(vm.isCanEditBilling()).isFalse();
        verifyNoInteractions(securityInfoManager);
    }

    @Test
    void shouldRenderTheActiveLinesInIdOrder_whenTheBillHoldsThemOutOfOrder() {
        // The correction service pairs posted rows with same-valued lines in id order, so the page
        // must render them in that order too (#7154 A6).
        BillingONCHeader1 bill = new BillingONCHeader1();
        bill.addBillingItem(item(9, "A007A", "2", "60.00", "O"));
        bill.addBillingItem(item(1, "A007A", "1", "99.00", "D"));
        bill.addBillingItem(item(3, "A007A", "1", "30.00", "S"));

        List<BillingOnCorrectionViewModel.BillItemEntry> rows = composer.loadBillItems(bill, true);

        assertThat(rows).extracting(BillingOnCorrectionViewModel.BillItemEntry::fee)
                .containsExactly("30.00", "60.00");
        assertThat(rows).extracting(BillingOnCorrectionViewModel.BillItemEntry::status)
                .containsExactly("checked", "");
    }

    @Test
    void shouldRenderOnlyRecoverableLines_whenBillIsDeleted() {
        BillingONCHeader1 bill = new BillingONCHeader1();
        bill.setStatus("D");
        BillingONItem settled = item(1, "A007A", "1", "30.00", "S");
        settled.deleteWithBill();
        bill.addBillingItem(settled);
        bill.addBillingItem(item(2, "A007A", "1", "99.00", "D"));
        bill.addBillingItem(item(3, "K005A", "1", "40.00", "O"));

        List<BillingOnCorrectionViewModel.BillItemEntry> rows = composer.loadBillItems(bill, true);

        assertThat(rows).extracting(BillingOnCorrectionViewModel.BillItemEntry::fee)
                .containsExactly("30.00", "40.00");
        assertThat(rows).extracting(BillingOnCorrectionViewModel.BillItemEntry::status)
                .containsExactly("checked", "");
        String version = composer.correctionVersion(bill);
        settled.markDeleted();
        assertThat(composer.correctionVersion(bill)).isNotEqualTo(version);
        assertThat(bill.correctionItems()).hasSize(1);
    }

    @Test
    void shouldComputeTheCorrectionVersion_fromTheBillAndItsExtensions() {
        BillingONCHeader1 bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.addBillingItem(item(7, "A007A", "1", "30.00", "O"));
        BillingONExt billTo = new BillingONExt();
        billTo.setValue("Acme");
        billTo.setStatus('1');
        when(bExtDao.getBillTo(bill)).thenReturn(billTo);

        String version = composer.correctionVersion(bill);

        assertThat(version).isEqualTo(BillingOnCorrectionVersion.of(bill, billTo, null, null))
                .matches("[0-9a-f]{64}");
        verify(bExtDao).getDueDate(bill);
        verify(bExtDao).getUseBillTo(bill);
    }

    @Test
    void shouldLeaveTheCorrectionVersionEmpty_whenNoBillIsLoaded() {
        assertThat(composer.correctionVersion(null)).isEmpty();
        verifyNoInteractions(bExtDao);
    }

    @Test
    void shouldRenderTheCorrectionVersion_whenABillIsComposed() {
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.<ClinicLocation>of());
        BillingONCHeader1 bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.addBillingItem(item(7, "A007A", "1", "30.00", "O"));

        BillingOnCorrectionViewModel.Builder b = BillingOnCorrectionViewModel.builder();
        composer.compose(b, request, loggedInInfo, bill, "42", true, "HCP");

        assertThat(b.build().getCorrectionVersion())
                .isEqualTo(BillingOnCorrectionVersion.of(bill, null, null, null));
    }

    @Test
    void shouldShowNetPaymentAndBalance_whenThirdPartyBillHasRefund() throws Exception {
        // 100.00 billed, 60.00 paid with 5.00 written off, then 10.00 refunded: the page shows
        // 50.00 received and 45.00 owing (#7154 C1).
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.<ClinicLocation>of());
        BillingONCHeader1 bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.setTotal(new BigDecimal("100.00"));
        bill.setPayProgram("PAT");
        bill.setBillingDate(new java.text.SimpleDateFormat("yyyy-MM-dd").parse("2026-03-04"));
        when(thirdPartyRecordService.get3rdPartBillProp("42")).thenReturn(new Properties());
        BillingONPayment paid = new BillingONPayment();
        paid.setId(1);
        paid.setBillingNo(42);
        paid.setTotal_payment(new BigDecimal("60.00"));
        paid.setTotal_discount(new BigDecimal("5.0"));
        BillingONPayment refunded = new BillingONPayment();
        refunded.setId(2);
        refunded.setBillingNo(42);
        refunded.setTotal_refund(new BigDecimal("10"));
        when(billingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid, refunded));

        BillingOnCorrectionViewModel.Builder b = BillingOnCorrectionViewModel.builder();
        composer.compose(b, request, loggedInInfo, bill, "42", true, "PAT");
        BillingOnCorrectionViewModel vm = b.build();

        assertThat(vm.isThirdParty()).isTrue();
        assertThat(vm.getPaymentBlock().payment()).isEqualTo("$50.00");
        assertThat(vm.getPaymentBlock().balance()).isEqualTo("$45.00");
        // Payments never feed the version the save checks: recording one does not refuse an
        // open correction form.
        assertThat(vm.getCorrectionVersion()).isEqualTo(BillingOnCorrectionVersion.of(bill, null, null, null));
    }

    @ParameterizedTest
    @CsvSource({"105.00,-5.00,-$5.00", "100.00,0.00,$0.00", "95.00,5.00,$5.00"})
    void shouldDisplayTheLedgerBalanceWithOneSign_whenTheInvoiceHasAPayment(String paidValue,
                                                                        String expectedBalance, String displayed) {
        when(clinicLocationDao.findByClinicNo(1)).thenReturn(List.of());
        BillingONCHeader1 bill = new BillingONCHeader1();
        ReflectionTestUtils.setField(bill, "id", 42);
        bill.setTotal(new BigDecimal("100.00"));
        bill.setPayProgram("PAT");
        when(thirdPartyRecordService.get3rdPartBillProp("42")).thenReturn(new Properties());
        BillingONPayment paid = new BillingONPayment();
        paid.setId(1);
        paid.setBillingNo(42);
        paid.setTotal_payment(new BigDecimal(paidValue));
        when(billingONPaymentDao.find3rdPartyPaymentsByBillingNoWithExtItems(42)).thenReturn(List.of(paid));
        assertThat(BillingPaymentLedger.of(bill, List.of(paid))
                .balance(bill.getTotal())).isEqualByComparingTo(expectedBalance);

        BillingOnCorrectionViewModel.Builder builder = BillingOnCorrectionViewModel.builder();
        composer.compose(builder, request, loggedInInfo, bill, "42", true, "PAT");

        assertThat(builder.build().getPaymentBlock().balance()).isEqualTo(displayed);
    }

    private static BillingONItem item(int id, String code, String units, String fee, String status) {
        BillingONItem item = new BillingONItem();
        ReflectionTestUtils.setField(item, "id", id);
        item.setServiceCode(code);
        item.setServiceCount(units);
        item.setFee(fee);
        item.setStatus(status);
        return item;
    }
}
