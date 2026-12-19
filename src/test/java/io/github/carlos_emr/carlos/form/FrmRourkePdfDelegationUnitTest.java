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

import io.github.carlos_emr.carlos.form.util.JasperReportPdfPrint;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.util.Rourke2020PdfReport.RenderingException;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import net.sf.jasperreports.engine.JRException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.sql.SQLException;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/** Exercise the record entry point used by Frm2Action with actual templates and a synthetic snapshot. */
@Tag("unit")
@Tag("report")
class FrmRourkePdfDelegationUnitTest extends CarlosUnitTestBase {
    @BeforeEach
    void configureUninstalledReports() {
        createAndRegisterMock(NativeFormLedger.class);
    }

    @Test
    void growthDateFallsBackOnlyWhenMissingAndOnlyForTheSamePatient() {
        assertThat(RourkeGrowthHistory.plotBirthDate("10/04/2024",
                () -> { throw new AssertionError("Chart should not be read"); }, 7)).isEqualTo("2024-04-10");
        var chart = new Demographic();
        chart.setDemographicNo(7);
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("02");
        chart.setDateOfBirth("29");
        assertThat(RourkeGrowthHistory.plotBirthDate("", () -> chart, 7)).isEqualTo("2020-02-29");
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("", () -> chart, 8))
                .isInstanceOf(SecurityException.class);
        chart.setYearOfBirth("2021");
        assertThatThrownBy(() -> RourkeGrowthHistory.plotBirthDate("", () -> chart, 7))
                .isInstanceOf(IllegalStateException.class);
    }

    private static JasperReportPdfPrint printer(int year, Properties values) throws SQLException {
        FrmRecord formRecord = switch (year) {
            case 2017 -> mock(FrmRourke2017Record.class, CALLS_REAL_METHODS);
            case 2020 -> mock(FrmRourke2020Record.class, CALLS_REAL_METHODS);
            default -> throw new IllegalArgumentException("Unsupported edition");
        };
        doReturn(values).when(formRecord).getFormRecord(null, 7, 11);
        return (JasperReportPdfPrint) formRecord;
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRenderSelectedPages_withoutChangingTheRecord(int year) throws Exception {
        var values = new Properties();
        values.setProperty("c_pName", "FAKE-Éva");
        var out = new ByteArrayOutputStream();
        printer(year, values).PrintJasperPdf(out, null, 7, 11, List.of(1, 3));
        try (var pdf = Loader.loadPDF(out.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(pdf)).contains("FAKE-Éva").doesNotContain("null");
        }
        assertThat(values).hasSize(1).containsEntry("c_pName", "FAKE-Éva");
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldRejectUnprintableText_beforeWritingAnyPage(int year) throws Exception {
        var values = new Properties();
        values.setProperty("c_pName", "FAKE-患者");
        var printer = printer(year, values);
        var out = new ByteArrayOutputStream();
        var pages = List.of(1);
        assertThatThrownBy(() -> printer.PrintJasperPdf(out, null, 7, 11, pages))
                .isInstanceOf(RenderingException.class)
                .hasMessageContaining("Rourke " + year)
                .hasMessageNotContaining("FAKE").hasMessageNotContaining("患者");
        assertThat(out.size()).isZero();
    }

    @ParameterizedTest
    @ValueSource(ints = {2017, 2020})
    void shouldPropagateOutputFailures_toTheAction(int year) throws Exception {
        var printer = printer(year, new Properties());
        OutputStream broken = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("Synthetic output failure");
            }
        };
        var pages = List.of(1);
        assertThatThrownBy(() -> printer.PrintJasperPdf(broken, null, 7, 11, pages))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Could not print the Rourke " + year + " form")
                .hasCauseInstanceOf(JRException.class)
                .hasRootCauseInstanceOf(IOException.class);
    }
}
