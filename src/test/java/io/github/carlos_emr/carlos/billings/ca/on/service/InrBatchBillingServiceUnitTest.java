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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingInrDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingInrReportViewModel;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Verdict;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link InrBatchBillingService}, the token, lock, same-day check and transaction
 * shared by both pages that generate INR Batch Billing (#7154 A8). The controllers' own tests cover what
 * each writes per row; here the writer only records what it was asked to bill.
 *
 * @since 2026-12-10
 */
@DisplayName("InrBatchBillingService")
@Tag("unit")
@Tag("billing")
class InrBatchBillingServiceUnitTest extends CarlosUnitTestBase {

    private static final String FINISHED = "finished";

    private final BillingInrDao billingInrDao = mock(BillingInrDao.class);
    private final BillingInrReportViewModelAssembler assembler = mock(BillingInrReportViewModelAssembler.class);
    private final LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
    private final List<List<Integer>> billed = new ArrayList<>();
    private final List<String> normalizedDates = new ArrayList<>();
    private final List<String> finishes = new ArrayList<>();
    private RecordingTransactionManager transactions;
    private InrBatchBillingService service;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUpRequest() {
        transactions = new RecordingTransactionManager();
        service = new InrBatchBillingService(billingInrDao, assembler, transactions);
        request = new MockHttpServletRequest("POST", "/billing/CA/ON/ViewInrOnGenINRbilling");
        response = new MockHttpServletResponse();
        request.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(request.getSession(), Scope.INR_BATCH, null));
        request.setParameter("xml_appointment_date", "2026-04-26");
    }

    private String generate() {
        return service.generate(request, response, loggedInInfo, (rows, date) -> {
            billed.add(rows.stream().map(row -> row.billing().getId()).toList());
            normalizedDates.add(date.toString());
        }, () -> {
            finishes.add(FINISHED);
            return FINISHED;
        });
    }

    @Test
    void shouldPassTheCanonicalDateToTheWriter_whenTheFormDateIsUnpadded() {
        request.setParameter("xml_appointment_date", "2026-5-7");
        select(7);
        lock(7, "N", null);

        assertThat(generate()).isEqualTo(FINISHED);
        assertThat(normalizedDates).containsExactly("2026-05-07");
    }

    @Test
    void shouldRefuseTheBatch_whenTheServiceDateIsNotOnTheCalendar() {
        request.setParameter("xml_appointment_date", "2026-2-30");
        select(7);
        lock(7, "N", null);

        assertThat(generate()).isEqualTo(InrBatchBillingService.REFUSED_RESULT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(billed).isEmpty();
    }

    @Test
    void shouldRefuseEveryRow_whenOneSelectedRowWasRemoved() {
        lock(3, "N", null);
        select(3, 7);

        assertUnavailable();
    }

    @Test
    void shouldRefuseEveryRow_whenOneSelectedRowWasSoftDeleted() {
        lock(3, "N", null);
        lock(7, "D", null);
        select(3, 7);

        assertUnavailable();
    }

    @Test
    void shouldRefuseEveryRow_whenOneSelectedRowHasNoChart() {
        lock(3, "N", null);
        lock(7, "N", null);
        when(billingInrDao.search_inrbilling_dt_billno(7)).thenReturn(List.of());
        select(3, 7);

        assertUnavailable();
    }

    private void assertUnavailable() {
        stubRefusalPage();

        assertThat(generate()).isEqualTo(InrBatchBillingService.REFUSED_RESULT);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(refusalMessage()).contains("7").contains("Nothing was billed.");
        assertThat(billed).isEmpty();
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(tokenVerdict()).isEqualTo(Verdict.PROCEED);
    }

    private void select(int... ids) {
        for (int id : ids) {
            request.setParameter("inrbilling" + id, "on");
        }
    }

    private BillingInr lock(int id, String status, String lastBilled) {
        BillingInr row = new BillingInr();
        row.setId(id);
        row.setStatus(status);
        row.setCreateDateTime(ConversionUtils.fromDateString(lastBilled));
        when(billingInrDao.findForUpdate(id)).thenReturn(row);
        when(billingInrDao.search_inrbilling_dt_billno(id))
                .thenReturn(java.util.Collections.singletonList(new Object[]{row, new Demographic()}));
        return row;
    }

    private BillingInrReportViewModel stubRefusalPage() {
        BillingInrReportViewModel page = BillingInrReportViewModel.builder().build();
        when(assembler.assembleAfterRefusal(same(request), same(loggedInInfo), any())).thenReturn(page);
        return page;
    }

    private String refusalMessage() {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(assembler).assembleAfterRefusal(same(request), same(loggedInInfo), message.capture());
        return message.getValue();
    }

    private Verdict tokenVerdict() {
        return FormSubmissionGuard.attempt(request.getSession(), request.getParameter(FormSubmissionGuard.PARAMETER),
                Scope.INR_BATCH, null, 0).verdict();
    }

    @Test
    void shouldBillTheSelectedRowsOnceInAscendingOrder_whenNoneWasBilledOnTheServiceDate() {
        lock(3, "O", null);
        lock(12, "A", "2026-03-26");
        select(12, 3);
        request.setParameter("inrbilling", "on");
        request.setParameter("inrbillingABC", "on");
        request.setParameter("not_inr_at_all", "x");

        String result = generate();

        assertThat(result).isEqualTo(FINISHED);
        assertThat(billed).containsExactly(List.of(3, 12));
        InOrder order = inOrder(billingInrDao);
        order.verify(billingInrDao).findForUpdate(3);
        order.verify(billingInrDao).findForUpdate(12);
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(tokenVerdict()).isEqualTo(Verdict.ALREADY_SAVED);
    }

    @Test
    void shouldEndAsTheFirstPostDid_whenTheSameRenderingIsPostedAgain() {
        lock(7, "O", null);
        select(7);

        generate();
        String second = generate();

        assertThat(second).isEqualTo(FINISHED);
        assertThat(finishes).hasSize(2);
        assertThat(billed).hasSize(1);
        verify(billingInrDao, times(1)).findForUpdate(7);
        assertThat(transactions.begun).isEqualTo(1);
    }

    @Test
    void shouldRefuseAsStale_whenNoTokenIsPosted() {
        select(7);
        request.removeParameter(FormSubmissionGuard.PARAMETER);

        String result = generate();

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        assertThat(billed).isEmpty();
        assertThat(finishes).isEmpty();
        verifyNoInteractions(billingInrDao, assembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsStale_whenTheTokenIsUnknown() {
        select(7);
        request.setParameter(FormSubmissionGuard.PARAMETER, "not-issued");

        String result = generate();

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.stale");
        assertThat(billed).isEmpty();
        verifyNoInteractions(billingInrDao, assembler);
        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldRefuseAsUnconfirmed_whenTheFirstSubmissionRecordedNoOutcome() {
        select(7);
        try (FormSubmissionGuard.Claim first = FormSubmissionGuard.attempt(request.getSession(),
                request.getParameter(FormSubmissionGuard.PARAMETER), Scope.INR_BATCH, null, 0).claim()) {
            first.storageStarted();
        }

        String result = generate();

        assertThat(result).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        assertThat(request.getAttribute("formSubmissionMessageKey")).isEqualTo("global.formSubmission.unconfirmed");
        assertThat(billed).isEmpty();
        verifyNoInteractions(billingInrDao, assembler);
    }

    @Test
    void shouldRefuseTheWholeBatch_whenOneRowWasBilledOnTheServiceDate() {
        lock(3, "O", null);
        lock(7, "A", "2026-04-26");
        BillingInrReportViewModel page = stubRefusalPage();
        select(3, 7);

        String result = generate();

        assertThat(result).isEqualTo(InrBatchBillingService.REFUSED_RESULT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(request.getAttribute("reportInrModel")).isSameAs(page);
        assertThat(refusalMessage()).isEqualTo("1 of the 2 selected INR rows were already billed on this service"
                + " date. Nothing was billed. Select the rows still to bill and"
                + " generate again.");
        assertThat(billed).isEmpty();
        assertThat(finishes).isEmpty();
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(tokenVerdict()).isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldRefuseTheBatch_whenNoServiceDateIsPosted() {
        stubRefusalPage();
        select(7);
        request.removeParameter("xml_appointment_date");

        String result = generate();

        assertThat(result).isEqualTo(InrBatchBillingService.REFUSED_RESULT);
        assertThat(refusalMessage()).isEqualTo("Enter a service date before generating INR billing. Nothing was billed.");
        verify(billingInrDao, never()).findForUpdate(anyInt());
        assertThat(billed).isEmpty();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    void shouldRollBackAndFreeTheToken_whenTheWriterFails() {
        lock(7, "O", null);
        select(7);

        assertThatThrownBy(() -> service.generate(request, response, loggedInInfo, (ids, date) -> {
            throw new IllegalStateException("synthetic writer failure");
        }, () -> FINISHED)).isInstanceOf(IllegalStateException.class).hasMessage("synthetic writer failure");

        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(tokenVerdict()).isEqualTo(Verdict.PROCEED);
    }

    @Test
    void shouldFinishWithoutWriting_whenNoRowIsSelected() {
        String result = generate();

        assertThat(result).isEqualTo(FINISHED);
        assertThat(billed).isEmpty();
        verifyNoInteractions(billingInrDao, assembler);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldRefuseASelection_whenNoneOfItsRowsCanBeLocked() {
        select(7);

        assertUnavailable();
    }
}
