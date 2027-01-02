/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.gate.AgeSexReportController;
import io.github.carlos_emr.carlos.report.gate.AgeSexReportViewModelAssembler;
import io.github.carlos_emr.carlos.report.service.AgeSexReportService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.sql.Date;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/** The Age-Sex page counts everybody unless the user limits the date joined, and then says who has none. */
@Tag("integration")
@Tag("report")
@DisplayName("Age-Sex report page")
class OscarReportAgeSexJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp";
    private static final String PROVIDER = "999998";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static final ReportAgeSexDao COUNTS = mock(ReportAgeSexDao.class);

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(true);
        AgeSexReportViewModelAssembler assembler = new AgeSexReportViewModelAssembler(
                mock(ClinicLocationDao.class), mock(ProviderDao.class), COUNTS);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("admin", "x", rights)
                .controller(AgeSexReportController.class,
                        () -> new AgeSexReportController(mock(AgeSexReportService.class), assembler))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void twelvePatientsOfWhomTwoHaveNoDateJoined() {
        reset(COUNTS);
        // No limit given: all twelve, one of them a woman of 42.
        when(COUNTS.count_reportagesex(anyString(), eq("%"), eq(PROVIDER), anyInt(), anyInt(), isNull(), isNull())).thenReturn(12L);
        when(COUNTS.count_reportagesex_noroster(anyString(), eq("%"), eq(PROVIDER), anyInt(), anyInt(), isNull(), isNull())).thenReturn(12L);
        when(COUNTS.count_reportagesex(anyString(), eq("F%"), eq(PROVIDER), eq(40), eq(44), isNull(), isNull())).thenReturn(1L);
        // Limited to 2020 to 2024: ten.
        when(COUNTS.count_reportagesex(anyString(), eq("%"), eq(PROVIDER), anyInt(), anyInt(), eq(day("2020-01-01")), eq(day("2024-12-31")))).thenReturn(10L);
        when(COUNTS.countWithoutDateJoined(anyString(), eq(PROVIDER))).thenReturn(2L);
        when(COUNTS.countNotRosteredWithoutDateJoined(anyString(), eq(PROVIDER))).thenReturn(1L);
    }

    @ParameterizedTest
    @ValueSource(strings = {"RO", "NR", "TO"})
    @DisplayName("counts everybody when no date was entered")
    void shouldCountEverybody_whenNoDateWasEntered(String group) throws Exception {
        Document html = page("en", group, "", "");

        assertThat(total(html)).isEqualTo("12");
        assertThat(html.select("#withoutDateJoined")).isEmpty();
    }

    @Test
    @DisplayName("prints a zero total as zero")
    void shouldPrintZero_whenNobodyIsCounted() throws Exception {
        reset(COUNTS);

        Document html = page("en", "TO", "", "");

        assertThat(total(html)).isEqualTo("0");
        assertThat(html.select("tr").stream().filter(row -> cell(row, 0).equals("0-4")).findFirst().orElseThrow().text())
                .endsWith("0.0 0 0 0.0");
    }

    @ParameterizedTest
    @CsvSource({"en, Patients without a Date Joined", "es, 'Pacientes sin fecha'", "fr, 'Patients sans date'", "pl, 'Pacjenci bez daty'", "pt-BR, 'Pacientes sem data'"})
    @DisplayName("names the patients a date range leaves out because they have no date joined")
    void shouldShowWhoHasNoDateJoined_whenARangeWasEntered(String language, String words) throws Exception {
        Document html = page(language, "TO", "2020-01-01", "2024-12-31");

        assertThat(total(html)).isEqualTo("10");
        assertThat(html.select("#withoutDateJoined").text()).contains(words).endsWith(": 2").doesNotContain("???").doesNotContain("''");
        assertThat(html.select("table #withoutDateJoined")).as("not a row of the age table").isEmpty();
    }

    @Test
    @DisplayName("names them among the patients who are not rostered too")
    void shouldCountOnlyTheChosenGroup_whenARangeWasEntered() throws Exception {
        assertThat(page("en", "NR", "2020-01-01", "").select("#withoutDateJoined").text()).endsWith(": 1");
    }

    @ParameterizedTest
    @CsvSource({"en, 'May 2020', '', YYYY-MM-DD", "en, '', 31/12/2024, YYYY-MM-DD",
            "en, 2026-02-31, '', YYYY-MM-DD", "en, '', 2026-02-29, YYYY-MM-DD",
            "es, 'May 2020', '', AAAA-MM-DD",
            "fr, 'May 2020', '', AAAA-MM-JJ", "pl, 'May 2020', '', RRRR-MM-DD", "pt-BR, 'May 2020', '', AAAA-MM-DD"})
    @DisplayName("asks for a readable date instead of counting without the limit")
    void shouldAskForAReadableDate_whenADateCannotBeRead(String language, String begin, String end, String format) throws Exception {
        Document html = page(language, "TO", begin, end);

        assertThat(html.select("[role=alert]").text()).contains(format).doesNotContain("???").doesNotContain("''");
        assertThat(html.select("tr").stream().map(row -> cell(row, 0))).doesNotContain("0-4");
        assertThat(html.select("input[name=xml_vdate]").val()).isEqualTo(begin);
    }

    private static Document page(String language, String group, String begin, String end) throws Exception {
        return server.open("/oscarReport/ViewOscarReportAgeSex").header("Accept-Language", language)
                .parameter("reportAction", group)
                .parameter("providerview", PROVIDER).parameter("xml_vdate", begin).parameter("xml_appointment_date", end)
                .render(request -> {
                    request.getSession().setAttribute("user", PROVIDER);
                    request.getSession().setAttribute("userrole", "admin");
                }).assertOk().document();
    }

    private static java.util.Date day(String date) {
        return new java.util.Date(Date.valueOf(date).getTime());
    }

    /** The clinic-wide figure: the last count of the last row of the age table. */
    private static String total(Document html) {
        Element totals = html.select("tr").last();
        return cell(totals, totals.select("> td").size() - 2);
    }

    private static String cell(Element row, int index) {
        return index < row.select("> td").size() ? row.select("> td").get(index).text().trim() : "";
    }
}
