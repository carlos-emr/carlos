/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.util.Properties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormGrowth0To36Dao;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.eform.util.EFormPrintPDFUtil;
import io.github.carlos_emr.carlos.eform.util.GrowthGraphUnavailableException;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The growth charts that the installed Rourke eForm of OSCAR 19 asks for. */
@Tag("unit")
@Tag("eform")
class PrintPDFControllerTest extends CarlosUnitTestBase {

    private static final String ADDRESS = "/eform/efmPrintPDF.do";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DemographicManager demographicManager = mock(DemographicManager.class);
    private final MeasurementDao measurementDao = mock(MeasurementDao.class);
    private final FormGrowth0To36Dao formGrowth0To36Dao = mock(FormGrowth0To36Dao.class);
    private PageServletFixture pages;
    private MockedStatic<EFormPrintPDFUtil> charts;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        for (String object : new String[]{"_eform", "_measurement", "_form"}) {
            when(rights.hasPrivilege(any(), eq(object), eq("r"), eq("123"))).thenReturn(true);
        }
        when(rights.hasPrivilege(any(), eq("_eform"), eq("r"), any(String.class))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(true);
        charts = mockStatic(EFormPrintPDFUtil.class);
        pages = PageServletFixture.with(rights, PrintPDFController.class,
                () -> new PrintPDFController(rights, demographicManager, measurementDao, formGrowth0To36Dao));
    }

    @AfterEach
    void close() {
        pages.close();
        charts.close();
    }

    private MockHttpServletResponse send(String method, String address, String submit, String patient) throws Exception {
        request = pages.signedIn(method, address);
        request.addParameter("__template", "GrowthChartFAKE");
        if (submit != null) {
            request.addParameter("submit", submit);
        }
        if (patient != null) {
            request.addParameter("demographic_no", patient);
        }
        return pages.send(request);
    }

    /** A redirect would lose the posted fields and the values to plot. */
    @ParameterizedTest
    @ValueSource(strings = {"POST /eform/efmPrintPDF.do graph", "POST /eform/efmPrintPDF gRaPh", "GET /eform/efmPrintPDF.do graph"})
    void shouldPassTheFormOnToThePdf_withTheValuesToPlot(String sent) throws Exception {
        String[] part = sent.split(" ");
        Properties plotted = new Properties();
        plotted.setProperty("graphScore", "42");
        ArgumentCaptor<Properties> posted = ArgumentCaptor.forClass(Properties.class);
        charts.when(() -> EFormPrintPDFUtil.getFrmRourkeGraph(any(), posted.capture(),
                eq(demographicManager), eq(measurementDao), eq(formGrowth0To36Dao))).thenReturn(plotted);

        MockHttpServletResponse response = send(part[0], part[1], part[2], "123");

        assertThat(response.getForwardedUrl()).isEqualTo("/eform/createpdf");
        assertThat(response.getRedirectedUrl()).isNull();
        assertThat(request.getAttribute("graphScore")).isEqualTo("42");
        assertThat(posted.getValue()).containsEntry("__template", "GrowthChartFAKE").containsEntry("demographic_no", "123");
    }

    @Test
    void shouldTellTheReason_whenNoChartCanBeDrawn() throws Exception {
        charts.when(() -> EFormPrintPDFUtil.getFrmRourkeGraph(any(), any(),
                eq(demographicManager), eq(measurementDao), eq(formGrowth0To36Dao)))
                .thenThrow(new GrowthGraphUnavailableException(409,
                "eform.growthChart.noBirthDate", "eform.growthChart.noBirthDateAdvice"));

        MockHttpServletResponse response = send("POST", ADDRESS, "graph", "123");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo(EFormNotice.VIEW);
        assertThat(request.getAttribute(EFormNotice.TITLE_KEY)).isEqualTo("eform.growthChart.title");
        assertThat(request.getAttribute(EFormNotice.MESSAGE_KEY)).isEqualTo("eform.growthChart.noBirthDate");
        assertThat(request.getAttribute(EFormNotice.ADVICE_KEY)).isEqualTo("eform.growthChart.noBirthDateAdvice");
        // The page names the kind of gap, never the patient.
        assertThat(request.getAttribute(EFormNotice.DETAIL)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_eform", "_measurement", "_form"})
    void shouldRefuse_whenARecordOfThePatientMayNotBeRead(String object) throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), eq("123"))).thenReturn(false);
        assertThat(send("POST", ADDRESS, "graph", "123").getStatus()).isEqualTo(403);
        charts.verifyNoInteractions();
    }

    @Test
    void shouldRefuse_whenTheRecordOfThePatientIsRestricted() throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(123))).thenReturn(false);
        assertThat(send("POST", ADDRESS, "graph", "123").getStatus()).isEqualTo(403);
        charts.verifyNoInteractions();
    }

    /** {@code Integer.valueOf} reads {@code +123} as the patient 123; the check of the right does not. */
    @ParameterizedTest
    @ValueSource(strings = {"", "+123", "0123", "12 3", "99999999999"})
    void shouldAnswer400_withoutAPlainPatientNumber(String patient) throws Exception {
        assertThat(send("POST", ADDRESS, "graph", patient).getStatus()).isEqualTo(400);
        charts.verifyNoInteractions();
        verify(rights, never()).hasPrivilege(any(), eq("_measurement"), any(), any(String.class));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "delete", "printAll"})
    void shouldAnswer400_forAnotherOperation(String submit) throws Exception {
        assertThat(send("POST", ADDRESS, submit, "123").getStatus()).isEqualTo(400);
        charts.verifyNoInteractions();
    }
}
