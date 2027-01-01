/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.provider.web;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.carlos.admin.service.AdminScheduleGroupService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.AdminGroupListViewModel;
import io.github.carlos_emr.carlos.admin.web.AdminNewGroupViewModel;
import io.github.carlos_emr.carlos.admin.web.AdminScheduleGroupViewModelAssembler;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.service.MyGroupMembershipService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.provider.service.ScheduleGroupSaveService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("provider")
@Tag("security")
@DisplayName("The groups of providers")
class ScheduleGroupControllerUnitTest {

    private static final Path PAGES = Path.of("src/main/webapp/WEB-INF/jsp/provider");

    private final UserAdminTargetValidator scope = mock(UserAdminTargetValidator.class);
    private final MyGroupMembershipService memberships = mock(MyGroupMembershipService.class);
    private final ScheduleGroupViewModelAssembler assembler = mock(ScheduleGroupViewModelAssembler.class);
    private final ScheduleGroupSaveService groupSaver = mock(ScheduleGroupSaveService.class);
    private final AdminScheduleGroupViewModelAssembler adminAssembler =
            mock(AdminScheduleGroupViewModelAssembler.class);
    private final AdminScheduleGroupService adminGroupSaver = mock(AdminScheduleGroupService.class);
    private final ScheduleGroupController controller = new ScheduleGroupController(
            scope, memberships, assembler, groupSaver, adminAssembler, adminGroupSaver);
    private final LoggedInInfo user = new LoggedInInfo();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @ParameterizedTest
    @CsvSource({"showAllGroups,r,_admin _admin.schedule", "saveGroup,w,_admin.schedule.groupCreate",
            "showGroups,r,_admin", "showNewGroupOfAdministration,w,_admin.schedule.groupCreate",
            "deleteMembersOfAdministration,w,_admin.schedule.groupCreate", "showNewGroup,w,_admin", "saveNewGroup,w,_admin", "deleteMembers,w,_admin"})
    void shouldNeedARightToAdminister_forEveryPage(String handler, String level, String objects) {
        DeclaredRights.assertNeeds(controller, handler, level, objects.split(" "));
    }

    @Nested
    @DisplayName("Saved by an administrator of single sites")
    class SavedForSites {

        @BeforeEach
        void setUp() {
            when(scope.isSiteScoped(user)).thenReturn(true);
            when(scope.sharesActiveSiteWith(user, "200")).thenReturn(true);
            request.setParameter("provider_no1", "200");
            request.setParameter("provider_no2", "300");
        }

        @Test
        void shouldRefuseTheGroup_whenOneProviderWorksOnlyElsewhere() {
            request.setParameter("data", "1", "2");

            assertThatThrownBy(() -> controller.saveGroup(request, user, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
            verifyNoInteractions(adminGroupSaver);
        }

        @Test
        void shouldGoToThePageThatStoresTheGroup_whenAllProvidersWorkThere() {
            request.setParameter("data", "1");
            when(adminGroupSaver.saveGroup(eq(user), any())).thenReturn(1);
            Model model = new ExtendedModelMap();

            assertThat(controller.saveGroup(request, user, model)).isEqualTo("admin/adminsavemygroup");
            assertThat(model.getAttribute("groupSaved")).isEqualTo(true);
            verify(adminGroupSaver).saveGroup(user, request.getParameterMap());
        }

        @Test
        void shouldGoToThePage_whenNobodyIsChosen() {
            Model model = new ExtendedModelMap();

            assertThat(controller.saveGroup(request, user, model)).isEqualTo("admin/adminsavemygroup");
            assertThat(model.getAttribute("groupSaved")).isEqualTo(false);
        }
    }

    @Test
    void shouldTakeAnyProvider_whenTheAdministratorIsNotBoundToSites() {
        request.setParameter("data", "1");
        request.setParameter("provider_no1", "300");
        when(adminGroupSaver.saveGroup(eq(user), any())).thenReturn(1);
        Model model = new ExtendedModelMap();

        assertThat(controller.saveGroup(request, user, model)).isEqualTo("admin/adminsavemygroup");
        assertThat(model.getAttribute("groupSaved")).isEqualTo(true);

        verify(scope, never()).sharesActiveSiteWith(any(), any());
    }

    @Nested
    @DisplayName("New provider group saved by an administrator of single sites")
    class NewGroupSavedForSites {

        @BeforeEach
        void setUp() {
            when(scope.isSiteScoped(user)).thenReturn(true);
            when(scope.sharesActiveSiteWith(user, "200")).thenReturn(true);
            request.setParameter("provider_no1", "200");
            request.setParameter("provider_no2", "300");
        }

        @Test
        void shouldRefuseTheNewGroup_whenOneProviderWorksOnlyElsewhere() {
            request.setParameter("data1", "1");
            request.setParameter("data2", "2");

            assertThatThrownBy(() -> controller.saveNewGroup(request, user)).isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldRefuseTheNewGroup_whenDuplicateRowParameterTargetsAnotherSite() {
            request.setParameter("data1", "1", "2");

            assertThatThrownBy(() -> controller.saveNewGroup(request, user)).isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldRefuseTheNewGroup_whenSelectedRowHasNoProviderNumber() {
            request.setParameter("data3", "3");

            assertThatThrownBy(() -> controller.saveNewGroup(request, user)).isInstanceOf(SecurityException.class)
                    .hasMessage(UserAdminTargetValidator.OUT_OF_SCOPE);
        }

        @Test
        void shouldGoToThePageThatStoresTheNewGroup_whenAllProvidersWorkThere() {
            request.setParameter("data1", "1");

            assertThat(controller.saveNewGroup(request, user)).isEqualTo("provider/providersavemygroup");
            verify(groupSaver).saveNewGroup(request.getParameterMap());
        }

        @Test
        void shouldRedirectToGroupList_whenNewGroupSavesARow() {
            request.setParameter("data1", "1");
            when(groupSaver.saveNewGroup(any())).thenReturn(1);

            assertThat(controller.saveNewGroup(request, user))
                    .isEqualTo("redirect:/provider/ViewProviderDisplayMyGroup");
        }

        @Test
        void shouldGoToThePageThatStoresTheNewGroup_whenNobodyIsChosen() {
            assertThat(controller.saveNewGroup(request, user)).isEqualTo("provider/providersavemygroup");
        }
    }

    @Test
    void shouldTakeAnyProviderForNewGroup_whenTheAdministratorIsNotBoundToSites() {
        request.setParameter("data1", "1");
        request.setParameter("provider_no1", "300");
        when(groupSaver.saveNewGroup(any())).thenReturn(1);

        assertThat(controller.saveNewGroup(request, user))
                .isEqualTo("redirect:/provider/ViewProviderDisplayMyGroup");

        verify(scope, never()).sharesActiveSiteWith(any(), any());
    }

    @Test
    void shouldPopulatePageModel_whenShowingGroupsOrNewGroup() {
        ScheduleGroupListViewModel listModel = mock(ScheduleGroupListViewModel.class);
        ScheduleNewGroupViewModel newGroupModel = mock(ScheduleNewGroupViewModel.class);
        when(assembler.assembleList()).thenReturn(listModel);
        when(assembler.assembleNewGroup(user)).thenReturn(newGroupModel);
        Model listPageModel = new ExtendedModelMap();
        Model newGroupPageModel = new ExtendedModelMap();

        assertThat(controller.showGroups(listPageModel)).isEqualTo("provider/providerdisplaymygroup");
        assertThat(listPageModel.getAttribute("page")).isSameAs(listModel);
        assertThat(controller.showNewGroup(user, newGroupPageModel)).isEqualTo("provider/providernewgroup");
        assertThat(newGroupPageModel.getAttribute("page")).isSameAs(newGroupModel);
    }

    @Test
    void shouldPopulateAdminPageModel_whenShowingAdminGroupsOrNewGroup() {
        AdminGroupListViewModel listModel = new AdminGroupListViewModel(java.util.List.of());
        AdminNewGroupViewModel newGroupModel = new AdminNewGroupViewModel(java.util.List.of());
        when(adminAssembler.assembleList(user)).thenReturn(listModel);
        when(adminAssembler.assembleNewGroup(user)).thenReturn(newGroupModel);
        Model listPageModel = new ExtendedModelMap();
        Model newGroupPageModel = new ExtendedModelMap();

        assertThat(controller.showAllGroups(user, listPageModel)).isEqualTo("admin/admindisplaymygroup");
        assertThat(listPageModel.getAttribute("page")).isSameAs(listModel);
        assertThat(controller.showNewGroupOfAdministration(user, newGroupPageModel))
                .isEqualTo("admin/adminnewgroup");
        assertThat(newGroupPageModel.getAttribute("page")).isSameAs(newGroupModel);
    }

    @Nested
    @DisplayName("In the administration")
    class InTheAdministration {

        private static final String FORM = "/admin/AdminNewGroup";
        private static final String DELETE = "/admin/AdminNewGroupDeleteMembers";

        private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
        private final PageServletFixture pages = PageServletFixture.with(rights, ScheduleGroupController.class, () -> controller);

        @BeforeEach
        void setUp() {
            when(rights.hasPrivilege(any(), eq("_admin.schedule.groupCreate"), eq("w"), isNull())).thenReturn(true);
        }

        @AfterEach
        void tearDown() {
            pages.close();
        }

        private MockHttpServletRequest tickedMember(String method, String address) {
            MockHttpServletRequest form = pages.signedIn(method, address);
            form.setParameter("PWa1b2c3d4999998", "PWa1b2c3d4");
            form.setParameter("CSRF-TOKEN", "Q1W2-E3R4-T5Y6-U7I8-O9P0-A1S2-D3F4-G5H6");
            return form;
        }

        @Test
        void shouldShowTheEmptyForm_forANewGroup() throws Exception {
            MockHttpServletRequest form = pages.signedIn("GET", FORM);

            assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/adminnewgroup.jsp");

            assertThat(form.getAttribute("membersDeleted")).isNull();
        }

        /** A page of an earlier version, still open in a browser, posts to the address of the form. */
        @Test
        void shouldDeleteNothing_atTheAddressOfTheForm() throws Exception {
            MockHttpServletRequest link = tickedMember("GET", FORM);
            link.setParameter("submit", "Delete");
            assertThat(pages.send(link).getStatus()).isEqualTo(400);
            assertThat(pages.send(tickedMember("POST", FORM)).getStatus()).isEqualTo(405);
            assertThat(pages.send(tickedMember("GET", DELETE)).getStatus()).isEqualTo(405);
            assertThat(pages.send(tickedMember("HEAD", DELETE)).getStatus()).isEqualTo(405);

            verifyNoInteractions(memberships);
        }

        @Test
        void shouldHandOverTheWholeFormAndSaySo_whenMembersAreDeleted() throws Exception {
            MockHttpServletRequest form = tickedMember("POST", DELETE);

            assertThat(pages.send(form).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/adminnewgroup.jsp");

            verify(memberships).deleteSelectedMembers(LoggedInInfo.getLoggedInInfoFromSession(form), form.getParameterMap());
            assertThat(form.getAttribute("membersDeleted")).isEqualTo(true);
        }

        @Test
        void shouldRefuseBoth_withoutTheRightToCreateGroups() throws Exception {
            when(rights.hasPrivilege(any(), eq("_admin.schedule.groupCreate"), eq("w"), isNull())).thenReturn(false);

            assertThat(pages.send(pages.signedIn("GET", FORM)).getStatus()).isEqualTo(403);
            assertThat(pages.send(tickedMember("POST", DELETE)).getStatus()).isEqualTo(403);

            verifyNoInteractions(memberships);
        }
    }

    /** The service knows which of the posted fields are members. */
    @Test
    void shouldHandOverTheWholeFormAndShowTheGroupsAgain_whenMembersAreDeleted() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("w"), isNull())).thenReturn(true);
        try (PageServletFixture pages = PageServletFixture.with(rights, ScheduleGroupController.class, () -> controller)) {
            MockHttpServletRequest form = pages.signedIn("POST", "/provider/DeleteMyGroupMembers");
            form.setParameter("PWa1b2c3d4999998", "PWa1b2c3d4");
            form.setParameter("CSRF-TOKEN", "Q1W2-E3R4-T5Y6-U7I8-O9P0-A1S2-D3F4-G5H6");

            assertThat(pages.send(form).getRedirectedUrl()).isEqualTo("/carlos/provider/ViewProviderDisplayMyGroup");

            verify(memberships).deleteSelectedMembers(LoggedInInfo.getLoggedInInfoFromSession(form), form.getParameterMap());
        }
    }

    @Test
    void shouldPostToTheirOwnAddresses_insteadOfThroughTheSchedulePage() throws IOException {
        String groups = Files.readString(PAGES.resolve("providerdisplaymygroup.jsp"));
        String newGroup = Files.readString(PAGES.resolve("providernewgroup.jsp"));
        String savedGroup = Files.readString(PAGES.resolve("providersavemygroup.jsp"));

        assertThat(groups)
                .contains("/provider/DeleteMyGroupMembers\">")
                .contains("/provider/ViewProviderNewGroup\"")
                .doesNotContain("name=\"displaymode\"")
                .doesNotContain("name=\"submit_form\"")
                .doesNotContain("/logout.htm");
        assertThat(newGroup)
                .contains("/provider/SaveMyGroup\"")
                .doesNotContain("name=\"displaymode\"")
                .doesNotContain("deleteGroupMember")
                .doesNotContain("getParameterNames")
                .doesNotContain("/logout.htm");
        assertThat(savedGroup)
                .contains("<carlos:scriptPolicy/>")
                .contains("data-on-click=\"go-back\"")
                .doesNotContain("displaymode=displaymygroup")
                .doesNotContain("/logout.htm")
                .doesNotContain("<%=");
    }
}
