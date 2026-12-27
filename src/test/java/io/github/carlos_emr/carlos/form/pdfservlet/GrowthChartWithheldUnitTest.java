/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.pdfservlet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

/** Growth charts that lack the records which the user may not see. The points themselves are chosen before the chart is printed. */
@Tag("unit")
@Tag("report")
class GrowthChartWithheldUnitTest {
    private static final String CHART = "GrowthChartRourke2009";

    /** Reads the shipped descriptions of the charts, which the packaged application finds through its servlet context. */
    private static final class Charts extends FrmPDFServlet {
        @Override
        protected Properties getCfgProp(String file) {
            var config = new Properties();
            try (var in = FrmPDFServlet.class.getResourceAsStream("/oscar/form/prop/" + file)) {
                config.load(in);
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }
            return config;
        }

        byte[] print(HttpServletRequest request) throws Exception {
            return generatePDFDocumentBytes(request, null, new ByteArrayOutputStream(), 0).toByteArray();
        }
    }

    /** The request of the growth button: two pages, the second one from the age of two years. */
    private static MockHttpServletRequest request(String sex) {
        var request = new MockHttpServletRequest();
        request.addParameter("demographic_no", "7");
        request.addParameter("__template", CHART + sex + "s");
        request.addParameter("__cfgfile", CHART + sex + "s", CHART + sex + "s3");
        request.addParameter("__cfgGraphicFile", CHART + sex + "Graphic", CHART + sex + "Graphic2");
        request.addParameter("__cfgGraphicFile1", CHART + sex + "Graphic5", CHART + sex + "Graphic6");
        request.addParameter("__numPages", "2");
        request.setAttribute("c_birthDate", "15/01/2020");
        request.setAttribute("__xDateScale_1", String.valueOf(Calendar.MONTH));
        request.setAttribute("__xDateScale_2", String.valueOf(Calendar.YEAR));
        request.setAttribute("p1_date1m", "15/02/2020");
        request.setAttribute("p1_wt1m", "4.1");
        return request;
    }

    private static List<String> print(HttpServletRequest request) throws Exception {
        var user = mock(LoggedInInfo.class);
        when(user.getLoggedInProvider()).thenReturn(new Provider("101", "FAKE", "doctor", "F", "", "Printer"));
        byte[] pdf;
        try (var session = mockStatic(LoggedInInfo.class)) {
            session.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(user);
            pdf = new Charts().print(request);
        }
        try (var document = Loader.loadPDF(pdf)) {
            var pages = new ArrayList<String>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                var text = new PDFTextStripper();
                text.setStartPage(page);
                text.setEndPage(page);
                pages.add(text.getText(document).replaceAll("\\s+", " "));
            }
            return pages;
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            en    | Girl | Some measurements of this patient are not shown here, because you have no access to the form that they come from.
            en-CA | Boy  | Some measurements of this patient are not shown here, because you have no access to the form that they come from.
            fr-CA | Girl | Certaines mesures de ce patient ne sont pas affichées ici, car vous n'avez pas accès au formulaire dont elles proviennent.
            pl    | Boy  | Niektóre pomiary tego pacjenta nie są tu pokazane, ponieważ nie masz dostępu do formularza, z którego pochodzą.
            """)
    void shouldSayThatPointsAreMissing_onEveryPageInTheLanguageOfTheUser(String language, String sex, String words) throws Exception {
        var request = request(sex);
        request.addHeader("Accept-Language", language);
        request.addPreferredLocale(Locale.forLanguageTag(language));
        request.setAttribute(FrmPDFServlet.WITHHELD, "true");

        assertThat(print(request)).hasSize(2).allSatisfy(page -> assertThat(page).contains(words));
    }

    /** Nobody can put the words on a complete chart from outside. */
    @Test
    void shouldSayNothing_onACompleteChart() throws Exception {
        assertThat(print(request("Girl"))).hasSize(2).noneSatisfy(page -> assertThat(page).contains("not shown"));
        var request = request("Girl");
        request.addParameter(FrmPDFServlet.WITHHELD, "true");
        assertThat(print(request)).hasSize(2).noneSatisfy(page -> assertThat(page).contains("not shown"));
    }
}
