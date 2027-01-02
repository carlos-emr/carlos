/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 *
 * Cases come from MsgMessengerAdmin2ActionTest.java.
 */
package io.github.carlos_emr.carlos.messenger.config.pageUtil;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Groups;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The contacts of the messenger and their groups")
@Tag("unit")
@Tag("messenger")
class MessengerGroupControllerUnitTest {

    private static final String CONTACT = "999998-0-145";

    private static final List<String> CHANGES = List.of("/messenger/AddMember", "/messenger/RemoveMember",
            "/messenger/RemoveGroupMember", "/messenger/CreateGroup", "/messenger/RenameGroup", "/messenger/DeleteGroup");
    private static final List<String> NO_CONTACTS = List.of("", " ", "abc-def", "-9-0-145", "123-", "123--1",
            "123-0-1-2-3", "123-0-x", "1234567", "123-2147483648", "123-0-2147483648", "123-0-1-2147483648");
    private static final List<String> NO_NUMBERS = List.of("abc", "7.5", "2147483648");

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final MessengerGroupManager groups = mock(MessengerGroupManager.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        allow("r", true);
        allow("w", true);
        pages = PageServletFixture.with(rights, MessengerGroupController.class, () -> new MessengerGroupController(groups));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private void allow(String level, boolean allowed) {
        when(rights.hasPrivilege(any(), eq("_admin"), eq(level), any())).thenReturn(allowed);
    }

    /** Posts names and values in turn. */
    private MockHttpServletResponse post(String address, String... fields) throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        for (int i = 0; i < fields.length; i += 2) {
            request.setParameter(fields[i], fields[i + 1]);
        }
        return pages.send(request);
    }

    private void assertRefused(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(groups);
    }

    @ParameterizedTest
    @FieldSource("CHANGES")
    void shouldChangeNothing_withoutTheRightToWrite(String address) throws Exception {
        allow("w", false);

        assertThat(post(address, "member", CONTACT, "group", "7", "groupName", "FAKE group").getStatus()).isEqualTo(403);

        verifyNoInteractions(groups);
    }

    @Nested
    @DisplayName("The page")
    class Page {

        @Test
        void shouldShowGroupsAndContacts_withTheRightToRead() throws Exception {
            allow("w", false);
            Map<Groups, List<MsgProviderData>> members = Map.of();
            List<MsgProviderData> contacts = List.of(new MsgProviderData());
            when(groups.getAllGroupsWithMembers(any())).thenReturn(members);
            when(groups.getAllLocalMessengerContactList(any())).thenReturn(contacts);
            MockHttpServletRequest request = pages.signedIn("GET", "/messenger");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/messenger/config/MessengerAdmin.jsp");

            assertThat(request.getAttribute("page"))
                    .isInstanceOfSatisfying(MessengerGroupAdminViewModel.class, page -> {
                        assertThat(page.groups()).isEmpty();
                        assertThat(page.localContacts()).hasSize(1);
                        assertThat(page.settings().addMemberUrl()).isEqualTo("/carlos/messenger/AddMember");
                    });
        }

        @Test
        void shouldStayClosed_withoutTheRightToRead() throws Exception {
            allow("r", false);

            assertThat(pages.send(pages.signedIn("GET", "/messenger")).getStatus()).isEqualTo(403);

            verifyNoInteractions(groups);
        }

        @Test
        void shouldOpen_fromABookmarkWithTheParameterOfThePage() throws Exception {
            assertThat(openWith("fetch").getStatus()).isEqualTo(200);
        }

        /** The page would look as if the change had been made. */
        @ParameterizedTest
        @ValueSource(strings = {"add", "remove", "create", "delete", "update"})
        void shouldRefuseToOpen_whenTheAddressAsksForAChange(String change) throws Exception {
            assertRefused(openWith(change));
        }

        private MockHttpServletResponse openWith(String method) throws Exception {
            MockHttpServletRequest request = pages.signedIn("GET", "/messenger");
            request.setParameter("method", method);
            return pages.send(request);
        }
    }

    @Nested
    @DisplayName("Adding a member")
    class AddMember {

        @Test
        void shouldKeepEveryPartOfTheContact_whenItIsAdded() throws Exception {
            when(groups.addMemberIfAbsent(any(), any(), eq(7)))
                    .thenReturn(new MessengerGroupManager.AddMemberResult(1, true));

            MockHttpServletResponse response = post("/messenger/AddMember", "member", "123-4-145-6", "group", "7");

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(response.getContentAsString()).isEqualTo("{\"success\":true}");
            ArgumentCaptor<ContactIdentifier> added = ArgumentCaptor.forClass(ContactIdentifier.class);
            verify(groups).addMemberIfAbsent(any(), added.capture(), eq(7));
            assertThat(added.getValue()).returns("123", ContactIdentifier::getContactId)
                    .returns(4, ContactIdentifier::getFacilityId)
                    .returns(145, ContactIdentifier::getClinicLocationNo)
                    .returns(6, ContactIdentifier::getGroupId);
        }

        @Test
        void shouldOnlyMakeAContact_whenNoGroupIsNamed() throws Exception {
            when(groups.addMemberIfAbsent(any(), any(), eq(0)))
                    .thenReturn(new MessengerGroupManager.AddMemberResult(1, true));

            assertThat(post("/messenger/AddMember", "member", "123").getStatus()).isEqualTo(200);
            assertThat(post("/messenger/AddMember", "member", "123", "group", "").getStatus()).isEqualTo(200);
        }

        @Test
        void shouldSayDuplicate_whenTheContactIsThereAlready() throws Exception {
            when(groups.addMemberIfAbsent(any(), any(), eq(7)))
                    .thenReturn(new MessengerGroupManager.AddMemberResult(1, false));

            MockHttpServletResponse response = post("/messenger/AddMember", "member", CONTACT, "group", "7");

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).isEqualTo("{\"success\":false,\"reason\":\"duplicate\"}");
        }

        @Test
        void shouldAnswerBadRequest_whenTheGroupWasDeleted() throws Exception {
            when(groups.addMemberIfAbsent(any(), any(), eq(7))).thenThrow(new MessengerGroupManager.UnknownGroupException());

            assertThat(post("/messenger/AddMember", "member", CONTACT, "group", "7").getStatus()).isEqualTo(400);
        }

        @ParameterizedTest
        @FieldSource("io.github.carlos_emr.carlos.messenger.config.pageUtil.MessengerGroupControllerUnitTest#NO_CONTACTS")
        void shouldAddNobody_whenNoContactCanBeMeant(String member) throws Exception {
            assertRefused(post("/messenger/AddMember", "member", member, "group", "7"));
        }

        @ParameterizedTest
        @FieldSource("io.github.carlos_emr.carlos.messenger.config.pageUtil.MessengerGroupControllerUnitTest#NO_NUMBERS")
        void shouldAddNobody_whenNoGroupCanBeMeant(String group) throws Exception {
            assertRefused(post("/messenger/AddMember", "member", CONTACT, "group", group));
        }

        @Test
        void shouldAddNobody_whenNoContactIsNamed() throws Exception {
            assertRefused(post("/messenger/AddMember", "group", "7"));
        }
    }

    @Nested
    @DisplayName("Removing a member")
    class RemoveMember {

        @Test
        void shouldLeaveEveryGroup_whenTheContactIsRemoved() throws Exception {
            assertThat(post("/messenger/RemoveMember", "member", CONTACT).getStatus()).isEqualTo(200);

            ArgumentCaptor<ContactIdentifier> removed = ArgumentCaptor.forClass(ContactIdentifier.class);
            verify(groups).removeMember(any(), removed.capture());
            assertThat(removed.getValue().getCompositeId()).isEqualTo(CONTACT);
            verifyNoMoreInteractions(groups);
        }

        @Test
        void shouldLeaveOneGroup_whenTheGroupIsNamed() throws Exception {
            assertThat(post("/messenger/RemoveGroupMember", "member", CONTACT, "group", "7").getStatus()).isEqualTo(200);

            ArgumentCaptor<ContactIdentifier> removed = ArgumentCaptor.forClass(ContactIdentifier.class);
            verify(groups).removeGroupMember(any(), removed.capture());
            assertThat(removed.getValue()).returns(CONTACT, ContactIdentifier::getCompositeId)
                    .returns(7, ContactIdentifier::getGroupId);
            verifyNoMoreInteractions(groups);
        }

        @Test
        void shouldRemoveNothing_whenTheContactOrTheGroupIsMissing() throws Exception {
            assertRefused(post("/messenger/RemoveMember", "group", "7"));
            assertRefused(post("/messenger/RemoveGroupMember", "group", "7"));
            assertRefused(post("/messenger/RemoveGroupMember", "member", CONTACT));
        }

        @ParameterizedTest
        @FieldSource("io.github.carlos_emr.carlos.messenger.config.pageUtil.MessengerGroupControllerUnitTest#NO_CONTACTS")
        void shouldRemoveNobody_whenNoContactCanBeMeant(String member) throws Exception {
            assertRefused(post("/messenger/RemoveMember", "member", member));
            assertRefused(post("/messenger/RemoveGroupMember", "member", member, "group", "7"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "0", "-1", "abc", "2147483648"})
        void shouldRemoveNobody_whenNoGroupCanBeMeant(String group) throws Exception {
            assertRefused(post("/messenger/RemoveGroupMember", "member", CONTACT, "group", group));
        }
    }

    @Nested
    @DisplayName("Creating, renaming and deleting a group")
    class ChangeGroup {

        @Test
        void shouldCreateTheGroup_belowItsParent() throws Exception {
            assertThat(post("/messenger/CreateGroup", "groupName", "FAKE nurses").getStatus()).isEqualTo(200);
            verify(groups).addGroup(any(), eq("FAKE nurses"), eq(0));

            assertThat(post("/messenger/CreateGroup", "groupName", "FAKE students", "parentId", "7").getStatus()).isEqualTo(200);
            verify(groups).addGroup(any(), eq("FAKE students"), eq(7));
        }

        @Test
        void shouldAnswerBadRequest_whenTheNewGroupIsRefused() throws Exception {
            when(groups.addGroup(any(), any(), anyInt())).thenThrow(new IllegalArgumentException("no name"));

            assertThat(post("/messenger/CreateGroup", "groupName", "").getStatus()).isEqualTo(400);
        }

        @ParameterizedTest
        @FieldSource("io.github.carlos_emr.carlos.messenger.config.pageUtil.MessengerGroupControllerUnitTest#NO_NUMBERS")
        void shouldCreateNothing_whenNoParentCanBeMeant(String parent) throws Exception {
            assertRefused(post("/messenger/CreateGroup", "groupName", "FAKE nurses", "parentId", parent));
        }

        @Test
        void shouldShowThePage_whenAGroupWasRenamed() throws Exception {
            MockHttpServletResponse response = post("/messenger/RenameGroup", "group", "7", "groupName", "FAKE nurses");

            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/messenger");
            verify(groups).renameGroup(any(), eq(7), eq("FAKE nurses"));
        }

        @Test
        void shouldAnswerBadRequest_whenTheNewNameIsRefused() throws Exception {
            doThrow(new MessengerGroupManager.UnknownGroupException()).when(groups).renameGroup(any(), eq(7), any());

            assertThat(post("/messenger/RenameGroup", "group", "7", "groupName", "FAKE nurses").getStatus()).isEqualTo(400);
        }

        @Test
        void shouldDeleteTheGroup_withoutTouchingAContact() throws Exception {
            when(groups.removeGroup(any(), eq(7))).thenReturn(true);

            assertThat(post("/messenger/DeleteGroup", "group", "7").getStatus()).isEqualTo(200);

            verify(groups).removeGroup(any(), eq(7));
            verifyNoMoreInteractions(groups);
        }

        @Test
        void shouldAnswerBadRequest_whenTheGroupIsGoneAlready() throws Exception {
            assertThat(post("/messenger/DeleteGroup", "group", "7").getStatus()).isEqualTo(400);
        }

        @Test
        void shouldSayChildren_whenGroupsStandBelowTheGroup() throws Exception {
            when(groups.removeGroup(any(), eq(7))).thenThrow(new MessengerGroupManager.GroupHasChildrenException());

            MockHttpServletResponse response = post("/messenger/DeleteGroup", "group", "7");

            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).isEqualTo("{\"success\":false,\"reason\":\"children\"}");
        }

        @Test
        void shouldDeleteNothing_whenNoGroupIsNamed() throws Exception {
            assertRefused(post("/messenger/DeleteGroup"));
            assertRefused(post("/messenger/DeleteGroup", "group", "abc"));
        }
    }
}
