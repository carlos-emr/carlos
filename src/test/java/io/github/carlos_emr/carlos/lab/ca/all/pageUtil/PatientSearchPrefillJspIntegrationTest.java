/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.mds.web.PatientSearchViewModelAssembler;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Renders the patient search of a laboratory report and looks at what "Add as New Patient" sends to the
 * form of a new patient.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
@Tag("demographic")
class PatientSearchPrefillJspIntegrationTest {
    private static final String SEARCH = "/WEB-INF/jsp/oscarMDS/PatientSearch.jsp";

    @TempDir
    Path directory;

    @ParameterizedTest(name = "born {0}")
    @CsvSource({"19800203,1980,02,03", "1980-02-03,1980,02,03", "1980/02/03,1980,02,03", "1980,'','',''",
            "03/02/1980,'','',''", "Feb 3 1980,'','',''"})
    void shouldPrefillTheBirthDateOfTheReport_onlyWhenItIsAWholeDate(String born, String year, String month, String day)
            throws Exception {
        Document page = patientSearch("CDL", "PID|1||9999999999||FAKE-SMITH^FAKE-ALEX||" + born + "|F");

        assertThat(sent(page, "prefill_last_name")).isEqualTo("FAKE-SMITH");
        assertThat(sent(page, "prefill_year_of_birth")).isEqualTo(year);
        assertThat(sent(page, "prefill_month_of_birth")).isEqualTo(month);
        assertThat(sent(page, "prefill_date_of_birth")).isEqualTo(day);
    }

    @ParameterizedTest
    @CsvSource({
            "'', 1234567890^AB, 1234567890, AB",
            "'', 0123456789^XY^ON, 0123456789, XY",
            "'', 1234567890, 1234567890, ''",
            "'', 1234567890^7^M10, 1234567890, ''",
            "MU9876543210, '', 9876543210, ''"
    })
    void shouldPrefillNumberAndVersionSeparately_whenAddingAPatientFromCml(String externalId, String alternateId,
            String number, String version) throws Exception {
        Document page = patientSearch("CML",
                "PID|1|" + externalId + "||" + alternateId + "|FAKE-SMITH^FAKE-ALEX||19800203|F");

        assertThat(sent(page, "prefill_hin")).isEqualTo(number);
        assertThat(sent(page, "prefill_ver")).isEqualTo(version);
    }

    private Document patientSearch(String type, String pid) throws Exception {
        Hl7TextMessage report = new Hl7TextMessage();
        report.setType(type);
        report.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(String.join("\r",
                "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FAKE1|P|2.3",
                pid,
                "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||20260309081500",
                "OBX|1|NM|K^Potassium||4.1|mmol/L|3.5-5.0||||F\r").getBytes(StandardCharsets.UTF_8)));
        Hl7TextMessageDao reports = mock(Hl7TextMessageDao.class);
        when(reports.find(42)).thenReturn(report);
        DemographicDao patients = mock(DemographicDao.class);
        when(patients.findLabPatientChoices(anyString(), anyString(), anyString(), anyInt(), anyInt())).thenReturn(List.of());

        ProviderDao providers = mock(ProviderDao.class);
        PatientSearchViewModelAssembler assembler = new PatientSearchViewModelAssembler(patients, providers);
        try (JspRenderServer server = JspRenderServer.builder(directory).jsp(SEARCH).grantRole("doctor", "r")
                .bean(ProviderDao.class, providers)
                .bean(Hl7TextMessageDao.class, reports).bean(DemographicDao.class, patients).start()) {
            return server.request(SEARCH).parameter("labNo", "42").parameter("labType", "HL7")
                    .parameter("search_mode", "search_name").parameter("keyword", "FAKE").render(request -> {
                        request.getSession().setAttribute("userrole", "doctor");
                        request.getSession().setAttribute("user", "999998");
                        request.setAttribute("page", assembler.assemble(
                                "", "42", "HL7", "FAKE", "search_name", "", "0", "500", Locale.ENGLISH));
                    }).assertOk().document();
        }
    }

    private static String sent(Document page, String field) {
        return page.expectFirst("#addPatientForm input[name=" + field + "]").val();
    }
}
