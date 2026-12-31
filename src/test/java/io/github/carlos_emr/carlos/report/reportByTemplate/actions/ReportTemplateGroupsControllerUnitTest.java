/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.managers.RBTGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObjectGeneric;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The page of the template groups, together with the manager that checks the names. */
@Tag("unit")
@Tag("report")
@Tag("security")
class ReportTemplateGroupsControllerUnitTest {

    private static final String BASE = "/oscarReport/reportByTemplate/";
    private static final String CREATE = "actions/addGroup";
    private static final String ADD = "actions/rbtAddToGroup";
    private static final String GROUPS_PAGE = "/WEB-INF/jsp/oscarReport/reportByTemplate/templateGroups.jsp";

    private final RBTGroupDao groups = mock(RBTGroupDao.class);
    private final ReportManager templates = mock(ReportManager.class);
    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportTemplateGroupsController controller =
            new ReportTemplateGroupsController(new RBTGroupManager(groups, rights), templates, rights);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, ReportTemplateGroupsController.class, () -> controller);
        when(rights.hasPrivilege(any(), anyString(), anyString(), isNull())).thenReturn(true);
        when(groups.getGroupNames()).thenReturn(List.of("Clinic"));
        when(groups.findByGroupNameForUpdate(anyString())).thenReturn(List.of(member(0)));
        when(templates.getReportTemplatesNoParam()).thenReturn(new ArrayList<>(List.of(template("12"), template("11"), template("13"))));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {CREATE, ADD, "actions/remFromGroup", "actions/delGroup"})
    void shouldRejectNonPostRequests_beforeAnyRightOrRowIsRead(String operation) throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT")) {
            MockHttpServletResponse response = send(method, operation, "groupName", "FAKE-RBT-GROUP", "tid", "15");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(rights, groups, templates);
    }

    /** Reading reports and administering are two rights; the groups need both. */
    @ParameterizedTest
    @CsvSource({"GET,rbtGroup,_report,r", "GET,actions/tempInGroup,_report,r", "POST,actions/addGroup,_report,r",
            "POST,actions/rbtAddToGroup,_report,r", "POST,actions/remFromGroup,_report,r", "POST,actions/delGroup,_report,r",
            "GET,rbtGroup,_admin,r", "GET,actions/tempInGroup,_admin,r", "POST,actions/addGroup,_admin,w",
            "POST,actions/rbtAddToGroup,_admin,w", "POST,actions/remFromGroup,_admin,w", "POST,actions/delGroup,_admin,w"})
    void shouldRefuseTheUser_withoutOneOfTheTwoRights(String method, String operation, String object, String level)
            throws Exception {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(false);

        // A name that would be refused: the right is asked first.
        MockHttpServletResponse response = send(method, operation, "groupName", "bad\nname", "tid", "15");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(request.getAttribute("errormsg")).isNull();
        verifyNoInteractions(groups);
    }

    @Test
    void shouldDeclareTheRightToAdminister_forEveryOperation() {
        DeclaredRights.assertNeeds(controller, "showGroups", "r", "_admin");
        DeclaredRights.assertNeeds(controller, "showGroup", "r", "_admin");
        for (String change : List.of("create", "delete", "addTemplates", "removeTemplate")) {
            DeclaredRights.assertNeeds(controller, change, "w", "_admin");
        }
    }

    @Test
    void shouldListTheGroups_forAReaderWhoAdministers() throws Exception {
        assertThat(send("GET", "rbtGroup").getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("rbtGroups")).isEqualTo(List.of("Clinic"));
        assertThat(request.getAttribute("templatesInGroup")).isNull();
    }

    @Test
    void shouldOfferTheTemplatesOutsideOfTheGroup_onThePageOfAGroup() throws Exception {
        List<RBTGroup> members = List.of(member(0), member(12));
        when(groups.getByGroupName("Clinic")).thenReturn(members);

        assertThat(send("GET", "actions/tempInGroup", "groupName", "Clinic").getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("templatesInGroup")).isEqualTo(members);
        assertThat(request.getAttribute("templates")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsOnlyKeys(11, 12, 13);
        assertThat((Iterable<?>) request.getAttribute("templatesNotInGroup")).extracting("templateId").asList()
                .containsExactly("11", "13");
    }

    @Test
    void shouldCreateAGroup_whenAuthorizedPostSubmitted() throws Exception {
        assertThat(send("POST", CREATE, "groupName", "FAKE-RBT-GROUP").getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(stored()).containsExactly("FAKE-RBT-GROUP|0");
        assertThat(request.getAttribute("rbtGroups")).isEqualTo(List.of("Clinic"));
    }

    @Test
    void shouldAddEveryMarkedTemplate_whenAuthorizedPostSubmitted() throws Exception {
        assertThat(send("POST", ADD, "groupName", "FAKE-RBT-GROUP", "tid", "15", "tid", "16").getForwardedUrl())
                .isEqualTo(GROUPS_PAGE);

        assertThat(stored()).containsExactly("FAKE-RBT-GROUP|15", "FAKE-RBT-GROUP|16");
        verify(groups).getByGroupName("FAKE-RBT-GROUP");
    }

    @Test
    void shouldRemoveATemplateAndAGroup_whenAuthorizedPostSubmitted() throws Exception {
        assertThat(send("POST", "actions/remFromGroup", "groupName", "FAKE-RBT-GROUP", "tid", "15").getForwardedUrl())
                .isEqualTo(GROUPS_PAGE);
        verify(groups).deleteByNameAndTemplateId("FAKE-RBT-GROUP", 15);
        verify(groups).getByGroupName("FAKE-RBT-GROUP");

        assertThat(send("POST", "actions/delGroup", "groupName", "FAKE-RBT-GROUP").getForwardedUrl()).isEqualTo(GROUPS_PAGE);
        verify(groups).deleteByName("FAKE-RBT-GROUP");
        assertThat(request.getAttribute("rbtGroups")).isEqualTo(List.of("Clinic"));
    }

    static Stream<Arguments> invalidNames() {
        return Stream.of(CREATE, ADD).flatMap(operation -> Stream.of(
                Arguments.of(operation, null, "Report by Template group name is required"),
                Arguments.of(operation, " \u00a0 ", "Report by Template group name is required"),
                Arguments.of(operation, "a".repeat(256), "Report by Template group name exceeds 255 characters"),
                Arguments.of(operation, "bad\nname", "Report by Template group name contains control characters")));
    }

    @ParameterizedTest
    @MethodSource("invalidNames")
    void shouldReturnValidationMessage_forInvalidGroupNames(String operation, String name, String message) throws Exception {
        String[] fields = name == null ? new String[]{"tid", "11", "tid", "12"}
                : new String[]{"tid", "11", "tid", "12", "groupName", name};

        assertThat(send("POST", operation, fields).getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("errormsg")).isEqualTo(message);
        assertThat(request.getAttribute("rbtGroups")).isEqualTo(List.of("Clinic"));
        verify(groups, never()).persist(any(RBTGroup.class));
    }

    @Test
    void shouldReturnDuplicateMessage_forAnExistingGroup() throws Exception {
        when(groups.getByGroupName("Strase")).thenReturn(List.of(new RBTGroup()));

        assertThat(send("POST", CREATE, "groupName", "Strase").getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("errormsg"))
                .isEqualTo("A Report by Template group with this name already exists");
        verify(groups, never()).persist(any(RBTGroup.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {CREATE, ADD})
    void shouldPersistValidNames_withoutAMessage(String operation) throws Exception {
        if (ADD.equals(operation)) {
            when(groups.getByGroupName("Clinic O'Brien")).thenReturn(List.of(member(0)));
        }
        assertThat(send("POST", operation, "groupName", "Clinic O'Brien", "tid", "11", "tid", "12").getStatus()).isEqualTo(200);

        assertThat(request.getAttribute("errormsg")).isNull();
        verify(groups, times(CREATE.equals(operation) ? 1 : 2)).persist(any(RBTGroup.class));
    }

    /** Only the sentences of the manager are for the page; anything else is a failure. */
    @ParameterizedTest
    @ValueSource(strings = {CREATE, ADD})
    void shouldPropagateUnexpectedFailures_forValidNames(String operation) {
        for (RuntimeException failure : List.of(new IllegalStateException("synthetic database refusal"),
                new IllegalArgumentException("synthetic persistence argument failure"))) {
            doThrow(failure).when(groups).persist(any(RBTGroup.class));
            ExtendedModelMap model = new ExtendedModelMap();
            LoggedInInfo user = mock(LoggedInInfo.class);

            assertThatThrownBy(() -> {
                if (CREATE.equals(operation)) {
                    controller.create("Clinic", user, model);
                } else {
                    controller.addTemplates("Clinic", List.of(11), user, model);
                }
            }).isSameAs(failure);
            assertThat(model).isEmpty();
        }
    }

    @Test
    void shouldShowTheGroup_whenNoTemplateIsMarked() throws Exception {
        List<RBTGroup> members = List.of(member(0));
        when(groups.getByGroupName("Clinic")).thenReturn(members);

        assertThat(send("POST", ADD, "groupName", "Clinic").getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("templatesInGroup")).isEqualTo(members);
        assertThat(request.getAttribute("errormsg")).isNull();
        verify(groups, never()).persist(any(RBTGroup.class));
    }

    @Test
    void shouldShowTheListOfTheGroups_whenTheGroupHasBeenDeleted() throws Exception {
        when(groups.findByGroupNameForUpdate("Yesterday")).thenReturn(List.of());

        for (String[] request : List.of(new String[]{"GET", "actions/tempInGroup"}, new String[]{"POST", ADD})) {
            assertThat(send(request[0], request[1], "groupName", "Yesterday", "tid", "11").getForwardedUrl())
                    .isEqualTo(GROUPS_PAGE);
            assertThat(this.request.getAttribute("errormsg")).isEqualTo("This Report by Template group no longer exists");
            assertThat(this.request.getAttribute("rbtGroups")).isEqualTo(List.of("Clinic"));
        }
        verify(groups, never()).persist(any(RBTGroup.class));
    }

    @ParameterizedTest
    @CsvSource({ADD + ",invalid,", ADD + ",11,invalid", "actions/remFromGroup,invalid,", "actions/remFromGroup,,"})
    void shouldRefuseAMalformedNumber_beforeAnyRowChanges(String operation, String first, String second) throws Exception {
        String[] fields = second == null ? first == null ? new String[]{"groupName", "Clinic"}
                : new String[]{"groupName", "Clinic", "tid", first}
                : new String[]{"groupName", "Clinic", "tid", first, "tid", second};

        assertThat(send("POST", operation, fields).getStatus()).isEqualTo(400);

        assertThat(request.getAttribute("errormsg")).isNull();
        verifyNoInteractions(groups);
    }

    /** Zero is the row of the group itself. */
    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", ""})
    void shouldPersistNoMembership_whenALaterSelectedIdentifierIsNotPositive(String invalid) throws Exception {
        assertThat(send("POST", ADD, "groupName", "Clinic", "tid", "11", "tid", invalid).getForwardedUrl()).isEqualTo(GROUPS_PAGE);

        assertThat(request.getAttribute("errormsg"))
                .isEqualTo("Report by Template template IDs must be positive");
        verify(groups, never()).persist(any(RBTGroup.class));
    }

    private MockHttpServletResponse send(String method, String operation, String... fields) throws Exception {
        request = pages.signedIn(method, BASE + operation);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }

    private List<String> stored() {
        ArgumentCaptor<RBTGroup> rows = ArgumentCaptor.forClass(RBTGroup.class);
        verify(groups, org.mockito.Mockito.atLeastOnce()).persist(rows.capture());
        return rows.getAllValues().stream().map(row -> row.getGroupName() + "|" + row.getTemplateId()).toList();
    }

    private static RBTGroup member(int templateId) {
        RBTGroup member = new RBTGroup();
        member.setGroupName("Clinic");
        member.setTemplateId(templateId);
        return member;
    }

    private static ReportObjectGeneric template(String number) {
        return new ReportObjectGeneric(number, "FAKE template " + number, "FAKE");
    }
}
