/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.bc.PathNet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Msh;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obr;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Obx;
import io.github.carlos_emr.carlos.billing.CA.BC.model.Hl7Pid;
import io.github.carlos_emr.carlos.commn.dao.ConsultDocsDao;
import io.github.carlos_emr.carlos.commn.dao.ConsultResponseDocDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDocsDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the PathNet lab page, lab/CA/BC/labDisplay.jsp: it shows the lab it was asked for, and it
 * offers Acknowledge only for a report it can show, and its version links stay on this page.
 */
@Tag("integration")
@Tag("lab")
class PathnetLabDisplayJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/lab/CA/BC/labDisplay.jsp";
    private static final int EARLIER_VERSION = 45;
    private static final int LAB = 46;
    private static final int FAILING_LAB = 47;
    private static final int LAB_WITHOUT_PATIENT = 48;
    private static final String ACKNOWLEDGE = "input[type=submit][value=Acknowledge]";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Hl7PidDao pids = mock(Hl7PidDao.class);
        Hl7ObrDao obrs = mock(Hl7ObrDao.class);
        Hl7ObxDao obxs = mock(Hl7ObxDao.class);
        // PID rows have their own numbers; they are not the message number the page is asked for.
        when(pids.findPidsAndMshByMessageId(LAB)).thenReturn(rows(pid(501), new Hl7Msh()));
        // A corrected report: LAB is version 2 of EARLIER_VERSION (same accession, a day apart).
        Hl7OrcDao orcs = mock(Hl7OrcDao.class);
        when(orcs.findFillerAndStatusChageByMessageId(LAB))
                .thenReturn(rows("FAKE46-1-1", Timestamp.valueOf("2026-03-02 08:00:00")));
        when(pids.findByFillerOrderNumber("%FAKE46%")).thenReturn(List.<Object[]>of(
                new Object[] {EARLIER_VERSION, Timestamp.valueOf("2026-03-01 08:00:00"), "FAKE46-1-1"},
                new Object[] {LAB, Timestamp.valueOf("2026-03-02 08:00:00"), "FAKE46-1-1"}));
        when(pids.findPidsAndMshByMessageId(FAILING_LAB)).thenReturn(rows(pid(502), new Hl7Msh()));
        Hl7Obr potassium = obr(601);
        when(obrs.findByPid(501)).thenReturn(List.of(potassium));
        when(obxs.findObxAndObrByObrId(601)).thenReturn(rows(obx("FAKE Potassium", "6.9", "H"), potassium));
        when(obrs.findByPid(502)).thenReturn(List.of(obr(602)));
        when(obxs.findObxAndObrByObrId(602)).thenThrow(new IllegalStateException("database unavailable"));
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("doctor", "x")
                .bean(Hl7PidDao.class, pids)
                .bean(Hl7ObrDao.class, obrs)
                .bean(Hl7ObxDao.class, obxs)
                .bean(Hl7OrcDao.class, orcs)
                .bean(Hl7MshDao.class, mock(Hl7MshDao.class))
                .bean(Hl7MessageDao.class, mock(Hl7MessageDao.class))
                .bean(ConsultDocsDao.class, mock(ConsultDocsDao.class))
                .bean(ConsultResponseDocDao.class, mock(ConsultResponseDocDao.class))
                .bean(EFormDocsDao.class, mock(EFormDocsDao.class))
                .bean(PatientLabRoutingDao.class, mock(PatientLabRoutingDao.class))
                .bean(ProviderLabRoutingDao.class, mock(ProviderLabRoutingDao.class))
                .bean(QueueDocumentLinkDao.class, mock(QueueDocumentLinkDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static List<Object[]> rows(Object... row) {
        return List.<Object[]>of(row);
    }

    private static Hl7Pid pid(int id) {
        Hl7Pid pid = new Hl7Pid();
        pid.setId(id);
        pid.setPatientName("FAKE-PATHNET^PATIENT");
        return pid;
    }

    private static Hl7Obr obr(int id) {
        Hl7Obr obr = new Hl7Obr();
        obr.setId(id);
        obr.setFillerOrderNumber("FAKE46-1-1");
        obr.setUniversalServiceId("CHEM^FAKE Chemistry");
        obr.setDiagnosticServiceSectId("CHEM");
        obr.setResultStatus("F");
        return obr;
    }

    private static Hl7Obx obx(String test, String result, String flag) {
        Hl7Obx obx = new Hl7Obx();
        obx.setObservationIdentifier("K^" + test);
        obx.setObservationResults(result);
        obx.setAbnormalFlags(flag);
        obx.setObservationResultStatus("F");
        return obx;
    }

    private static Document open(int labNo) throws Exception {
        return server.request(PAGE).parameter("segmentID", Integer.toString(labNo)).parameter("providerNo", "999998")
                .render(request -> {
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                    var assembler = new io.github.carlos_emr.carlos.lab.pageUtil.PathNetLabDisplayViewModelAssembler(
                            mock(io.github.carlos_emr.carlos.managers.AppointmentManager.class));
                    request.setAttribute("page", assembler.assemble(
                            Integer.toString(labNo), "999998", request.getParameter("searchProviderNo"),
                            request.getContextPath()));
                }).assertOk().document();
    }

    @Test
    void shouldShowResultsAndOfferAcknowledge_forStoredReport() throws Exception {
        Document page = open(LAB);

        assertThat(page.text()).contains("FAKE-PATHNET PATIENT", "FAKE Potassium", "6.9", "FAKE46");
        assertThat(page.select(ACKNOWLEDGE)).hasSize(2);
        assertThat(page.select("[role=alert]")).isEmpty();
    }

    @ParameterizedTest(name = "opened from the chart: {0}")
    @ValueSource(booleans = {false, true})
    void shouldOpenOtherVersionOnThePathnetPage_whenReportWasCorrected(boolean fromChart) throws Exception {
        JspRenderServer.Request request = server.request(PAGE)
                .parameter("segmentID", Integer.toString(LAB)).parameter("providerNo", "999998");
        if (fromChart) {
            request.parameter("searchProviderNo", "999998");
        }
        Document page = request.render(prepared -> {
            prepared.getSession().setAttribute("userrole", "doctor");
            prepared.getSession().setAttribute("user", "999998");
            var assembler = new io.github.carlos_emr.carlos.lab.pageUtil.PathNetLabDisplayViewModelAssembler(
                    mock(io.github.carlos_emr.carlos.managers.AppointmentManager.class));
            prepared.setAttribute("page", assembler.assemble(
                    Integer.toString(LAB), "999998", prepared.getParameter("searchProviderNo"),
                    prepared.getContextPath()));
        }).assertOk().document();

        Elements versions = page.select("a:matchesOwn(^\\s*v\\d+\\s*$)");
        assertThat(versions.eachText()).containsExactly("v1");
        // PathNet and HL7 labs are numbered separately: number 45 on the HL7 page is another lab.
        assertThat(versions.attr("href"))
                .startsWith("/carlos/lab/CA/BC/ViewLabDisplay?segmentID=45&multiID=45%2C46&providerNo=999998");
    }

    @Test
    void shouldSayReportIsMissingAndHideAcknowledge_whenLabHasNoPatientRecord() throws Exception {
        Document page = open(LAB_WITHOUT_PATIENT);

        assertThat(page.select(ACKNOWLEDGE)).isEmpty();
        assertThat(page.select("[role=alert]").text()).contains("cannot be acknowledged");
    }

    @Test
    void shouldSayReportIsIncomplete_whenResultsCannotBeRead() throws Exception {
        Document page = open(FAILING_LAB);

        assertThat(page.text()).contains("FAKE-PATHNET PATIENT");
        assertThat(page.select("[role=alert]").text()).contains("may be incomplete");
    }
}
