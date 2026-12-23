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

import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.FrmLabReqPreSetDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The original pages of the two current Ontario laboratory requisitions, opened with an order that the antenatal record
 * hands over in the session, so that no database is needed.
 *
 * @since 2026-12-22
 */
@Tag("integration")
@Tag("form")
class LabRequisitionPagesJspIntegrationTest {
    private static final String PATIENT = "1001";
    private static final String CLINIC_CODE = "clinic_code";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(page("07"), page("10")).grantRole("doctor", "x")
                .bean(FrmLabReqPreSetDao.class, mock(FrmLabReqPreSetDao.class)).bean(ClinicDAO.class, mock(ClinicDAO.class))
                .bean(ProviderDao.class, mock(ProviderDao.class)).bean(UserPropertyDAO.class, mock(UserPropertyDAO.class))
                .bean(ProgramDao.class, mock(ProgramDao.class))
                .bean(DemographicManager.class, mock(DemographicManager.class)).bean(DemographicExtDao.class, mock(DemographicExtDao.class)).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @AfterEach
    void removeTheSetting() {
        CarlosProperties.getInstance().remove(CLINIC_CODE);
    }

    private static String page(String edition) {
        return "/WEB-INF/jsp/form/formlabreq" + edition + ".jsp";
    }

    private static Document open(String edition, String preset, String... answers) throws Exception {
        var order = new Properties();
        for (int i = 0; i < answers.length; i += 2) order.setProperty(answers[i], answers[i + 1]);
        var request = server.request(page(edition)).parameter("demographic_no", PATIENT).parameter("formId", "0").parameter("fromSession", "true");
        if (preset != null) request.parameter("labType", preset);
        return request.render(page -> {
            page.getSession().setAttribute("userrole", "doctor");
            page.getSession().setAttribute("user", "999998");
            page.getSession().setAttribute("labReq" + edition + PATIENT, order);
            var login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(page.getSession(), login);
        }).assertOk().document();
    }

    /** What the box holds in a browser, which leaves out the first line break. jsoup keeps it, so the page must have written one of its own. */
    private static String text(Document page, String name) {
        String written = page.selectFirst("textarea[name=" + name + "]").wholeText();
        assertThat(written).as(name + " begins with a line break of the page").matches("(?s)\\r?\\n.*");
        return written.replaceFirst("\\r?\\n", "");
    }

    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldNameWhatMustBeReviewed_beforeTheOrderIsSigned(String edition) throws Exception {
        assertThat(open(edition, null, "aci", "FAKE note").select("[role=alert]")).isEmpty();

        var notice = open(edition, "FAKEpreset", "aci", "FAKE note").select("[role=alert]");
        assertThat(notice).hasSize(1);
        assertThat(notice.select("strong").text()).isEqualTo("Review the requested tests before signing.");
        assertThat(notice.select("li").eachText()).isEqualTo(List.of("A preset cannot replace tests from a prenatal order."));
    }

    /** A browser leaves out the first line break of a box, and every save would then take one more line away. */
    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldKeepEveryLine_whenAnAnswerBeginsWithAnEmptyLine(String edition) throws Exception {
        String note = "\n  FAKE <b>first</b> & second\nthird ";

        Document page = open(edition, null, "aci", note, "copyAddress", note);

        assertThat(text(page, "aci")).isEqualTo(note);
        assertThat(text(page, "copyAddress")).isEqualTo(note);
    }

    @ParameterizedTest
    @ValueSource(strings = {"07", "10"})
    void shouldOfferTheClinicCode_onlyWhenTheOrderHasNoNote(String edition) throws Exception {
        assertThat(text(open(edition, null), "aci")).isEmpty();

        CarlosProperties.getInstance().setProperty(CLINIC_CODE, "FAKE-CODE 7");
        assertThat(text(open(edition, null), "aci")).isEqualTo(" \nFAKE-CODE 7");
        assertThat(text(open(edition, null, "aci", "FAKE note"), "aci")).isEqualTo("FAKE note");
        assertThat(text(open(edition, null, "aci", ""), "aci")).as("a note that somebody has emptied").isEmpty();
    }
}
