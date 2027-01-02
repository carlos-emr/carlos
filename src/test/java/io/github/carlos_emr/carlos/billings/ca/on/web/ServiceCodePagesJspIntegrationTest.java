/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnEditPrivateCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.AddEditServiceCodeViewModel.CssStyleEntry;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnEditPrivateCodeViewModel.PrivateCodeOption;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The administration pages of the OHIP service codes and of the private codes, drawn through their controllers. */
@Tag("integration")
@Tag("billing")
class ServiceCodePagesJspIntegrationTest {

    private static final String BILLING = "/carlos/billing/CA/ON/";

    private static final AddEditServiceCodeViewModelAssembler ohip = mock(AddEditServiceCodeViewModelAssembler.class);
    private static final BillingOnEditPrivateCodeViewModelAssembler clinic =
            mock(BillingOnEditPrivateCodeViewModelAssembler.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.billing"), any(), any())).thenReturn(true);
        ServiceCodePersister serviceCodes = mock(ServiceCodePersister.class);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/billing/CA/ON/addEditServiceCode.jsp",
                        "/WEB-INF/jsp/billing/CA/ON/billingONEditPrivateCode.jsp")
                .controller(ServiceCodeController.class, () -> new ServiceCodeController(ohip, serviceCodes))
                .controller(PrivateServiceCodeController.class, () -> new PrivateServiceCodeController(clinic, serviceCodes))
                .grantRole("admin", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldOfferTheEntriesOfTheCode_andChangeTheChosenOne() throws Exception {
        Properties values = new Properties();
        values.putAll(Map.of("service_code", "A001A", "billingservice_no", "1", "description", "FAKE <visit>",
                "displaystyle", "3", "sliFlag", "true", "min", "5"));
        when(ohip.search("A001A")).thenReturn(new AddEditServiceCodeViewModel("info", "FAKE message", "A001A", values,
                Map.of("1", "2025-01-01"), List.of(new CssStyleEntry("3", "warning", "color:red;"))));

        Document page = page(server.open("/billing/CA/ON/AddEditServiceCodeSearch").post().parameter("service_code", "A001A"));

        Element form = page.selectFirst("form[name=baseurl]");
        assertThat(form.attr("action")).isEqualTo(BILLING + "AddEditServiceCodeSearch");
        assertThat(form.selectFirst("button").hasAttr("formaction")).as("the Enter key searches").isFalse();
        assertThat(form.select("input[name=searchedCode]").val()).isEqualTo("A001A");
        assertThat(form.select("select[name=billingservice_no] option[selected]").val()).isEqualTo("1");
        assertThat(form.select("#showEntry").attr("formaction")).isEqualTo(BILLING + "AddEditServiceCodeEntry");
        assertThat(form.select("button[data-on-click='billing.serviceCode.save']").eachAttr("formaction"))
                .containsExactly(BILLING + "AddEditServiceCodeSave", BILLING + "AddEditServiceCodeAdd");
        assertThat(page.select("script[src*=/js/billing/CA/ON/addEditServiceCode.js]")).hasSize(1);
        assertThat(form.select("textarea[name=description]").text()).isEqualTo("FAKE <visit>");
        assertThat(form.select("select[name=servicecode_style] option[selected]").val()).isEqualTo("3,color:red;");
        assertThat(form.select("input[name=sliFlag]").hasAttr("checked")).isTrue();
        assertThat(form.select("input[name=min]").val()).isEqualTo("5");
        assertThat(FieldNames.of(page, "[name=billingservice_no], [name=sliFlag]"))
                .containsExactly("Edit Entry", "Requires SLI Code");
    }

    @Test
    void shouldAddTheFirstEntry_ofANewCode() throws Exception {
        when(ohip.search("A002A")).thenReturn(
                new AddEditServiceCodeViewModel("success", "FAKE message", "A002A", new Properties(), Map.of(), List.of()));

        Document page = page(server.open("/billing/CA/ON/AddEditServiceCodeSearch").post().parameter("service_code", "A002A"));

        assertThat(page.select("select[name=billingservice_no]")).isEmpty();
        assertThat(page.select("button[data-on-click='billing.serviceCode.save']").eachAttr("formaction"))
                .containsExactly(BILLING + "AddEditServiceCodeAdd");
    }

    @ParameterizedTest
    @CsvSource({"true,BillingONPrivateCodeAdd", "false,BillingONPrivateCodeSave"})
    void shouldAddOrChangeThePrivateCode_afterTheSearch(boolean newCode, String saveAddress) throws Exception {
        when(clinic.search("X1")).thenReturn(privateCode(newCode, Map.of("service_code", "X1", "description", "FAKE \"note\"",
                "value", "10.00", "billingservice_date", "2026-01-15", "gstFlag", "1")));

        Document page = page(server.open("/billing/CA/ON/BillingONPrivateCodeSearch").post().parameter("service_code", "X1"));

        assertThat(page.select("form").eachAttr("action")).containsOnly(BILLING + "BillingONPrivateCodeSearch");
        Element form = page.selectFirst("form[name=baseurl]");
        assertThat(form.selectFirst("button, input[type=submit]").hasAttr("formaction")).as("the Enter key searches").isFalse();
        assertThat(form.select("[formaction]").eachAttr("formaction"))
                .containsExactly(BILLING + "BillingONPrivateCodeDelete", BILLING + saveAddress);
        assertThat(form.select("input[name=searchedCode]").val()).isEqualTo("X1");
        assertThat(form.select("input[name=description]").val()).isEqualTo("FAKE \"note\"");
        assertThat(form.select("input[name=billingservice_date]").val()).isEqualTo("2026-01-15");
        assertThat(page.select("select[name=service_code] option").eachAttr("value")).containsExactly("", "X1");
    }

    @ParameterizedTest
    @CsvSource({"1,true", "0,false"})
    void shouldShowAndSendTheStoredGst_whenItIsNotTouched(String gstFlag, boolean checked) throws Exception {
        when(clinic.search("X1")).thenReturn(privateCode(false, Map.of("service_code", "X1", "gstFlag", gstFlag)));

        Document page = page(server.open("/billing/CA/ON/BillingONPrivateCodeSearch").post().parameter("service_code", "X1"));

        assertThat(page.select("#gstCheck").hasAttr("checked")).isEqualTo(checked);
        assertThat(page.select("input[name=gstFlag]").val()).isEqualTo(gstFlag);
    }

    private static BillingOnEditPrivateCodeViewModel privateCode(boolean newCode, Map<String, String> values) {
        return new BillingOnEditPrivateCodeViewModel("info", "FAKE message", "X1", newCode, values,
                List.of(new PrivateCodeOption("X1", "X1| FAKE note")));
    }

    private static Document page(JspRenderServer.Request request) throws Exception {
        return request.render(attributes -> { }).assertOk().document();
    }
}
