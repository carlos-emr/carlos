/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Link;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Message;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("lab")
@DisplayName("The window with one PathNet report")
class PathNetReportJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/lab/CA/BC/report.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static Hl7PidDao reports;
    private static Hl7ObrDao orders;
    private static ProviderDao providers;

    @BeforeAll
    static void start() throws Exception {
        Hl7Message message = new Hl7Message();
        message.setNotes("FAKE note");
        reports = mock(Hl7PidDao.class);
        orders = mock(Hl7ObrDao.class);
        providers = mock(ProviderDao.class);
        when(reports.findDocNotes(16)).thenReturn(List.<Object[]>of(new Object[]{null, message}));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "x")
                .bean(Hl7PidDao.class, reports).bean(Hl7ObrDao.class, orders).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document show(String status, Provider signer) throws Exception {
        Hl7Link link = new Hl7Link();
        link.setId(16);
        link.setStatus(status);
        link.setProviderNo(signer == null ? null : signer.getProviderNo());
        link.setSignedOn(Timestamp.valueOf("2026-03-04 05:06:07"));
        if (signer != null) {
            when(providers.getProvider(signer.getProviderNo())).thenReturn(signer);
        }
        PathNetReportViewModel model = new PathNetReportViewModelAssembler(reports, orders, providers).assemble(link);
        return server.render(PAGE, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("page", model);
        }).assertOk().document();
    }

    @Test
    void shouldOfferSigningAndNotes_beforeAnybodyHasSigned() throws Exception {
        Document page = show("N", null);

        Element sign = page.selectFirst("form[action=/carlos/lab/CA/BC/SignPathnetReport]");
        assertThat(sign.select("input[name=pid]").val()).isEqualTo("16");
        assertThat(sign.selectFirst("input[type=checkbox]").hasAttr("disabled")).isFalse();
        Element notes = page.selectFirst("form[action=/carlos/lab/CA/BC/SavePathnetReportNotes]");
        assertThat(notes.select("input[name=pid]").val()).isEqualTo("16");
        assertThat(notes.select("textarea[name=notes]").val()).isEqualTo("FAKE note");
    }

    @Test
    void shouldTellWhoSigned_andWhen() throws Exception {
        Document page = show("S", new Provider("4", "FAKE", "doctor", "F", "", "Signer"));

        assertThat(page.body().text()).contains("Signed Off By: FAKE, Signer on 2026-03-04 05:06:07");
        assertThat(page.selectFirst("input[type=checkbox]").hasAttr("disabled")).isTrue();
    }
}
