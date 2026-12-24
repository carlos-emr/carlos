/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@Tag("integration")
@Tag("form")
class FrmchfRecordIntegrationTest {

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "M, M",
            "male, M",
            "F, F",
            " Female , F",
            "U, ''",
            "X, ''",
            "0, ''",
            "'', ''",
            "NULL, ''"
    })
    void shouldNormalizeSexCode_forRecognizedValuesOnly(String raw, String expected) {
        assertThat(FrmchfRecord.normalizeSex(raw)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "F, M, true",
            "M, F, true",
            "'', M, true",
            "0, M, true",
            "M, M, false",
            "F, F, false",
            "F, U, false",
            "M, '', false",
            "F, NULL, false"
    })
    void shouldFlagSexVerification_whenRecordSexDisagreesWithValidChartSex(
            String recordSex, String chartSex, boolean expected) {
        assertThat(FrmchfRecord.needsSexVerification(recordSex, chartSex)).isEqualTo(expected);
    }

    @Test
    void shouldPreserveStoredSexAndExposeChartSex_whenOpeningNewAndReopenedChfRecords(@TempDir Path directory) throws Exception {
        var source = new SingleConnectionDataSource(
                "jdbc:h2:mem:chf_record_" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false",
                "sa", "", true);
        try {
            var db = new JdbcTemplate(source);
            db.execute("""
                    CREATE TABLE demographic (demographic_no INT PRIMARY KEY, last_name VARCHAR(30), first_name VARCHAR(30),
                      sex VARCHAR(10), year_of_birth CHAR(4), month_of_birth CHAR(2), date_of_birth CHAR(2))""");
            db.execute("""
                    CREATE TABLE formchf (ID INT PRIMARY KEY, demographic_no INT, provider_no VARCHAR(6),
                      pName VARCHAR(60), birthDate VARCHAR(20), sex VARCHAR(10),
                      creat1 VARCHAR(10), eGFR1 VARCHAR(10), creat2 VARCHAR(10), eGFR2 VARCHAR(10))""");
            db.update("INSERT INTO demographic VALUES (42, 'FAKE-CHF', 'Patient', 'M', '1966', '01', '02')");
            db.update("INSERT INTO formchf VALUES (7, 42, '999998', 'FAKE-CHF, Patient', '1966/01/02', 'F', '150', '33', '', '')");
            db.update("INSERT INTO formchf VALUES (8, 42, '999998', 'FAKE-CHF, Patient', '1966/01/02', 'M', '150', '44', '', '')");

            try (var spring = mockStatic(SpringUtils.class)) {
                spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
                spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(mock(DemographicManager.class));
                spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(mock(DemographicExtDao.class));

                var record = new FrmchfRecord();
                var fresh = record.getFormRecord(null, 42, 0);
                assertThat(fresh.getProperty("sex")).isEqualTo("M");
                assertThat(fresh.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");

                var corrupted = record.getFormRecord(null, 42, 7);
                assertThat(corrupted.getProperty("sex")).isEqualTo("F");
                assertThat(corrupted.getProperty("eGFR1")).isEqualTo("33");
                assertThat(corrupted.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");

                var clean = record.getFormRecord(null, 42, 8);
                assertThat(clean.getProperty("sex")).isEqualTo("M");
                assertThat(clean.getProperty("eGFR1")).isEqualTo("44");
                assertThat(clean.getProperty(FrmchfRecord.CHART_SEX_PROPERTY)).isEqualTo("M");
            }

            try (var server = JspRenderServer.builder(directory)
                    .jsp("/WEB-INF/jsp/form/formchf.jsp")
                    .grantRole("doctor", "x")
                    .bean(DataSource.class, source)
                    .bean(DemographicManager.class, mock(DemographicManager.class))
                    .bean(DemographicExtDao.class, mock(DemographicExtDao.class))
                    .start()) {

                var corruptedPage = server.request("/WEB-INF/jsp/form/formchf.jsp")
                        .parameter("demographic_no", "42")
                        .parameter("formId", "7")
                        .render(FrmchfRecordIntegrationTest::signIn)
                        .assertOk()
                        .document();
                assertThat(corruptedPage.select("[data-chf-sex-discrepancy=true]")).hasSize(1);
                assertThat(corruptedPage.selectFirst("form").attr("data-chart-sex")).isEqualTo("M");
                assertThat(corruptedPage.selectFirst("input[name=sex]").val()).isEqualTo("F");
                assertThat(corruptedPage.selectFirst("input[name=eGFR1]").val()).isEqualTo("33");

                var cleanPage = server.request("/WEB-INF/jsp/form/formchf.jsp")
                        .parameter("demographic_no", "42")
                        .parameter("formId", "8")
                        .render(FrmchfRecordIntegrationTest::signIn)
                        .assertOk()
                        .document();
                assertThat(cleanPage.select("[data-chf-sex-discrepancy=true]")).isEmpty();
                assertThat(cleanPage.selectFirst("form").attr("data-chart-sex")).isEqualTo("M");
                assertThat(cleanPage.selectFirst("input[name=sex]").val()).isEqualTo("M");
                assertThat(cleanPage.selectFirst("input[name=eGFR1]").val()).isEqualTo("44");
            }
        } finally {
            source.destroy();
        }
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        var login = new LoggedInInfo();
        login.setLoggedInProvider(new Provider("999998"));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
    }
}
