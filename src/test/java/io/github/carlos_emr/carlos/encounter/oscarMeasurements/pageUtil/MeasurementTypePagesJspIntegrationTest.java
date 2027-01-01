/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypeLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementTypePersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The names of these FAKE types have the characters that end an attribute or begin a tag. */
@DisplayName("Pages of the types of measurements")
@Tag("integration")
@Tag("web")
class MeasurementTypePagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String AREA = "/encounter/oscarMeasurements/";
    private static final String WEIGHT = "FAKE Weight \"kg\" <b>";
    private static final String RULE = "FAKE Numeric <b>0 to 300</b>";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        MeasurementTypeLoader types = mock(MeasurementTypeLoader.class);
        when(types.all()).thenReturn(List.of(
                new EctMeasurementTypesBean(3, "FAKE WT&1", WEIGHT, "FAKE <i>weight</i>", "in kg <u>", RULE),
                new EctMeasurementTypesBean(8, "FAKEBP", "FAKE Pressure", "FAKE pressure", "sitting", "Blood pressure")));
        when(types.names()).thenReturn(List.of("FAKE Pressure", WEIGHT));
        when(types.rules()).thenReturn(List.of(new EctValidationsBean("Blood pressure", 9), new EctValidationsBean(RULE, 4)));
        server = JspRenderServer.builder(directory)
                .jsp(PAGES + "DisplayMeasurementTypes.jsp", PAGES + "AddMeasurementType.jsp",
                        PAGES + "AddMeasuringInstruction.jsp")
                .controller(MeasurementTypeController.class,
                        () -> new MeasurementTypeController(types, mock(MeasurementTypePersister.class)))
                .grantRole("admin", "x", rights)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    private static List<String> offered(Document page, String field) {
        return page.select("form select[name=" + field + "] option").stream()
                .map(option -> option.val() + "=" + option.text()).toList();
    }

    /** The editor for eForms takes the codes of the types out of these links. */
    @Test
    void shouldShowEachTypeInARowWithItsBox_inTheListOfTypes() throws Exception {
        Document page = render(server.open(AREA + "SetupDisplayMeasurementTypes"));

        assertThat(page.select("tr.data").stream().map(row -> row.select("td").eachText().stream().limit(5).toList()))
                .containsExactly(List.of("FAKE WT&1", WEIGHT, "FAKE <i>weight</i>", "in kg <u>", RULE),
                        List.of("FAKEBP", "FAKE Pressure", "FAKE pressure", "sitting", "Blood pressure"));
        assertThat(page.select("tr.data input[type=checkbox][name=deleteCheckbox]").eachAttr("value")).containsExactly("3", "8");
        assertThat(page.select("tr.data a").first().attr("href"))
                .isEqualTo("/carlos/encounter/oscarMeasurements/ViewExportMeasurement?mType=FAKE+WT%261");
        Element form = page.selectFirst("form");
        assertThat(form.attr("method")).isEqualTo("post");
        assertThat(form.attr("action")).isEqualTo("/carlos/encounter/oscarMeasurements/DeleteMeasurementTypes");
        assertThat(page.select(".action-errors")).isEmpty();
    }

    @Test
    void shouldOfferTheRules_forANewType() throws Exception {
        Document page = render(server.open(AREA + "SetupAddMeasurementType"));

        assertThat(offered(page, "validation")).containsExactly("9=Blood pressure", "4=" + RULE);
        assertThat(page.select("form[method=post]").attr("action"))
                .isEqualTo("/carlos/encounter/oscarMeasurements/AddMeasurementType");
        assertThat(page.select("form input[type=text]").eachAttr("name"))
                .containsExactly("type", "typeDesc", "typeDisplayName", "measuringInstrc");
        assertThat(page.select(".action-errors, .actionMessage")).isEmpty();
    }

    @Test
    void shouldSayWhatIsWrongAndOfferTheRulesAgain_whenATypeIsRefused() throws Exception {
        Document page = render(server.open(AREA + "AddMeasurementType").post().parameter("type", "FAKE")
                .parameter("typeDesc", "FAKE <b>text</b>").parameter("typeDisplayName", "FAKE").parameter("validation", "4"));

        assertThat(page.select(".action-errors li").eachText())
                .containsExactly("Type Description is invalid");
        assertThat(page.select(".action-errors").text()).doesNotContain("FAKE <b>text</b>");
        assertThat(page.select(".actionMessage")).isEmpty();
        assertThat(offered(page, "validation")).hasSize(2);
    }

    @Test
    void shouldOfferTheTypesByTheirNames_forANewInstruction() throws Exception {
        Document page = render(server.open(AREA + "SetupAddMeasuringInstruction"));

        assertThat(offered(page, "typeDisplayName")).containsExactly("FAKE Pressure=FAKE Pressure", WEIGHT + "=" + WEIGHT);
        assertThat(offered(page, "validation")).containsExactly("9=Blood pressure", "4=" + RULE);
        assertThat(page.select("form[method=post]").attr("action"))
                .isEqualTo("/carlos/encounter/oscarMeasurements/AddMeasuringInstruction");
    }

    @Test
    void shouldSayWhatIsMissingAndOfferTheTypesAgain_whenAnInstructionIsRefused() throws Exception {
        Document page = render(server.open(AREA + "AddMeasuringInstruction").post().parameter("typeDisplayName", WEIGHT));

        assertThat(page.select(".action-errors li").eachText())
                .containsExactly("Measuring Instruction is required");
        assertThat(offered(page, "typeDisplayName")).hasSize(2);
    }
}
