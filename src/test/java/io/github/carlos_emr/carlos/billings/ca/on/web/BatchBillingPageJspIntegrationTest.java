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

import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BatchBillingViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingEntryPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.BatchRefusedException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BatchBillingSubmissionService.Reason;
import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.support.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** The batch billing page, drawn through its controller. */
@Tag("integration")
@Tag("billing")
class BatchBillingPageJspIntegrationTest {

    private static final String PAGE = "/billing/CA/ON/BatchBill";
    private static final String FIRST = "A007A;250;41;999998";
    private static final String SECOND = "<A007A>;250;42;999998";

    private static final BatchBillingDAO entries = mock(BatchBillingDAO.class);
    private static final BatchBillingSubmissionService submission = mock(BatchBillingSubmissionService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_billing"), any(), any())).thenReturn(true);
        BatchBillingViewModelAssembler assembler = new BatchBillingViewModelAssembler(entries, mock(ProviderDao.class),
                mock(ClinicLocationDao.class), mock(DemographicDao.class));
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/billing/CA/ON/batchBilling.jsp", "/WEB-INF/jsp/billing/CA/ON/batcherror.jsp")
                .controller(BatchBillingController.class, () -> new BatchBillingController(assembler, submission,
                        mock(BatchBillingRemovalService.class), mock(BatchBillingEntryPersister.class)))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        reset(entries, submission);
        when(entries.findAll()).thenReturn(List.of(entry("A007A", 41), entry("<A007A>", 42)));
    }

    @Test
    void shouldSendTheTickedRows_toTheAddressOfTheButton() throws Exception {
        FormElement form = (FormElement) page(server.open(PAGE).parameter("provider_no", "all").parameter("service_code", "all"))
                .selectFirst("form[name=serviceform]");
        // The form begins in one part of the page and ends in another: what it sends does not all lie inside its element.
        Elements sent = form.elements();

        assertThat(form.attr("action")).isEqualTo("/carlos" + PAGE + "Generate");
        assertThat(sent.select("input[type=submit]").eachAttr("formaction")).containsExactly("/carlos" + PAGE + "Remove");
        assertThat(sent.select("input[type=submit]").eachAttr("value")).hasSize(2).doesNotContain("");
        assertThat(sent.select("input[type=submit][formaction]").attr("data-on-click"))
                .isEqualTo("billing.batch.confirmRemove");
        assertThat(sent.select("input[type=submit][formaction]").attr("data-confirm-message")).isNotBlank();
        assertThat(sent.select("[name=bill]").eachAttr("value")).containsExactly(FIRST, SECOND);
        assertThat(sent.select("[name=providers], [name=service_code], [name=clinic_view], [name=BillDate]"))
                .as("what the form sends beside the rows").hasSize(4);
        assertThat(sent.select("[name=method]")).isEmpty();
    }

    /** What the handler does is checked by scripts/enter-key-sends-no-claims.test.js. */
    @Test
    void shouldCatchTheEnterKeyInEveryField_beforeItPressesGenerate() throws Exception {
        Document page = page(server.open(PAGE).parameter("provider_no", "all").parameter("service_code", "all"));

        assertThat(page.select("[type=checkbox], [name=BillDate]")).hasSize(4)
                .allMatch(field -> field.closest("[data-on-keydown=billing.batch.blockEnter]") != null);
        assertThat(page.select("script[src*=/js/billing/CA/ON/batchBilling.js]")).hasSize(1);
        assertThat(FieldNames.missingOn(page)).isEmpty();
    }

    @Test
    void shouldSayWhyAndMarkTheRow_whenTheBatchIsRefused() throws Exception {
        doThrow(new BatchRefusedException(Reason.ALREADY_BILLED, List.of(2), 2, null))
                .when(submission).submitAll(any(), any(), any(), any());

        Document page = page(server.open(PAGE + "Generate").post().parameter("providers", "all")
                .parameter("service_code", "all").parameter("BillDate", "2026-04-27")
                .parameter("bill", FIRST).parameter("bill", SECOND));

        assertThat(page.select("#batchBillingRefusal").text())
                .contains("Nothing in this batch was billed.", "1 of the 2 selected rows already have a bill");
        assertThat(page.select("[name=bill][checked]").eachAttr("value")).containsExactly(FIRST);
        assertThat(page.select("[name=bill][data-refused]").eachAttr("value")).containsExactly(SECOND);
        assertThat(page.select(".batch-billing-refused").text()).isEqualTo("Already billed on this date");
        assertThat(page.select("[name=BillDate]").val()).isEqualTo("2026-04-27");
    }

    /** It stood on a page that called itself "Batch Saved" and closed after five seconds. */
    @Test
    void shouldLeaveTheReasonOnTheScreen_whenTheListCannotBeShown() throws Exception {
        doThrow(new IllegalStateException("FAKE outage")).when(submission).submitAll(any(), any(), any(), any());
        when(entries.findAll()).thenThrow(new IllegalStateException("FAKE outage"));

        Document page = page(server.open(PAGE + "Generate").post().parameter("providers", "all")
                .parameter("service_code", "all").parameter("BillDate", "2026-04-27").parameter("bill", FIRST));

        assertThat(page.select("[role=alert]").text()).startsWith("The batch was not confirmed as billed.");
        assertThat(page.title()).isEqualTo("Batch Billing");
        assertThat(page.select("[onload], script")).isEmpty();
    }

    @Test
    void shouldAskForAProvider_whenTheMenuOpensThePage() throws Exception {
        Document page = page(server.open(PAGE).parameter("service_code", "all"));

        assertThat(page.text()).contains("Nothing to report");
        assertThat(page.select("input[type=submit], [name=BillDate], #batchBillingRefusal")).isEmpty();
    }

    private static Document page(JspRenderServer.Request request) throws Exception {
        return request.render(attributes -> { }).assertOk().document();
    }

    private static BatchBilling entry(String serviceCode, int demographicNo) {
        BatchBilling entry = new BatchBilling();
        entry.setServiceCode(serviceCode);
        entry.setDxcode("250");
        entry.setDemographicNo(demographicNo);
        entry.setBillingProviderNo("999998");
        return entry;
    }
}
