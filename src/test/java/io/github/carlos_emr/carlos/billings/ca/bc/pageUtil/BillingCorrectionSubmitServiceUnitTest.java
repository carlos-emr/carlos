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

import java.util.Date;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingItemBean;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * A BC billing correction is applied only over the invoice it was started from (issue #7114).
 *
 * @since 2026-12-09
 */
@Tag("unit")
@Tag("billing")
@DisplayName("BC billing correction submit service")
class BillingCorrectionSubmitServiceUnitTest {

    private static final int BILLING_NO = 4242;

    private final BillingDetailDao billingDetailDao = mock(BillingDetailDao.class);
    private final RecycleBinDao recycleBinDao = mock(RecycleBinDao.class);
    private final BillingDao billingDao = mock(BillingDao.class);
    private final BillingCorrectionSubmitService service =
            new BillingCorrectionSubmitService(billingDetailDao, recycleBinDao, billingDao);

    private Billing invoice;

    @BeforeEach
    void setUp() {
        invoice = new Billing();
        invoice.setStatus("O");
        invoice.setTotal("3500");
        invoice.setContent("<xml_billing_no>4242</xml_billing_no>");
        when(billingDao.findForUpdate(BILLING_NO)).thenReturn(invoice);
        when(billingDao.find(BILLING_NO)).thenReturn(invoice);
    }

    @Test
    void shouldUsePrivateFees_onlyForAStoredPrivateInvoice() {
        assertThat(service.isPrivateBill(9999)).isFalse();
        invoice.setBillingtype("MSP");
        assertThat(service.isPrivateBill(BILLING_NO)).isFalse();
        invoice.setBillingtype("Pri");
        assertThat(service.isPrivateBill(BILLING_NO)).isTrue();
    }

    @Test
    void shouldRefuseAndWriteNothing_whenAnotherCorrectionReplacedTheDetailRows() {
        String startedFrom = BillingCorrectionSubmitService.rowState(invoice, List.of(detail(1, "O")));
        // A correction from another window was submitted first: same header, new detail rows.
        when(billingDetailDao.findAllIncludingDeletedByBillingNo(BILLING_NO))
                .thenReturn(List.of(detail(1, "D"), detail(2, "O")));

        assertThatThrownBy(() -> service.submit("999998", correction(), lines(), startedFrom, null))
                .isInstanceOf(BillingCorrectionSubmitService.StaleCorrectionException.class)
                .hasMessageNotContaining(Integer.toString(BILLING_NO));

        verify(recycleBinDao, never()).persist(any(RecycleBin.class));
        verify(billingDetailDao, never()).merge(any(BillingDetail.class));
        verify(billingDetailDao, never()).persist(any(BillingDetail.class));
        verify(billingDao, never()).merge(any(Billing.class));
    }

    @Test
    void shouldRefuse_whenNoStartingStateWasRecorded() {
        when(billingDetailDao.findAllIncludingDeletedByBillingNo(BILLING_NO)).thenReturn(List.of(detail(1, "O")));

        assertThatThrownBy(() -> service.submit("999998", correction(), lines(), null, null))
                .isInstanceOf(BillingCorrectionSubmitService.StaleCorrectionException.class);
        verify(billingDao, never()).merge(any(Billing.class));
    }

    @Test
    void shouldApplyTheCorrection_whenTheInvoiceIsUnchanged() {
        List<BillingDetail> stored = List.of(detail(1, "O"));
        when(billingDetailDao.findAllIncludingDeletedByBillingNo(BILLING_NO)).thenReturn(stored);
        String startedFrom = service.rowState(BILLING_NO);

        service.submit("999998", correction(), lines(), startedFrom, null);

        verify(recycleBinDao).persist(any(RecycleBin.class));
        verify(billingDetailDao).merge(stored.get(0));
        assertThat(stored.get(0).getStatus()).isEqualTo("D");
        verify(billingDao).merge(invoice);
        verify(billingDetailDao, times(1)).persist(any(BillingDetail.class));
        assertThat(invoice.getTotal()).isEqualTo("4100");
    }

    @Test
    void shouldStartTheSubmissionClaim_beforeReadingTheInvoice() {
        when(billingDetailDao.findAllIncludingDeletedByBillingNo(BILLING_NO)).thenReturn(List.of(detail(1, "O")));
        FormSubmissionGuard.Claim claim = mock(FormSubmissionGuard.Claim.class);

        assertThatThrownBy(() -> service.submit("999998", correction(), lines(), "not-the-state", claim))
                .isInstanceOf(BillingCorrectionSubmitService.StaleCorrectionException.class);

        // So the refusal's rollback frees the review page's token instead of spending it.
        InOrder order = inOrder(claim, billingDao);
        order.verify(claim).storageStarted();
        order.verify(billingDao).findForUpdate(BILLING_NO);
    }

    @Test
    void shouldChangeTheRowState_whenACorrectionReplacedTheDetailRowsOnTheSameDay() {
        String before = BillingCorrectionSubmitService.rowState(invoice, List.of(detail(1, "O")));

        assertThat(BillingCorrectionSubmitService.rowState(invoice, List.of(detail(1, "O")))).isEqualTo(before);
        assertThat(BillingCorrectionSubmitService.rowState(invoice, List.of(detail(1, "D"), detail(2, "O"))))
                .isNotEqualTo(before);
        invoice.setTotal("3600");
        assertThat(BillingCorrectionSubmitService.rowState(invoice, List.of(detail(1, "O")))).isNotEqualTo(before);
        assertThat(before).matches("[0-9a-f]{64}");
    }

    static Stream<Arguments> inPlaceDetailEdits() {
        return Stream.of(
                Arguments.of("service code", (Consumer<BillingDetail>) d -> d.setServiceCode("FAKE02")),
                Arguments.of("description", (Consumer<BillingDetail>) d -> d.setServiceDesc("Other synthetic service")),
                Arguments.of("amount", (Consumer<BillingDetail>) d -> d.setBillingAmount("3600")),
                Arguments.of("diagnostic code", (Consumer<BillingDetail>) d -> d.setDiagnosticCode("001")),
                Arguments.of("service date", (Consumer<BillingDetail>) d -> d.setAppointmentDate(new Date(86_400_000L))),
                Arguments.of("units", (Consumer<BillingDetail>) d -> d.setBillingUnit("2")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("inPlaceDetailEdits")
    void shouldRefuseAndWriteNothing_whenADetailRowWasEditedInPlace(String field, Consumer<BillingDetail> edit) {
        BillingDetail stored = fullDetail();
        String startedFrom = BillingCorrectionSubmitService.rowState(invoice, List.of(stored));
        // Same row, same id and status: only the field changed after the correction was started.
        BillingDetail edited = fullDetail();
        edit.accept(edited);
        when(billingDetailDao.findAllIncludingDeletedByBillingNo(BILLING_NO)).thenReturn(List.of(edited));

        assertThat(BillingCorrectionSubmitService.rowState(invoice, List.of(edited))).isNotEqualTo(startedFrom);
        assertThatThrownBy(() -> service.submit("999998", correction(), lines(), startedFrom, null))
                .isInstanceOf(BillingCorrectionSubmitService.StaleCorrectionException.class);
        verify(recycleBinDao, never()).persist(any(RecycleBin.class));
        verify(billingDetailDao, never()).merge(any(BillingDetail.class));
        verify(billingDetailDao, never()).persist(any(BillingDetail.class));
        verify(billingDao, never()).merge(any(Billing.class));
    }

    @Test
    void shouldHaveNoRowState_whenTheInvoiceDoesNotExist() {
        assertThat(service.rowState(BILLING_NO + 1)).isNull();
    }

    private static BillingDetail detail(int id, String status) {
        BillingDetail detail = new BillingDetail();
        detail.setId(id);
        detail.setStatus(status);
        return detail;
    }

    private static BillingDetail fullDetail() {
        BillingDetail detail = detail(1, "O");
        detail.setBillingNo(BILLING_NO);
        detail.setServiceCode("FAKE01");
        detail.setServiceDesc("Synthetic service");
        detail.setBillingAmount("3500");
        detail.setDiagnosticCode("000");
        detail.setAppointmentDate(new Date(0L));
        detail.setBillingUnit("1");
        return detail;
    }

    private static BillingDataBean correction() {
        BillingDataBean data = new BillingDataBean();
        data.setBilling_no(Integer.toString(BILLING_NO));
        data.setContent("<xml_billing_no>4242</xml_billing_no><corrected/>");
        data.setTotal("4100");
        data.setStatus("O");
        data.setVisitdate("2026-12-01");
        data.setBilling_date("2026-12-01");
        return data;
    }

    private static BillingBean lines() {
        BillingBean billing = new BillingBean();
        BillingItemBean item = new BillingItemBean();
        item.setService_code("FAKE01");
        item.setDesc("Synthetic service");
        item.setService_value("4100");
        item.setDiag_code("000");
        item.setQuantity("1");
        billing.addBillingItem(item);
        return billing;
    }
}
