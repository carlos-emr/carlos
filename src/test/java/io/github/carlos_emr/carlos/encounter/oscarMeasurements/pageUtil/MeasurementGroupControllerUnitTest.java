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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctStyleSheetBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupCreationService.Outcome;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupLoader;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.service.MeasurementGroupPersister;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The FAKE group has the id 14; its clinic has two files for decision support and one style sheet. */
@Tag("unit")
@Tag("measurement")
@DisplayName("Measurement groups")
class MeasurementGroupControllerUnitTest {

    private static final String AREA = "/encounter/oscarMeasurements/";
    private static final String PAGES = "/WEB-INF/jsp/encounter/oscarMeasurements/";
    private static final String GROUP = "FAKE Synthetic vitals";
    private static final String GROUP_IN_ADDRESS = "FAKE+Synthetic+vitals";
    private static final String TAKEN = "The Group Name " + GROUP + " already exists";

    private final MeasurementGroupLoader groups = mock(MeasurementGroupLoader.class);
    private final MeasurementGroupCreationService creation = mock(MeasurementGroupCreationService.class);
    private final MeasurementGroupPersister persister = mock(MeasurementGroupPersister.class);
    private final MeasurementManager measurements = mock(MeasurementManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void open() {
        grant("_admin.measurements", true);
        when(measurements.findGroupId(GROUP)).thenReturn("14");
        when(groups.decisionSupports()).thenReturn(List.of("FAKE.html", "FAKE2.html"));
        when(groups.styleSheets()).thenReturn(List.of(new EctStyleSheetBean("FAKE.css", 4)));
        when(groups.typeNames()).thenReturn(List.of("FAKE Height", "FAKE Weight"));
        pages = PageServletFixture.with(rights, MeasurementGroupController.class,
                () -> new MeasurementGroupController(groups, creation, persister, measurements,
                        new CarlosMeasurementGroupViewModelAssembler(groups)));
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, boolean granted) {
        when(rights.hasPrivilege(any(), eq(object), eq("w"), isNull())).thenReturn(granted);
    }

    /** @param parameters name and value in turn; a value that is null is not sent */
    private MockHttpServletResponse send(String method, String address, String... parameters) throws Exception {
        request = pages.signedIn(method, AREA + address);
        for (int i = 0; i < parameters.length; i += 2) {
            if (parameters[i + 1] != null) {
                request.addParameter(parameters[i], parameters[i + 1]);
            }
        }
        MockHttpServletResponse response = pages.send(request);
        assertThat(request.getSession().getAttribute("groupName")).as("another window has its own group").isNull();
        return response;
    }

    private void assertNothingChanged() {
        verifyNoInteractions(persister);
        verify(creation, never()).create(any(), anyInt(), any());
        verify(measurements, never()).addMeasurementGroupDS(any(), any());
        verify(measurements, never()).removeMeasurementGroupDS(any());
    }

    // Rights and methods

    @ParameterizedTest
    @ValueSource(strings = {"DefineNewMeasurementGroup", "AddMeasurementGroup", "EditMeasurementGroupAddTypes",
        "EditMeasurementGroupRemoveTypes", "SelectMeasurementGroupTypes", "SelectMeasurementGroupStyle",
        "SelectMeasurementGroupDecisionSupport", "DeleteMeasurementGroup", "MeasurementGroupDecisionSupportAdd",
        "MeasurementGroupDecisionSupportRemove"})
    void shouldAnswerPostOnly_forAButton(String address) throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            MockHttpServletResponse response = send(method, address, "groupName", GROUP, "selectedGroupName", GROUP,
                    "selectedAddTypes", "FAKE Weight", "selectedDeleteTypes", "FAKE Weight", "htmlName", "FAKE.html");
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).contains("POST").doesNotContain("GET");
        }
        verifyNoInteractions(groups, creation, persister, measurements);
    }

    @ParameterizedTest
    @CsvSource({"GET,SetupGroupList", "GET,SetupStyleSheetList", "GET,SetupAddMeasurementGroup",
        "GET,SetupEditMeasurementGroup", "POST,DefineNewMeasurementGroup", "POST,AddMeasurementGroup",
        "POST,EditMeasurementGroupAddTypes", "POST,EditMeasurementGroupRemoveTypes", "POST,SelectMeasurementGroupTypes",
        "POST,SelectMeasurementGroupStyle", "POST,SelectMeasurementGroupDecisionSupport", "POST,DeleteMeasurementGroup",
        "POST,MeasurementGroupDecisionSupportAdd", "POST,MeasurementGroupDecisionSupportRemove"})
    void shouldRefuse_withoutARightToWrite(String method, String address) throws Exception {
        grant("_admin.measurements", false);
        assertThat(send(method, address, "groupName", GROUP, "selectedGroupName", GROUP).getStatus()).isEqualTo(403);
        verifyNoInteractions(groups, creation, persister, measurements);
    }

    @Test
    void shouldAskForTheRightOfTheMeasurements_forDecisionSupport() throws Exception {
        grant("_admin.measurements", false);
        grant("_admin", true);
        assertThat(send("GET", "SetupGroupList").getStatus()).isEqualTo(200);
        assertThat(send("POST", "MeasurementGroupDecisionSupportAdd", "groupName", GROUP, "htmlName", "FAKE.html")
                .getStatus()).isEqualTo(403);
        assertThat(send("POST", "MeasurementGroupDecisionSupportRemove", "groupName", GROUP).getStatus()).isEqualTo(403);
        assertNothingChanged();
    }

    // Names

    static Stream<String[]> requestsWithAGroup() {
        return Stream.of(new String[][] {
            {"GET", "SetupEditMeasurementGroup", "groupName"}, {"POST", "EditMeasurementGroupAddTypes", "groupName"},
            {"POST", "EditMeasurementGroupRemoveTypes", "groupName"},
            {"POST", "SelectMeasurementGroupTypes", "selectedGroupName"},
            {"POST", "SelectMeasurementGroupStyle", "selectedGroupName"},
            {"POST", "SelectMeasurementGroupDecisionSupport", "selectedGroupName"},
            {"POST", "DeleteMeasurementGroup", "selectedGroupName"},
            {"GET", "SetupAddMeasurementGroup", "groupName"}, {"POST", "AddMeasurementGroup", "groupName"},
            {"POST", "MeasurementGroupDecisionSupportAdd", "groupName"},
            {"POST", "MeasurementGroupDecisionSupportRemove", "groupName"}});
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"    ", "Lab\nvalue", "Tab\tname"})
    void shouldRefuseAName_thatNoGroupCanHave(String name) throws Exception {
        for (String[] asked : requestsWithAGroup().toList()) {
            assertThat(send(asked[0], asked[1], asked[2], name, "selectedAddTypes", "FAKE Weight",
                    "selectedDeleteTypes", "FAKE Weight", "htmlName", "FAKE.html").getStatus())
                    .as(asked[1]).isEqualTo(400);
        }
        assertNothingChanged();
        verifyNoInteractions(groups);
    }

    @Test
    void shouldRefuseALongName_atEveryAddress() throws Exception {
        shouldRefuseAName_thatNoGroupCanHave("A".repeat(101));
    }

    // A new group

    @Test
    void shouldOfferTheStyleSheets_forANewGroup() throws Exception {
        assertThat(send("GET", "SetupStyleSheetList").getForwardedUrl()).isEqualTo(PAGES + "DefineNewMeasurementGroup.jsp");
        CarlosMeasurementGroupViewModel.DefineGroup page =
                (CarlosMeasurementGroupViewModel.DefineGroup) request.getAttribute("page");
        assertThat(page.allStyleSheets()).isEqualTo(groups.styleSheets());
    }

    @ParameterizedTest
    @CsvSource({"4,4", "'',0", "abc,0", ",0"})
    void shouldGoOnToTheTypesWithoutStoring_whenTheNameIsNew(String chosen, int styleSheet) throws Exception {
        assertThat(send("POST", "DefineNewMeasurementGroup", "groupName", GROUP, "styleSheet", chosen).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupAddMeasurementGroup?groupName=" + GROUP_IN_ADDRESS
                        + "&styleSheet=" + styleSheet);
        verify(creation).groupExists(GROUP);
        assertNothingChanged();
    }

    @Test
    void shouldReportTheDuplicate_whenTheNameIsAlreadyDefined() throws Exception {
        when(creation.groupExists(GROUP)).thenReturn(true);
        assertThat(send("POST", "DefineNewMeasurementGroup", "groupName", GROUP).getForwardedUrl())
                .isEqualTo(PAGES + "DefineNewMeasurementGroup.jsp");
        assertThat(errors()).isEqualTo(List.of(TAKEN));
        assertThat(request.getAttribute("page")).as("the form can be sent again").isNotNull();
        assertNothingChanged();
    }

    /** The page encodes the message, so the name goes into it as it was typed; a missing one leaves its place empty. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Tab\tname", "Vitals-BP", "<b>x</b>"})
    void shouldReportAnInvalidName_beforeLookingItUp(String name) throws Exception {
        assertThat(send("POST", "DefineNewMeasurementGroup", "groupName", name).getForwardedUrl())
                .isEqualTo(PAGES + "DefineNewMeasurementGroup.jsp");
        assertThat(errors()).isEqualTo(List.of((name == null ? "" : name) + " is invalid"));
        verifyNoInteractions(creation);
    }

    @Test
    void shouldOfferAllTypes_forANewGroup() throws Exception {
        assertThat(send("GET", "SetupAddMeasurementGroup", "groupName", GROUP, "styleSheet", "4").getForwardedUrl())
                .isEqualTo(PAGES + "AddMeasurementGroup.jsp");
        CarlosMeasurementGroupViewModel.AddGroup page =
                (CarlosMeasurementGroupViewModel.AddGroup) request.getAttribute("page");
        assertThat(page.groupName()).isEqualTo(GROUP);
        assertThat(page.styleSheet()).isEqualTo(4);
        assertThat(page.allTypeDisplayNames()).isEqualTo(List.of("FAKE Height", "FAKE Weight"));
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"<b>x</b>", "Vitals-BP"})
    void shouldRefuseANewName_thatTheFirstStepWouldNotAccept(String name) throws Exception {
        assertThat(send("GET", "SetupAddMeasurementGroup", "groupName", name).getStatus()).isEqualTo(400);
        assertThat(send("POST", "AddMeasurementGroup", "groupName", name, "selectedAddTypes", "FAKE Weight").getStatus())
                .isEqualTo(400);
        verifyNoInteractions(creation);
    }

    @Test
    void shouldStoreTheNewGroupWithItsTypesAndShowIt_whenTypesAreChosen() throws Exception {
        when(creation.create(any(), anyInt(), any())).thenReturn(Outcome.CREATED);
        assertThat(send("POST", "AddMeasurementGroup", "groupName", GROUP, "styleSheet", "4",
                "selectedAddTypes", "FAKE Weight, sitting", "selectedAddTypes", "FAKE Height").getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupEditMeasurementGroup?groupName=" + GROUP_IN_ADDRESS);
        verify(creation).create(GROUP, 4, List.of("FAKE Weight, sitting", "FAKE Height"));
    }

    @ParameterizedTest
    @CsvSource({"NO_TYPES,Select at least one measurement type to create the group " + GROUP + ".",
        "DUPLICATE_NAME," + TAKEN})
    void shouldShowTheTypesAgainWithTheReason_whenNothingWasStored(Outcome outcome, String reason) throws Exception {
        when(creation.create(GROUP, 4, List.of())).thenReturn(outcome);
        assertThat(send("POST", "AddMeasurementGroup", "groupName", GROUP, "styleSheet", "4").getForwardedUrl())
                .isEqualTo(PAGES + "AddMeasurementGroup.jsp");
        assertThat(errors()).isEqualTo(List.of(reason));
        CarlosMeasurementGroupViewModel.AddGroup page =
                (CarlosMeasurementGroupViewModel.AddGroup) request.getAttribute("page");
        assertThat(page.groupName()).isEqualTo(GROUP);
        assertThat(page.styleSheet()).isEqualTo(4);
        assertThat(page.allTypeDisplayNames()).hasSize(2);
    }

    // An existing group

    @Test
    void shouldListTheGroups_toChooseFrom() throws Exception {
        when(groups.names()).thenReturn(List.of(GROUP));
        assertThat(send("GET", "SetupGroupList").getForwardedUrl()).isEqualTo(PAGES + "SelectMeasurementGroup.jsp");
        CarlosMeasurementGroupViewModel.GroupList page =
                (CarlosMeasurementGroupViewModel.GroupList) request.getAttribute("page");
        assertThat(page.groups()).isEqualTo(List.of(GROUP));
    }

    @Test
    void shouldShowTheTypesInsideAndOutside_ofTheGroup() throws Exception {
        when(groups.typeNamesOf(GROUP)).thenReturn(List.of("FAKE Weight"));
        when(groups.typeNamesOutside(GROUP)).thenReturn(List.of("FAKE Height"));
        assertThat(send("GET", "SetupEditMeasurementGroup", "groupName", GROUP).getForwardedUrl())
                .isEqualTo(PAGES + "EditMeasurementGroup.jsp");
        CarlosMeasurementGroupViewModel.EditGroup page =
                (CarlosMeasurementGroupViewModel.EditGroup) request.getAttribute("page");
        assertThat(page.groupName()).isEqualTo(GROUP);
        assertThat(page.existingTypeDisplayNames()).isEqualTo(List.of("FAKE Weight"));
        assertThat(page.allTypeDisplayNames()).isEqualTo(List.of("FAKE Height"));
    }

    @Test
    void shouldAddTheChosenTypes_toThePostedGroup() throws Exception {
        assertThat(send("POST", "EditMeasurementGroupAddTypes", "groupName", GROUP, "selectedAddTypes", "FAKE Weight, sitting",
                "selectedDeleteTypes", "FAKE Height").getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupEditMeasurementGroup?groupName=" + GROUP_IN_ADDRESS);
        verify(persister).addTypes(GROUP, List.of("FAKE Weight, sitting"));
        verify(persister, never()).removeTypes(any(), any());
    }

    @Test
    void shouldRemoveTheChosenTypes_fromThePostedGroup() throws Exception {
        assertThat(send("POST", "EditMeasurementGroupRemoveTypes", "groupName", GROUP, "selectedAddTypes", "FAKE Weight",
                "selectedDeleteTypes", "FAKE Height").getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupEditMeasurementGroup?groupName=" + GROUP_IN_ADDRESS);
        verify(persister).removeTypes(GROUP, List.of("FAKE Height"));
        verify(persister, never()).addTypes(any(), any());
    }

    @Test
    void shouldShowTheGroup_whenItsTypesAreToBeChanged() throws Exception {
        assertThat(send("POST", "SelectMeasurementGroupTypes", "selectedGroupName", GROUP).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupEditMeasurementGroup?groupName=" + GROUP_IN_ADDRESS);
        assertNothingChanged();
    }

    @Test
    void shouldShowTheStyleSheets_whenTheStyleIsToBeChanged() throws Exception {
        when(groups.styleSheetOf(GROUP)).thenReturn("FAKE.css");
        assertThat(send("POST", "SelectMeasurementGroupStyle", "selectedGroupName", GROUP).getForwardedUrl())
                .isEqualTo(PAGES + "EditMeasurementGroupStyle.jsp");
        CarlosMeasurementGroupViewModel.StyleGroup page =
                (CarlosMeasurementGroupViewModel.StyleGroup) request.getAttribute("page");
        assertThat(page.groupName()).isEqualTo(GROUP);
        assertThat(page.css()).isEqualTo("FAKE.css");
        assertThat(page.allStyleSheets()).isEqualTo(groups.styleSheets());
        assertNothingChanged();
    }

    @Test
    void shouldDeleteTheGroupAndShowTheOthers_whenDeleteIsPosted() throws Exception {
        assertThat(send("POST", "DeleteMeasurementGroup", "selectedGroupName", GROUP).getRedirectedUrl())
                .isEqualTo("/carlos/encounter/oscarMeasurements/SetupGroupList");
        verify(persister).delete(GROUP);
    }

    // Decision support

    @ParameterizedTest
    @CsvSource({"false,MeasurementGroupDSadd", "true,MeasurementGroupDSremove"})
    void shouldOfferToAddOrToRemove_byWhatTheGroupHas(boolean present, String page) throws Exception {
        when(groups.decisionSupportOf("14")).thenReturn(present ? "FAKE.html" : null);
        assertThat(send("POST", "SelectMeasurementGroupDecisionSupport", "selectedGroupName", GROUP).getForwardedUrl())
                .isEqualTo(PAGES + page + ".jsp");
        if (present) {
            CarlosMeasurementGroupViewModel.DsRemove remove =
                    (CarlosMeasurementGroupViewModel.DsRemove) request.getAttribute("page");
            assertThat(remove.groupName()).isEqualTo(GROUP);
            assertThat(remove.displayName()).isEqualTo("FAKE");
        } else {
            CarlosMeasurementGroupViewModel.DsAdd add =
                    (CarlosMeasurementGroupViewModel.DsAdd) request.getAttribute("page");
            assertThat(add.groupName()).isEqualTo(GROUP);
            assertThat(add.decisionSupports()).containsExactly(
                    new CarlosMeasurementGroupViewModel.DecisionSupportOption("FAKE.html", "FAKE"),
                    new CarlosMeasurementGroupViewModel.DecisionSupportOption("FAKE2.html", "FAKE2"));
        }
        assertNothingChanged();
    }

    @Test
    void shouldAddTheChosenDecisionSupport_toThePostedGroup() throws Exception {
        assertThat(send("POST", "MeasurementGroupDecisionSupportAdd", "groupName", GROUP, "htmlName", "FAKE.html")
                .getForwardedUrl()).isEqualTo(PAGES + "MeasurementGroupDScomplete.jsp");
        verify(measurements).addMeasurementGroupDS(GROUP, "FAKE.html");
        CarlosMeasurementGroupViewModel.DsComplete page =
                (CarlosMeasurementGroupViewModel.DsComplete) request.getAttribute("page");
        assertThat(page.dsState()).isEqualTo("added");
    }

    @Test
    void shouldRemoveTheDecisionSupport_ofThePostedGroup() throws Exception {
        assertThat(send("POST", "MeasurementGroupDecisionSupportRemove", "groupName", GROUP).getForwardedUrl())
                .isEqualTo(PAGES + "MeasurementGroupDScomplete.jsp");
        verify(measurements).removeMeasurementGroupDS("mgroup.ds.html.14");
        CarlosMeasurementGroupViewModel.DsComplete page =
                (CarlosMeasurementGroupViewModel.DsComplete) request.getAttribute("page");
        assertThat(page.dsState()).isEqualTo("removed");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"-1", " ", "FAKE-not-listed.html", "../FAKE.html"})
    void shouldAddNothing_unlessAListedFileWasChosen(String htmlName) throws Exception {
        assertThat(send("POST", "MeasurementGroupDecisionSupportAdd", "groupName", GROUP, "htmlName", htmlName)
                .getStatus()).isEqualTo(400);
        assertNothingChanged();
    }

    @Test
    void shouldChangeNoDecisionSupport_whenTheGroupIsGone() throws Exception {
        String gone = "FAKE deleted group";
        assertThat(send("POST", "MeasurementGroupDecisionSupportAdd", "groupName", gone, "htmlName", "FAKE.html")
                .getStatus()).isEqualTo(400);
        assertThat(send("POST", "MeasurementGroupDecisionSupportRemove", "groupName", gone).getStatus()).isEqualTo(400);
        assertNothingChanged();
    }

    private Object errors() {
        return request.getAttribute("actionErrors");
    }
}
