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
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillRecipients;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** POST-only guard coverage for the BC billing update action. */
@DisplayName("BillingUpdateBillingController")
@Tag("unit")
@Tag("billing")
class BillingUpdateBillingControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock private SecurityInfoManager securityInfoManager;
    @Mock private LoggedInInfo loggedInInfo;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        registerMock(SecurityInfoManager.class, securityInfoManager);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    @Test
    void shouldRejectGetBeforeBillingWrites_whenUpdateSubmittedWithoutPost() throws Exception {
        request.setMethod("GET");

        String result = newController(BillingUpdateBillingController.class).execute(request, response, new BillingUpdateBillingForm());

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_billing"),
                eq("w"), isNull());
    }

    /**
     * The receipt's Update Invoice posted an empty billingNo, which ended in a NumberFormatException
     * and an HTTP 500 (issue #4717). A missing, non-numeric or over-long number is now refused before
     * any read or write.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "12a", "0000000000123"})
    void shouldRefuseWithBadRequest_whenBillingNoIsNotABillNumber(String billingNo) throws Exception {
        request.setMethod("POST");
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        registerBillingDaos(billingmasterDao);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo(billingNo);
        String result = action.execute(request, response, form);

        // Refused before any write: a number the receipt view refuses would otherwise be updated
        // and then shown as an error.
        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(billingmasterDao);
    }

    /**
     * The receipt posts no billing provider. Updating the recipient or the note must not write that
     * missing value over the bill lines' payee (issue #4717).
     */
    @Test
    void shouldLeavePayeeAlone_whenReceiptPostsNoProvider() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        Billingmaster line = new Billingmaster();
        line.setPayeeNo("111111");
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        when(billingmasterDao.lockClaimLines(123)).thenReturn(List.of(line));
        registerBillingDaos(billingmasterDao);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("123");
        form.setMessageNotes("FAKE note");
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo("redirect:/billing/CA/BC/billingView?billing_no=123&receipt=yes");
        assertThat(line.getPayeeNo()).isEqualTo("111111");
        verify(billingmasterDao, never()).lockClaimLines(anyInt());
    }

    @Test
    void shouldSetPayee_whenProviderIsSent() throws Exception {
        request.setMethod("POST");
        request.setParameter("billingProvider", "999998");
        request.getSession().setAttribute("user", "999998");
        Billingmaster line = new Billingmaster();
        line.setPayeeNo("111111");
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        when(billingmasterDao.lockClaimLines(123)).thenReturn(List.of(line));
        registerBillingDaos(billingmasterDao);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("123");
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo("redirect:/billing/CA/BC/billingView?billing_no=123&receipt=yes");
        assertThat(line.getPayeeNo()).isEqualTo("999998");
    }

    /**
     * Issue #4673: the receipt shown after Update Invoice is the view of the receipt the update
     * came from. A private bill is saved one row per service line and its receipt combines them,
     * so the view names every one of them, the updated bill first.
     */
    @Test
    void shouldShowTheWholeReceiptAgain_whenItCombinesSeveralBills() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        registerBillingDaos(mock(BillingmasterDAO.class));

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("101");
        form.setReceiptBillingNo(new String[]{"101", "102"});
        String result = action.execute(request, response, form);

        assertThat(result)
                .isEqualTo("redirect:/billing/CA/BC/billingView?billing_no=101&billing_no=102&receipt=yes");
    }

    /** The same through the page servlet: the posted fields reach the update, and the browser its receipt. */
    @Test
    void shouldSendTheBrowserToTheReceipt_whenTheFormIsPosted() throws Exception {
        registerBillingDaos(mock(BillingmasterDAO.class));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn("BC");
        try (PageServletFixture pages = PageServletFixture.with(BillingUpdateBillingController.class,
                () -> newController(BillingUpdateBillingController.class));
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            MockHttpServletRequest posted = pages.signedIn("POST", "/billing/CA/BC/UpdateBilling");
            posted.setParameter("billingNo", "101");
            posted.setParameter("receiptBillingNo", "101", "102");

            MockHttpServletResponse answer = pages.send(posted);

            assertThat(answer.getStatus()).isEqualTo(302);
            assertThat(answer.getRedirectedUrl())
                    .isEqualTo("/carlos/billing/CA/BC/billingView?billing_no=101&billing_no=102&receipt=yes");
        }
    }

    @Test
    void shouldShowTheUpdatedBillAlone_whenTheReceiptNamesNoOtherBill() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        registerBillingDaos(mock(BillingmasterDAO.class));

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("123");
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo("redirect:/billing/CA/BC/billingView?billing_no=123&receipt=yes");
    }

    /** The receipt's bill numbers end up in the redirect: anything else is refused before any write. */
    @Test
    void shouldRefuseBeforeAnyWrite_whenAReceiptBillIsNotABillNumber() throws Exception {
        request.setMethod("POST");
        request.getSession().setAttribute("user", "999998");
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        registerBillingDaos(billingmasterDao);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("101");
        form.setReceiptBillingNo(new String[]{"101", "102&receipt=no"});
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(billingmasterDao);
    }

    /** The column holds six characters, and the database would cut a longer code without saying so. */
    @Test
    void shouldRefuseBeforeAnyWrite_whenThePostalCodeIsTooLongToStore() throws Exception {
        request.setMethod("POST");
        request.setParameter("billingProvider", "999998");
        BillingmasterDAO billingmasterDao = mock(BillingmasterDAO.class);
        registerBillingDaos(billingmasterDao);
        BillRecipientsDao recipients = mock(BillRecipientsDao.class);
        registerMock(BillRecipientsDao.class, recipients);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("123");
        form.setRecipientPostal("98101-1234");
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute(RefusalNotice.KEY_ATTRIBUTE)).isEqualTo("error.refusal.postalCodeTooLong");
        verifyNoInteractions(billingmasterDao, recipients);
    }

    @Test
    void shouldStoreTheWholePostalCode_whenItIsTypedWithItsSpace() throws Exception {
        request.setMethod("POST");
        registerBillingDaos(mock(BillingmasterDAO.class));
        BillRecipientsDao recipients = mock(BillRecipientsDao.class);
        registerMock(BillRecipientsDao.class, recipients);

        BillingUpdateBillingController action = newController(BillingUpdateBillingController.class);
        BillingUpdateBillingForm form = new BillingUpdateBillingForm();
        form.setBillingNo("123");
        form.setRecipientPostal("v6b 1a1");
        String result = action.execute(request, response, form);

        assertThat(result).isEqualTo("redirect:/billing/CA/BC/billingView?billing_no=123&receipt=yes");
        ArgumentCaptor<BillRecipients> stored = ArgumentCaptor.forClass(BillRecipients.class);
        verify(recipients).persist(stored.capture());
        assertThat(stored.getValue().getPostal()).isEqualTo("V6B1A1");
    }

    /** The DAOs the update reaches itself and through MSPReconcile and BillingNote. Every bill is of patient 101. */
    private void registerBillingDaos(BillingmasterDAO billingmasterDao) {
        Billing bill = new Billing();
        bill.setDemographicNo(101);
        BillingDao billingDao = mock(BillingDao.class);
        when(billingDao.findForUpdate(anyInt())).thenReturn(bill);
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", "101")).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 101)).thenReturn(true);
        registerMock(PlatformTransactionManager.class, transactions);
        registerMock(BillingmasterDAO.class, billingmasterDao);
        registerMock(BillRecipientsDao.class, mock(BillRecipientsDao.class));
        registerMock(BillingHistoryDao.class, mock(BillingHistoryDao.class));
        registerMock(BillingDao.class, billingDao);
        registerMock(BillingNoteDao.class, mock(BillingNoteDao.class));
    }
}
