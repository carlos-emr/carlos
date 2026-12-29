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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.engine.lifecycle.OpenedForm;
import io.github.carlos_emr.carlos.form.engine.operation.FactSource;
import io.github.carlos_emr.carlos.form.engine.operation.OperationCatalogue;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The two pages of the engine, rendered by the real JSP compiler. */
@Tag("integration")
class NativeFormJspIntegrationTest {
    private static final String FORM = "/WEB-INF/jsp/form/engine/form.jsp";
    private static final String UNAVAILABLE = "/WEB-INF/jsp/form/engine/unavailable.jsp";
    private static final String HOSTILE = "</script><img src=x onerror=alert(1)>\u2028\u2029\"'&amp;${1+1}<%=1%>";

    @TempDir
    private static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        var patient = new Demographic();
        patient.setLastName("FAKE-<b>Last</b>");
        patient.setFirstName("FAKE-First");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        var patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(LoggedInInfo.class), eq(Integer.valueOf(WebFixture.PATIENT)))).thenReturn(patient);
        server = JspRenderServer.builder(directory).jsp(FORM, UNAVAILABLE).bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class)).start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) server.close();
    }

    private static Document render(String page, String attribute, Object value) throws Exception {
        return server.render(page, request -> {
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), WebFixture.USER);
            request.setAttribute(attribute, value);
        }).assertOk().document();
    }

    @Test
    void shouldCarryTheDataUnharmed_andNothingThatRuns() throws Exception {
        var plan = WebFixture.plan();
        var record = WebFixture.record(plan, new Answers(Map.of("note", Answer.of(HOSTILE)), Map.of()));
        OpenedForm opened = WebFixture.opened(plan, record);
        FormPage page = new FormPageAssembler(mock(FactSource.class), mock(OperationCatalogue.class)).page(opened, "/carlos", "edit");

        Document html = render(FORM, "nativeForm", new FormPage(HOSTILE, "fr-CA", page.patient(), true, HOSTILE, page.json()));

        assertThat(html.select("script:not([src])")).hasSize(1);
        var data = html.selectFirst("script#native-form-data");
        assertThat(data.attr("type")).isEqualTo("application/json");
        assertThat(WebFixture.JSON.readTree(data.data()).get("answers").get("values").get("note").get(1).textValue()).isEqualTo(HOSTILE);
        assertThat(WebFixture.JSON.readTree(data.data()).get("record").get("id").textValue()).isEqualTo("41");
        assertThat(html.title()).startsWith("</script><img src=x onerror=alert(1)>");
        assertThat(html.select("img, [onerror], b")).isEmpty();
        assertThat(html.selectFirst("html").attr("lang")).isEqualTo("fr-CA");
        assertThat(html.selectFirst("#native-form-patient").text()).startsWith("FAKE-<b>Last</b>, FAKE-First F ");
        assertThat(html.selectFirst("main#native-form").childNodeSize()).isZero();
        assertThat(html.selectFirst("noscript").html()).contains("alert(1)").doesNotContain("<img");
        assertThat(html.select("input[name=CSRF-TOKEN]")).hasSize(1);
        assertThat(html.select("script[type=module]").attr("src")).isEqualTo("/carlos/js/native-form/runtime.js");
        assertThat(html.select("link[rel=modulepreload]")).isNotEmpty().allSatisfy(link -> assertThat(link.attr("href")).startsWith("/carlos/js/native-form/"));
    }

    @Test
    void shouldEndThePaperWithTheStatementOfTheClinic_whenItHasOne() throws Exception {
        var page = new FormPage("FAKE title", "en", WebFixture.PATIENT, true, "FAKE", "{}");

        Document html = server.render(FORM, request -> {
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), WebFixture.USER);
            request.setAttribute("nativeForm", page);
            request.setAttribute("confidentiality", "FAKE first line<br>FAKE <b>second</b> line");
        }).assertOk().document();

        var end = html.select("#printed-end");
        assertThat(end).hasSize(1);
        assertThat(end.first().wholeText().strip()).isEqualTo("FAKE first line\nFAKE <b>second</b> line\nEND OF PRINTED DOCUMENT");
        assertThat(end.select("b")).isEmpty();
        assertThat(end.first().classNames()).as("only on paper").contains("d-none", "d-print-block");
        assertThat(end.first().elementSiblingIndex()).isGreaterThan(html.selectFirst("main#native-form").elementSiblingIndex());
        assertThat(render(FORM, "nativeForm", page).text()).doesNotContain("END OF PRINTED DOCUMENT");
    }

    /** A letter names its patient itself. Any other sheet must not leave the printer without a name. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPrintTheLineOfThePatient_unlessThePageNamesThePatientItself(boolean isPrinted) throws Exception {
        var page = new FormPage("FAKE title", "en", WebFixture.PATIENT, isPrinted, "FAKE", "{}");

        var line = render(FORM, "nativeForm", page).selectFirst("#native-form-patient");

        assertThat(line.text()).as("the screen always shows it").startsWith("FAKE-");
        assertThat(line.className()).isEqualTo(isPrinted ? "native-form-patient" : "native-form-patient d-print-none");
    }

    @Test
    void shouldSayWhatIsWrongAndWhereToGo_withoutTheRuntime() throws Exception {
        var links = List.of(new FormExplanation.Link("FAKE <i>list</i>", "/form/nativeHistory?form=a%26b&demographic_no=12"));

        Document html = render(UNAVAILABLE, "formExplanation", new FormExplanation(503, "en", "FAKE title", HOSTILE, "FAKE text <u>x</u>", WebFixture.PATIENT, links));

        assertThat(html.selectFirst("h1").text()).isEqualTo("FAKE title");
        assertThat(html.selectFirst("#form-name").text()).startsWith("</script><img src=x");
        assertThat(html.selectFirst("[role=alert]").text()).isEqualTo("FAKE text <u>x</u>");
        assertThat(html.selectFirst("main").text()).contains("FAKE-<b>Last</b>, FAKE-First");
        assertThat(html.selectFirst("main a").attr("href")).isEqualTo("/carlos/form/nativeHistory?form=a%26b&demographic_no=12");
        assertThat(html.selectFirst("main a").text()).isEqualTo("FAKE <i>list</i>");
        assertThat(html.select("img, u, i, script:not([src]), script[type=module], #native-form")).isEmpty();
    }

    @Test
    void shouldShowNoPatientAndNoLinks_whenThereAreNone() throws Exception {
        Document html = render(UNAVAILABLE, "formExplanation", FormExplanation.of(FormExplanation.Reason.INVALID, Locale.ENGLISH, null, null, null, 0));

        assertThat(html.select("#form-name, main a, main ul")).isEmpty();
        assertThat(html.text()).doesNotContain("FAKE-First");
        assertThat(html.selectFirst("[role=alert]").text()).startsWith("The link is incomplete or not valid.");
    }
}
