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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentDetailsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyPaymentsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentDeletionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingPaymentSaveService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.Amounts;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentDetailsViewModel.ItemPayment;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.ItemSummary;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnThirdPartyPaymentsViewModel.PaymentRow;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.FieldNames;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The payments window and the window with one payment, drawn through their controller. */
@Tag("integration")
@Tag("billing")
class BillingOnPaymentsPagesJspIntegrationTest {

    private static final String WINDOW = "/billing/CA/ON/billingON3rdPayments";
    private static final List<ItemSummary> TWO_SERVICES = List.of(
            new ItemSummary(11, "A001A", "40.00", "$0.00", "$40.00", false),
            new ItemSummary(12, "B002B", "0.00", "$0.00", "$0.00", true));

    private static final BillingOnThirdPartyPaymentsViewModelAssembler payments =
            mock(BillingOnThirdPartyPaymentsViewModelAssembler.class);
    private static final BillingOnThirdPartyPaymentDetailsViewModelAssembler details =
            mock(BillingOnThirdPartyPaymentDetailsViewModelAssembler.class);
    private static final BillingPaymentDeletionService deletion = mock(BillingPaymentDeletionService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/billing/CA/ON/billingON3rdPayments.jsp",
                        "/WEB-INF/jsp/billing/CA/ON/billingON3rdViewPayment.jsp")
                .controller(BillingOnPaymentsController.class, () -> new BillingOnPaymentsController(payments, details,
                        mock(BillingPaymentSaveService.class), deletion,
                        new RecordingTransactionManager()))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldSendOneRowForEachService_withTheTokenOfTheWindow() throws Exception {
        store(TWO_SERVICES, List.of(), List.of(type(1, "FAKE cash"), type(3, "FAKE cheque")), false);

        Document window = page(server.open(WINDOW).parameter("billingNo", "42"));
        Element form = window.selectFirst("#editPayment");

        assertThat(FieldNames.missingOn(window)).isEmpty();
        assertThat(form.select("select[name=sel]").eachAttr("aria-label"))
                .containsExactly("Type of entry for A001A", "Type of entry for B002B");
        assertThat(form.select("[name=payment]").eachAttr("aria-label")).containsExactly("Amount for A001A", "Amount for B002B");
        assertThat(form.attr("action")).isEqualTo("/carlos" + WINDOW + "Save");
        assertThat(form.select("input[name=billingNo]").val()).isEqualTo("42");
        assertThat(form.select("input[name=carlosFormSubmission]").val()).isNotEmpty();
        assertThat(form.select("[name=itemId]").eachAttr("value")).containsExactly("11", "12");
        assertThat(form.select("select[name=sel]").eachAttr("id")).containsExactly("sel0", "sel1");
        assertThat(form.select("[name=payment]").eachAttr("id")).containsExactly("payment0", "payment1");
        assertThat(form.select("[name=discount]").eachAttr("id")).containsExactly("discount0", "discount1");
        assertThat(form.select("[name=paymentType]").eachAttr("value")).containsExactly("1", "3");
        assertThat(form.select("[name=paymentType][checked]").val()).isEqualTo("1");
        assertThat(form.text()).containsOnlyOnce("Amount unreadable");
    }

    @Test
    void shouldOfferNoPayment_whenTheClinicHasNoPaymentType() throws Exception {
        store(TWO_SERVICES, List.of(), List.of(), false);

        Document window = page(server.open(WINDOW).parameter("billingNo", "42"));

        assertThat(window.select("form")).isEmpty();
        assertThat(window.text()).contains("PAYMENTS LIST").doesNotContain("cannot be confirmed");
    }

    @Test
    void shouldListThePaymentsWithTheReason_whenADeletionIsRefused() throws Exception {
        store(TWO_SERVICES, List.of(new PaymentRow(9, "0.00", "FAKE <cash>", "2026-04-29", "0.00", "0.00", "0.00", "$40.00")),
                List.of(), true);
        when(deletion.deletePayment(9)).thenThrow(new BillingValidationException("FAKE <reason>"));

        Document window = page(server.open(WINDOW + "Delete").post().parameter("id", "9").parameter("billingNo", "42"));

        assertThat(window.select(".errorMessage").text()).isEqualTo("FAKE <reason>");
        assertThat(window.text()).contains("FAKE <cash>", "$40.00")
                .contains("Some payments show no amount, because their amounts cannot be confirmed from the stored records.");
        assertThat(window.select("a:containsOwn(view)").attr("href"))
                .isEqualTo("/carlos/billing/CA/ON/billingON3rdPaymentsView?billPaymentId=9");
        assertThat(window.select("a:containsOwn(view)").attr("data-on-click")).isEqualTo("open-window");
        assertThat(window.select("a:containsOwn(view)").attr("data-window")).isEqualTo("viewPayment");
        assertThat(window.select("a:containsOwn(view)").attr("data-window-size")).isEqualTo("500x500");
    }

    @Test
    void shouldShowOnePayment_dividedAmongTheServices() throws Exception {
        when(details.assemble(9)).thenReturn(Optional.of(new BillingOnThirdPartyPaymentDetailsViewModel("2026-04-29",
                "FAKE cheque", new Amounts("15.00", "1.00", "2.00", "3.00"),
                List.of(new ItemPayment("FAKE-<Patient>", 42, "A001A", new Amounts("14.00", "0.50", "0.25", "0.75"))))));

        Document window = page(server.open(WINDOW + "View").parameter("billPaymentId", "9"));

        assertThat(window.select("tr[align=center] td").eachText())
                .containsExactly("FAKE-<Patient>", "42", "A001A", "14.00", "0.50", "0.25", "0.75");
        assertThat(window.select("tr[align=right] th[scope=row]").eachText()).containsExactly("Date:", "Payment type:",
                "Payment:", "Discount:", "Refund Credit / Overpayment:", "Refund / Write off:");
        assertThat(window.select("tr[align=right] td:last-child").eachText())
                .containsExactly("2026-04-29", "FAKE cheque", "15.00", "1.00", "2.00", "3.00");
    }

    private static void store(List<ItemSummary> items, List<PaymentRow> recorded, List<BillingPaymentType> types,
                              boolean amountsUnconfirmed) {
        when(payments.assemble(42)).thenReturn(Optional.of(new BillingOnThirdPartyPaymentsViewModel("2026-04-29", 42,
                items, recorded, types, "$40.00", "$40.00", amountsUnconfirmed)));
    }

    private static BillingPaymentType type(int id, String name) {
        BillingPaymentType type = new BillingPaymentType();
        type.setId(id);
        type.setPaymentType(name);
        return type;
    }

    private static Document page(JspRenderServer.Request request) throws Exception {
        return request.render(attributes -> { }).assertOk().document();
    }
}
