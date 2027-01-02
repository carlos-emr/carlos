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
/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingView2ActionUnitTest.java and BillingUpdateBilling2ActionUnitTest.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillViewModel.Recipient;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcBillViewLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcReceiptService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * The bills 101 and 202 are stored, and nothing else.
 *
 * @since 2026-12-29
 */
@DisplayName("BC bill and receipt")
@Tag("unit")
@Tag("billing")
@Tag("security")
class BcReceiptControllerUnitTest {

    private static final String BILL = "/billing/CA/BC/billingView";
    private static final String RECEIPT = "/billing/CA/BC/billingViewReceipt";
    private static final String UPDATE = "/billing/CA/BC/UpdateBilling";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BcBillViewLoader bills = mock(BcBillViewLoader.class);
    private final BcReceiptService receipts = mock(BcReceiptService.class);
    private final BcBillReceiptViewModelAssembler receiptViewModel = mock(BcBillReceiptViewModelAssembler.class);
    private final BcBillReceiptViewModel receiptModel = mock(BcBillReceiptViewModel.class);
    private final BcBillViewModel first = mock(BcBillViewModel.class);
    private final BcBillViewModel second = mock(BcBillViewModel.class);
    private final ClinicSettings settings = new ClinicSettings().set("billregion", "BC");
    private final PageServletFixture pages = PageServletFixture.with(rights, BcReceiptController.class,
            () -> new BcReceiptController(bills, receipts, receiptViewModel));
    private final MockHttpSession session = new MockHttpSession();
    private MockHttpServletRequest request;

    @BeforeEach
    void allow() {
        PageServletFixture.signIn(session);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(true);
        when(bills.load(any(), any())).thenReturn(Optional.empty());
        when(bills.load(any(), eq(List.of(101)))).thenReturn(Optional.of(first));
        when(bills.load(any(), eq(List.of(202)))).thenReturn(Optional.of(second));
        when(bills.load(any(), eq(List.of(101, 202)))).thenReturn(Optional.of(first));
        when(receiptViewModel.assemble(first)).thenReturn(receiptModel);
        when(receipts.update(any(), anyInt(), any(), any(), any())).thenReturn(BcReceiptService.Outcome.UPDATED);
    }

    @AfterEach
    void close() {
        pages.close();
        settings.close();
    }

    private MockHttpServletResponse show(String address, String... numbers) throws Exception {
        request = pages.request("GET", address);
        request.setSession(session);
        if (numbers.length > 0) {
            request.setParameter("billing_no", numbers);
        }
        return pages.send(request);
    }

    /** "Update Invoice" as the receipt posts it. */
    private MockHttpServletRequest posted(String billingNo, String... receiptBillingNo) {
        request = pages.request("POST", UPDATE);
        request.setSession(session);
        request.setParameter("billingNo", billingNo);
        request.setParameter("receiptBillingNo", receiptBillingNo);
        request.setParameter("recipientName", "FAKE Insurer");
        request.setParameter("recipientAddress", "1 FAKE Road");
        request.setParameter("recipientCity", "Testville");
        request.setParameter("recipientProvince", "BC");
        request.setParameter("recipientPostal", "v6b 1a1");
        request.setParameter("messageNotes", "FAKE note");
        return request;
    }

    // Showing

    @Test
    void shouldGiveEachWindowItsOwnBill_whenTwoAreOpenInOneLogin() throws Exception {
        MockHttpServletResponse answer = show(BILL, "101");
        assertThat(request.getAttribute("billView")).isSameAs(first);
        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billingView.jsp");

        show(BILL, "202");
        assertThat(request.getAttribute("billView")).isSameAs(second);
        assertThat(session.getAttribute("billView")).isNull();
    }

    @Test
    void shouldShowTheReceipt_ofAllInvoicesInItsAddress() throws Exception {
        MockHttpServletResponse answer = show(RECEIPT, "101", "202");

        assertThat(answer.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp");
        assertThat(request.getAttribute("billView")).isSameAs(first);
        assertThat(request.getAttribute("receiptPage")).isSameAs(receiptModel);
        verify(bills).load(any(), eq(List.of(101, 202)));
    }

    /** The receipt has an address of its own. The parameter chose it once, and must not be ignored in silence. */
    @Test
    void shouldRefuseTheParameter_thatOnceChoseTheReceipt() throws Exception {
        request = pages.request("GET", BILL);
        request.setSession(session);
        request.setParameter("billing_no", "101");
        request.setParameter("receipt", "yes");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @ValueSource(strings = {BILL, RECEIPT})
    void shouldNotShowABill_thatNobodyStored(String address) throws Exception {
        assertThat(show(address, "999").getStatus()).isEqualTo(404);
    }

    @ParameterizedTest
    @CsvSource({BILL + ",''", BILL + ",12a", BILL + ",99999999999", RECEIPT + ",''", RECEIPT + ",101&receipt=no"})
    void shouldRefuseANumber_thatNoBillCanHave(String address, String number) throws Exception {
        assertThat(show(address, number).getStatus()).isEqualTo(400);
        assertThat(show(address, "101", number).getStatus()).isEqualTo(400);
        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @ValueSource(strings = {BILL, RECEIPT})
    void shouldAskForANumber_whenNoneIsSent(String address) throws Exception {
        assertThat(show(address).getStatus()).isEqualTo(400);
        verifyNoInteractions(bills);
    }

    @ParameterizedTest
    @ValueSource(strings = {BILL, RECEIPT})
    void shouldRefuseToShowABill_whenTheRoleMayNotReadBills(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("r"), isNull())).thenReturn(false);

        assertThat(show(address, "101").getStatus()).isEqualTo(403);
        verifyNoInteractions(bills);
    }

    // Updating

    @Test
    void shouldShowTheWholeReceiptAgain_afterTheUpdate() throws Exception {
        MockHttpServletResponse answer = pages.send(posted("202", "101", "202"));

        assertThat(answer.getStatus()).isEqualTo(302);
        assertThat(answer.getRedirectedUrl()).isEqualTo("/carlos" + RECEIPT + "?billing_no=202&billing_no=101");
        // The postal code is stored without its blanks.
        verify(receipts).update(any(), eq(202), eq(List.of(101, 202)),
                eq(new Recipient("FAKE Insurer", "1 FAKE Road", "Testville", "BC", "v6b1a1")), eq("FAKE note"));
    }

    @Test
    void shouldShowTheUpdatedBillAlone_whenTheReceiptNamesNoOther() throws Exception {
        posted("101").removeParameter("receiptBillingNo");

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo("/carlos" + RECEIPT + "?billing_no=101");
    }

    @ParameterizedTest
    @CsvSource({"UNKNOWN_INVOICE, 404", "SEVERAL_PATIENTS, 400"})
    void shouldSayThatNothingWasStored_whenTheInvoicesAreNotOneReceipt(BcReceiptService.Outcome outcome, int status)
            throws Exception {
        when(receipts.update(any(), anyInt(), any(), any(), any())).thenReturn(outcome);

        assertThat(pages.send(posted("101", "101", "202")).getStatus()).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({"'',101", "12a,101", "99999999999,101", "101,''", "101,102&receipt=no"})
    void shouldStoreNothing_whenANumberIsNoNumberOfABill(String billingNo, String receiptBillingNo) throws Exception {
        assertThat(pages.send(posted(billingNo, "101", receiptBillingNo)).getStatus()).isEqualTo(400);
        verifyNoInteractions(receipts);
    }

    /** A page that lost a field would blank what is stored. */
    @ParameterizedTest
    @ValueSource(strings = {"billingNo", "recipientName", "recipientAddress", "recipientCity", "recipientProvince",
            "recipientPostal", "messageNotes"})
    void shouldStoreNothing_whenAFieldIsMissing(String field) throws Exception {
        posted("101", "101").removeParameter(field);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        verifyNoInteractions(receipts);
    }

    /** The column holds six characters, and the database would cut a longer code without saying so. */
    @Test
    void shouldStoreNothing_whenThePostalCodeIsTooLong() throws Exception {
        posted("101", "101").setParameter("recipientPostal", "98101-1234");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.postalCodeTooLong");
        verifyNoInteractions(receipts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldStoreNothing_whenTheUpdateIsNotPosted(String method) throws Exception {
        posted("101", "101").setMethod(method);

        MockHttpServletResponse answer = pages.send(request);

        assertThat(answer.getStatus()).isEqualTo(405);
        assertThat(answer.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(receipts);
    }

    @Test
    void shouldStoreNothing_whenTheRoleMayNotWriteBills() throws Exception {
        when(rights.hasPrivilege(any(), eq("_billing"), eq("w"), isNull())).thenReturn(false);

        assertThat(pages.send(posted("101", "101")).getStatus()).isEqualTo(403);
        verifyNoInteractions(receipts);
    }
}
