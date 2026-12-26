/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import java.nio.file.Path;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The heading of a saved Discharge Summary and of its print page. The summary goes to another provider, who calls
 * or faxes the number at its top, so it must be this clinic's own number or none.
 */
@DisplayName("Discharge Summary heading")
@Tag("integration")
@Tag("form")
class DischargeSummaryClinicHeadingJspIntegrationTest {

    private static final String FORM = "/WEB-INF/jsp/form/formDischargeSummary.jsp";
    private static final String PRINT = "/WEB-INF/jsp/form/formDischargeSummaryPrint.jsp";

    @TempDir
    static Path directory;
    private static final ClinicDAO clinics = mock(ClinicDAO.class);
    private static JspRenderServer server;
    private static SingleConnectionDataSource chart;

    @BeforeAll
    static void startServer() throws Exception {
        chart = new SingleConnectionDataSource("jdbc:h2:mem:discharge_" + UUID.randomUUID()
                + ";MODE=MySQL;DATABASE_TO_UPPER=false", "sa", "", true);
        var db = new JdbcTemplate(chart);
        db.execute("""
                CREATE TABLE formDischargeSummary (ID INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6),
                  clientName VARCHAR(60), formCreated DATE, formEdited TIMESTAMP)""");
        db.update("INSERT INTO formDischargeSummary (ID, demographic_no, provider_no, clientName) VALUES (7, 1001, '999998', 'FAKE, Patient')");
        server = JspRenderServer.builder(directory).jsp(FORM, PRINT).grantRole("doctor", "x")
                .bean(DataSource.class, chart).bean(ClinicDAO.class, clinics)
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(DemographicExtDao.class, mock(DemographicExtDao.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
        if (chart != null) chart.destroy();
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldShowTheClinicsOwnNameAndNumbers_onBothPages(String page) throws Exception {
        clinic("FAKE <b>Clinic</b>", "604-555-0101", "604-555-0102");

        assertThat(open(page)).contains("FAKE <b>Clinic</b>", "(ph) 604-555-0101", "(fax) 604-555-0102", "FAKE, Patient")
                .doesNotContain("Sherbourne", "416-324", "Infirmary Name");
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldShowNoNumber_whenTheClinicHasNone(String page) throws Exception {
        clinic("FAKE Clinic", "", null);

        assertThat(open(page)).contains("FAKE Clinic", "FAKE, Patient").doesNotContain("(ph)", "(fax)", "Sherbourne", "null");
    }

    @ParameterizedTest
    @ValueSource(strings = {FORM, PRINT})
    void shouldOpen_whenTheClinicIsNotRecorded(String page) throws Exception {
        when(clinics.getClinic()).thenReturn(null);

        assertThat(open(page)).contains("FAKE, Patient").doesNotContain("(ph)", "(fax)", "Sherbourne");
    }

    private static void clinic(String name, String phone, String fax) {
        Clinic clinic = new Clinic();
        clinic.setId(1);
        clinic.setClinicName(name);
        clinic.setClinicPhone(phone);
        clinic.setClinicFax(fax);
        when(clinics.getClinic()).thenReturn(clinic);
    }

    /** What the reader sees: the text of the page and the values of its fields. */
    private static String open(String page) throws Exception {
        var document = server.request(page).parameter("demographic_no", "1001").parameter("formId", "7").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
        return document.body().text() + " " + document.select("input").eachAttr("value");
    }
}
