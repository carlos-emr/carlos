/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ResourceBundle;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("integration")
@Tag("form")
class BpmhSavedHistoryJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp";
    private static final String NOTE = "Synthetic historical medication note";
    private static JspRenderServer server;

    @BeforeAll
    static void startServer(@TempDir Path directory) throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE)
                .bean(SecObjPrivilegeDao.class, JspRenderServer.privilegeDaoGranting("doctor", "r"))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA", "es", "pl", "pt-BR"})
    void shouldShowOnlyTheLocalizedNotice_whenTheSavedHistoryRequiresReview(String language) throws Exception {
        var page = server.request(PAGE).header("Accept-Language", language).render(request -> {
            openSavedForm(request);
            request.setAttribute("bpmhUnreadableHistory", true);
        }).assertOk();
        String notice = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language))
                .getString("colcamex.formBPMH.review.unreadableHistory");
        assertThat(page.document().select("[role=alert]").eachText()).containsExactly(notice);
        assertThat(page.document().select("form, button, textarea")).isEmpty();
        assertThat(page.body()).doesNotContain(NOTE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr-CA", "es", "pl", "pt-BR"})
    void shouldShowOnlyTheRetryNotice_whenTheSavedSnapshotIsTemporarilyUnavailable(String language) throws Exception {
        var page = server.request(PAGE).header("Accept-Language", language).render(request -> {
            openSavedForm(request);
            request.setAttribute("bpmhHistoryBusy", true);
            request.setAttribute("bpmhHistoryUnavailable", true);
        }).assertOk();
        String notice = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language))
                .getString("colcamex.formBPMH.history.busy");
        assertThat(page.document().select("[role=alert]").eachText()).containsExactly(notice);
        assertThat(page.document().select("form, button, textarea")).isEmpty();
        assertThat(page.body()).doesNotContain(NOTE);
    }

    @Test
    void shouldKeepTextAndReviewedIdentifiersAligned_whenRenderingChartAndReportedMedications() throws Exception {
        var html = server.render(PAGE, request -> {
            openSavedForm(request);
            var draft = (BpmhForm2Bean) request.getAttribute("bpmh");
            draft.setFormId("0");
            var chart = new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug();
            chart.setId("42");
            chart.setReviewedVersion("original-version");
            chart.setWhat("Chart product");
            var reported = new io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug();
            reported.setReportedMedication("Patient-reported product");
            draft.setDrugs(java.util.List.of(chart, reported));
        }).assertOk().document();
        var rows = html.select("#bpmhMedicationRows tr");
        assertThat(rows).hasSize(2);
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            for (String field : java.util.List.of("bpmhMedicationId", "bpmhReviewedVersion", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction")) {
                assertThat(row.select("[name=" + field + "]")).hasSize(1);
            }
            assertThat(row.selectFirst("[name=bpmhMedicationId]").val()).isEqualTo(i == 0 ? "42" : "");
            assertThat(row.selectFirst("[name=bpmhReviewedVersion]").val()).isEqualTo(i == 0 ? "original-version" : "");
        }
        assertThat(rows.get(0).selectFirst("[name=bpmhReportedMedication]").val()).isEmpty();
        assertThat(rows.get(1).selectFirst("[name=bpmhReportedMedication]").val()).isEqualTo("Patient-reported product");
    }

    @Test
    void shouldOfferPrintingAndShowTheOriginalNote_whenTheSavedHistoryIsReadable() throws Exception {
        var html = server.render(PAGE, BpmhSavedHistoryJspIntegrationTest::openSavedForm).assertOk().document();
        assertThat(html.select("form button[name=method][value=print]")).hasSize(1);
        assertThat(html.select("form button[name=method][value=save]")).isEmpty();
        assertThat(html.select("#note").text()).contains(NOTE);
    }

    private static void openSavedForm(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        var provider = new Provider();
        provider.setProviderNo("999998");
        var history = new BpmhForm2Bean();
        history.setFormId("42");
        history.setDemographicNo("1001");
        history.setProvider(provider);
        history.setNote(NOTE);
        history.setAllergiesString("Synthetic reviewed allergy");
        request.setAttribute("bpmh", history);
    }
}
