/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupPersister;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.commn.model.Provider;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the buttons of the pages of the measurement groups send, and where: a FAKE group with one type and one that is
 * outside. The names have the characters that end an attribute or begin a tag.
 */
@DisplayName("Pages of the measurement groups")
@Tag("integration")
@Tag("web")
class MeasurementGroupPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String AREA = "/carlos/encounter/oscarMeasurements/";
    private static final String GROUP = "FAKE \"vital\" & <i>signs</i>";
    private static final String HEIGHT = "FAKE Height \"cm\" <b>";
    private static final String WEIGHT = "FAKE Weight \"kg\" <b>";
    private static final String STYLE = "FAKE <b>.css";
    private static final String FILE = "FAKE \"one\" <b>.html";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void start() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        MeasurementGroupLoader groups = mock(MeasurementGroupLoader.class);
        when(groups.names()).thenReturn(List.of(GROUP, "FAKE other"));
        when(groups.typeNames()).thenReturn(List.of(HEIGHT, WEIGHT));
        when(groups.typeNamesOf(GROUP)).thenReturn(List.of(WEIGHT));
        when(groups.typeNamesOutside(GROUP)).thenReturn(List.of(HEIGHT));
        when(groups.decisionSupports()).thenReturn(List.of(FILE, "FAKE.two.html"));
        when(groups.decisionSupportOf("14")).thenReturn(FILE);
        MeasurementManager measurements = mock(MeasurementManager.class);
        when(measurements.findGroupId(GROUP)).thenReturn("13");
        when(measurements.findGroupId("FAKE other")).thenReturn("14");
        when(groups.styleSheets()).thenReturn(List.of(new EctStyleSheetBean(STYLE, 4)));
        server = JspRenderServer.builder(directory)
                .jsp(PAGES + "SelectMeasurementGroup.jsp", PAGES + "EditMeasurementGroup.jsp", PAGES + "AddMeasurementGroup.jsp",
                        PAGES + "DefineNewMeasurementGroup.jsp", PAGES + "EditMeasurementGroupStyle.jsp",
                        PAGES + "MeasurementGroupDSadd.jsp", PAGES + "MeasurementGroupDSremove.jsp",
                        PAGES + "MeasurementGroupDScomplete.jsp")
                .controller(MeasurementGroupController.class, () -> new MeasurementGroupController(groups,
                        mock(MeasurementGroupCreationService.class), mock(MeasurementGroupPersister.class),
                        measurements, new CarlosMeasurementGroupViewModelAssembler(groups)))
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
        return render(request, Map.of());
    }

    private static Document render(JspRenderServer.Request request, Map<String, Object> attributes) throws Exception {
        return request.render(setup -> {
            LoggedInInfo login = new LoggedInInfo();
            login.setLoggedInProvider(new Provider("999998"));
            LoggedInInfo.setLoggedInInfoIntoSession(setup.getSession(), login);
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
            attributes.forEach(setup::setAttribute);
        }).assertOk().document();
    }

    /** Where the form goes with the button of this text. */
    private static String target(Document page, String button) {
        Element pressed = page.select("form[method=post] input[type=submit], form[method=post] button[type=submit]").stream()
                .filter(element -> button.equals(element.is("input") ? element.val() : element.text()))
                .findFirst().orElseThrow();
        return pressed.hasAttr("formaction") ? pressed.attr("formaction") : page.selectFirst("form").attr("action");
    }

    private static List<String> offered(Document page, String field) {
        return page.select("form select[name=" + field + "] option").eachAttr("value");
    }

    private static List<String> texts(Document page, String field) {
        return page.select("form select[name=" + field + "] option").stream().map(Element::text).toList();
    }

    @Test
    void shouldGiveEachButtonItsAddress_inTheListOfGroups() throws Exception {
        Document page = render(server.open("/encounter/oscarMeasurements/SetupGroupList"));

        assertThat(offered(page, "selectedGroupName")).containsExactly(GROUP, "FAKE other");
        assertThat(texts(page, "selectedGroupName")).containsExactly(GROUP, "FAKE other");
        assertThat(target(page, "Modify Measurement Types")).isEqualTo(AREA + "SelectMeasurementGroupTypes");
        assertThat(target(page, "Modify Measurement Style")).isEqualTo(AREA + "SelectMeasurementGroupStyle");
        assertThat(target(page, "Modify Decision Support for Group")).isEqualTo(AREA + "SelectMeasurementGroupDecisionSupport");
        assertThat(target(page, "Delete")).isEqualTo(AREA + "DeleteMeasurementGroup");
        Element deleteButton = page.selectFirst("form input[type=submit][data-on-click]");
        assertThat(deleteButton).isNotNull();
        assertThat(deleteButton.attr("data-on-click")).isEqualTo("measurements.group.confirmDelete");
        assertThat(deleteButton.attr("data-confirm-prefix")).isEqualTo("Are you sure you want to delete ");
        assertThat(deleteButton.attr("data-confirm-suffix")).isEqualTo(" group?");
        assertThat(page.select("[onclick]")).isEmpty();
    }

    @Test
    void shouldSendTheGroupAndTheChosenTypes_whenAGroupIsEdited() throws Exception {
        Document page = render(server.open("/encounter/oscarMeasurements/SetupEditMeasurementGroup").parameter("groupName", GROUP));

        assertThat(page.select("form [name=groupName]").val()).isEqualTo(GROUP);
        assertThat(offered(page, "selectedAddTypes")).containsExactly(HEIGHT);
        assertThat(texts(page, "selectedAddTypes")).containsExactly(HEIGHT);
        assertThat(offered(page, "selectedDeleteTypes")).containsExactly(WEIGHT);
        assertThat(texts(page, "selectedDeleteTypes")).containsExactly(WEIGHT);
        assertThat(target(page, "Add")).isEqualTo(AREA + "EditMeasurementGroupAddTypes");
        assertThat(target(page, "Delete")).isEqualTo(AREA + "EditMeasurementGroupRemoveTypes");
    }

    @Test
    void shouldSendTheNewGroupWithItsStyleSheet_whenTypesAreChosen() throws Exception {
        String name = "FAKE vital signs, no. 2?";
        Document page = render(server.open("/encounter/oscarMeasurements/SetupAddMeasurementGroup").parameter("groupName", name)
                .parameter("styleSheet", "4"));

        assertThat(page.select("form [name=groupName]").val()).isEqualTo(name);
        assertThat(page.select("form [name=styleSheet]").val()).isEqualTo("4");
        assertThat(offered(page, "selectedAddTypes")).containsExactly(HEIGHT, WEIGHT);
        assertThat(target(page, "Add")).isEqualTo(AREA + "AddMeasurementGroup");
    }

    @Test
    void shouldOfferTheStyleSheets_forTheNewAndForTheExistingGroup() throws Exception {
        Document created = render(server.open("/encounter/oscarMeasurements/SetupStyleSheetList"));
        assertThat(offered(created, "styleSheet")).containsExactly("", "4");
        assertThat(texts(created, "styleSheet")).containsExactly("", STYLE);
        assertThat(target(created, "Continue")).isEqualTo(AREA + "DefineNewMeasurementGroup");

        Document existing = render(server.open("/encounter/oscarMeasurements/SelectMeasurementGroupStyle").post()
                .parameter("selectedGroupName", GROUP));
        assertThat(offered(existing, "styleSheet")).containsExactly("4");
        assertThat(texts(existing, "styleSheet")).containsExactly(STYLE);
        assertThat(existing.select("form [name=groupName]").val()).isEqualTo(GROUP);
        assertThat(target(existing, "OK")).isEqualTo(AREA + "EditMeasurementStyle");
    }

    @Test
    void shouldOfferTheFilesOfTheClinic_toAGroupWithoutDecisionSupport() throws Exception {
        Document page = render(server.open("/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport").post()
                .parameter("selectedGroupName", GROUP));

        assertThat(offered(page, "htmlName")).containsExactly("-1", FILE, "FAKE.two.html");
        assertThat(texts(page, "htmlName")).containsExactly("Select Decision Support", "FAKE \"one\" <b>", "FAKE.two");
        assertThat(page.select("form [name=groupName]").val()).isEqualTo(GROUP);
        assertThat(target(page, "Add")).isEqualTo(AREA + "MeasurementGroupDecisionSupportAdd");
    }

    /** The address alone says that the decision support goes, so no other button may send the form. */
    @Test
    void shouldRemoveTheDecisionSupport_byTheButtonRemoveOnly() throws Exception {
        Document page = render(server.open("/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport").post()
                .parameter("selectedGroupName", "FAKE other"));

        assertThat(page.select("form strong").eachText()).containsExactly("FAKE other", "FAKE \"one\" <b>");
        assertThat(page.select("form [name=groupName]").val()).isEqualTo("FAKE other");
        assertThat(target(page, "Remove")).isEqualTo(AREA + "MeasurementGroupDecisionSupportRemove");
        assertThat(page.select("form button:not([type=button])").eachText()).containsExactly("Remove");
    }

    @Test
    void shouldSayWhatWasDone_onTheLastPage() throws Exception {
        String last = PAGES + "MeasurementGroupDScomplete.jsp";

        assertThat(render(server.request(last),
                Map.of("page", new CarlosMeasurementGroupViewModel.DsComplete("added"))).text())
                .contains("successfully added");
        assertThat(render(server.request(last),
                Map.of("page", new CarlosMeasurementGroupViewModel.DsComplete(null))).text())
                .contains("was not changed").doesNotContain("Success");
    }
}
