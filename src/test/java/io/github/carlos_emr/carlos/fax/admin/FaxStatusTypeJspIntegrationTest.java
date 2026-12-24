/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.fax.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.FaxClientLog;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders the Manage Faxes result list and reads its type column, which also titles the preview. */
@DisplayName("Manage Faxes type column")
@Tag("integration")
@Tag("fax")
class FaxStatusTypeJspIntegrationTest {
    private static final String LIST = "/WEB-INF/jsp/admin/faxStatusResults.jspf";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(LIST).grantRole("admin", "x")
                .bean(ProviderDataDao.class, mock(ProviderDataDao.class))
                .bean(DemographicDao.class, mock(DemographicDao.class))
                .bean(FaxConfigDao.class, mock(FaxConfigDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "DOCUMENT,      FAKE-scan.pdf,                 DOCUMENT",
            "DOCUMENT,      FAKE-Consult-letter.pdf,       DOCUMENT",
            "DOCUMENT,      FAKE-prescription-history.pdf, DOCUMENT",
            "FORM,          FAKE-form.pdf,                 FORM",
            "EFORM,         FAKE-Consult-eform.pdf,        EFORM",
            "RX,            FAKE-scan.pdf,                 PRESCRIPTION",
            "CONSULTATION,  FAKE-scan.pdf,                 CONSULT",
            "FAKE_NEW_TYPE, FAKE-scan.pdf,                 FAX"})
    void shouldShowTheLoggedType_forOutgoingFax(String loggedType, String fileName, String shown) throws Exception {
        assertThat(type(outgoing(fileName), log(loggedType))).isEqualTo(shown);
    }

    @ParameterizedTest
    @CsvSource({
            "FAKE-scan.pdf,             EFORM",
            "FAKE-Consult-letter.pdf,   CONSULT",
            "FAKE-prescription.pdf,     PRESCRIPTION"})
    void shouldGuessFromTheFileName_withoutLoggedType(String fileName, String shown) throws Exception {
        assertThat(type(outgoing(fileName))).isEqualTo(shown);
        assertThat(type(outgoing(fileName), log(null))).isEqualTo(shown);
    }

    @Test
    void shouldShowReceivedFax_forIncomingFax() throws Exception {
        FaxJob received = outgoing("FAKE-Consult.pdf");
        received.setDirection(FaxJob.Direction.IN);
        received.setStatus(FaxJob.STATUS.RECEIVED);

        assertThat(type(received)).isEqualTo("RECEIVED FAX");
    }

    private static String type(FaxJob fax, FaxClientLog... logs) throws Exception {
        return server.render(LIST, request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("faxes", List.of(fax));
            request.setAttribute("faxClientLogs", List.of(logs));
        }).assertOk().document().getElementById("faxType_7001").text();
    }

    private static FaxJob outgoing(String fileName) {
        FaxJob fax = new FaxJob();
        fax.setId(7001);
        fax.setDirection(FaxJob.Direction.OUT);
        fax.setStatus(FaxJob.STATUS.WAITING);
        fax.setFile_name(fileName);
        fax.setStamp(new Date());
        return fax;
    }

    private static FaxClientLog log(String transactionType) {
        FaxClientLog log = new FaxClientLog();
        log.setFaxId(7001);
        log.setTransactionType(transactionType);
        return log;
    }
}
