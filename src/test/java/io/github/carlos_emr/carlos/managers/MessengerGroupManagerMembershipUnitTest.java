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
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.dao.GroupMembersDao;
import io.github.carlos_emr.carlos.commn.dao.GroupsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.commn.model.GroupMembers;
import io.github.carlos_emr.carlos.commn.model.Groups;
import io.github.carlos_emr.carlos.commn.model.OscarCommLocations;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for Messenger membership rules in {@link MessengerGroupManager} (issue #3964).
 *
 * <p>{@code groupMembers_tbl} has no unique key, so {@code addMember} is the only guard
 * against a second membership row for the same contact and group (which makes every group
 * message reach that provider twice). The contact list must also leave out every negative
 * provider number: {@code -1} is the system account and other negative numbers are how
 * administrators deactivate a provider.</p>
 *
 * @since 2026-09-26
 */
@Tag("unit")
@Tag("manager")
@Tag("messenger")
@ExtendWith(MockitoExtension.class)
@DisplayName("MessengerGroupManager membership rules")
class MessengerGroupManagerMembershipUnitTest {

    private static final String PROVIDER_NO = "101";
    private static final int GROUP_ID = 7;

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private GroupMembersDao groupMembersDao;
    @Mock
    private GroupsDao groupsDao;
    @Mock
    private ProviderManager2 providerManager;
    @Mock
    private OscarCommLocationsDao oscarCommLocationsDao;

    @InjectMocks
    private MessengerGroupManager manager;

    @Mock
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void allowAdmin() {
        lenient().when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), any(), isNull()))
                .thenReturn(true);
        lenient().when(groupsDao.findForUpdate(GROUP_ID)).thenReturn(new Groups());
    }

    private static ContactIdentifier contact() {
        return new ContactIdentifier(PROVIDER_NO + "-0-1");
    }

    private static GroupMembers row(int id, int groupId) {
        GroupMembers member = new GroupMembers();
        member.setId(id);
        member.setGroupId(groupId);
        member.setProviderNo(PROVIDER_NO);
        member.setFacilityId(0);
        return member;
    }

    /** The real DAO assigns the generated key on persist; addMember returns it. */
    private void assignIdsOnPersist() {
        int[] next = {100};
        doAnswer(invocation -> {
            invocation.<GroupMembers>getArgument(0).setId(next[0]++);
            return null;
        }).when(groupMembersDao).persist(any(GroupMembers.class));
    }

    private void stubMembership(int groupId, GroupMembers result) {
        lenient().when(groupMembersDao.findByIdentity(argThat(ci -> ci != null
                && PROVIDER_NO.equals(ci.getContactId()) && ci.getFacilityId() == 0
                && ci.getGroupId() == groupId))).thenReturn(result);
        lenient().when(groupMembersDao.findMembershipsForUpdate(eq(groupId), argThat(ci -> ci != null
                && PROVIDER_NO.equals(ci.getContactId()) && ci.getFacilityId() == 0)))
                .thenReturn(result == null ? List.of() : List.of(result));
    }

    @Test
    void shouldKeepOneRegistryRow_whenDeletingGroup() {
        when(groupsDao.remove(GROUP_ID)).thenReturn(true);
        when(groupMembersDao.findMembershipsForUpdate(GROUP_ID, null)).thenReturn(List.of(row(42, GROUP_ID)));
        when(groupMembersDao.findMembershipsForUpdate(eq(0), any())).thenReturn(List.of(row(5, 0)));
        assertThat(manager.removeGroup(loggedInInfo, GROUP_ID)).isTrue();
        verify(groupMembersDao).lockMembershipChanges();
        verify(groupMembersDao).remove(42);
        verify(groupMembersDao, never()).merge(any());
    }

    @Test
    void shouldRetainMemberInRegistry_whenDeletingLegacyGroupWithoutRegistry() {
        when(groupsDao.remove(GROUP_ID)).thenReturn(true);
        GroupMembers member = row(42, GROUP_ID);
        when(groupMembersDao.findMembershipsForUpdate(GROUP_ID, null)).thenReturn(List.of(member));
        when(groupMembersDao.findMembershipsForUpdate(eq(0), any())).thenReturn(List.of());
        assertThat(manager.removeGroup(loggedInInfo, GROUP_ID)).isTrue();
        assertThat(member.getGroupId()).isZero();
        verify(groupMembersDao).merge(member);
        verify(groupMembersDao, never()).remove(any());
    }

    @Test
    void shouldRejectDeletedGroup_withoutCreatingOrphanRegistry() {
        when(groupsDao.findForUpdate(GROUP_ID)).thenReturn(null);
        ContactIdentifier identifier = contact();
        assertThatThrownBy(() -> manager.addMember(loggedInInfo, identifier, GROUP_ID))
                .isInstanceOf(MessengerGroupManager.UnknownGroupException.class);
        verify(groupMembersDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"101"})
    void shouldRejectDeletedGroup_beforeReplacingAnyMembership(String provider) {
        when(groupsDao.findForUpdate(GROUP_ID)).thenReturn(null);
        String[] providers = provider == null ? null : provider.isEmpty() ? new String[0] : new String[]{provider};
        assertThatThrownBy(() -> manager.replaceGroupMembers(loggedInInfo, GROUP_ID, providers))
                .isInstanceOf(MessengerGroupManager.UnknownGroupException.class);
        verify(groupMembersDao).lockMembershipChanges();
        verify(groupMembersDao, never()).findMembershipsForUpdate(any(), any());
        verify(groupMembersDao, never()).remove(any());
        verify(groupMembersDao, never()).persist(any());
    }

    @Test
    void shouldPreserveGroupAndMemberships_whenGroupHasChildren() {
        when(groupsDao.findByParentId(GROUP_ID)).thenReturn(List.of(new Groups()));
        assertThatThrownBy(() -> manager.removeGroup(loggedInInfo, GROUP_ID))
                .isInstanceOf(MessengerGroupManager.GroupHasChildrenException.class);
        verify(groupsDao, never()).remove(any());
        verify(groupMembersDao, never()).remove(any());
    }

    @Test
    void shouldRejectChildCreation_whenParentWasDeleted() {
        when(groupsDao.findForUpdate(GROUP_ID)).thenReturn(null);
        assertThatThrownBy(() -> manager.addGroup(loggedInInfo, "Child", GROUP_ID))
                .isInstanceOf(MessengerGroupManager.UnknownGroupException.class);
        verify(groupsDao, never()).persist(any());
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "123456789012345678901234567890123456789012345678901"})
    void shouldRejectInvalidGroupName_beforePersisting(String name) {
        assertThatThrownBy(() -> manager.addGroup(loggedInInfo, name, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verify(groupsDao, never()).persist(any());
    }

    @Test
    void shouldNameTheGroupInTheAddressBook_whenItIsRenamed() {
        Groups group = new Groups();
        group.setId(GROUP_ID);
        when(groupsDao.findForUpdate(GROUP_ID)).thenReturn(group);
        when(groupsDao.findByParentId(0)).thenReturn(List.of(group));
        Provider member = new Provider();
        member.setProviderNo(PROVIDER_NO);
        member.setStatus("1");
        when(groupMembersDao.findMembersByGroupId(GROUP_ID)).thenReturn(List.<Object[]>of(new Object[]{null, member}));
        OscarCommLocations clinic = new OscarCommLocations();
        when(oscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(clinic));

        try (MockedStatic<SpringUtils> beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(GroupsDao.class)).thenReturn(groupsDao);
            beans.when(() -> SpringUtils.getBean(GroupMembersDao.class)).thenReturn(groupMembersDao);
            beans.when(() -> SpringUtils.getBean(OscarCommLocationsDao.class)).thenReturn(oscarCommLocationsDao);

            manager.renameGroup(loggedInInfo, GROUP_ID, " FAKE nurses ");
        }

        assertThat(group.getGroupDesc()).isEqualTo("FAKE nurses");
        verify(groupsDao).merge(group);
        assertThat(clinic.getAddressBook()).contains("desc=\"FAKE nurses\"");
        verify(oscarCommLocationsDao).merge(clinic);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 8})
    void shouldRenameNothing_whenTheGroupIsUnknown(int groupId) {
        assertThatThrownBy(() -> manager.renameGroup(loggedInInfo, groupId, "FAKE nurses"))
                .isInstanceOf(MessengerGroupManager.UnknownGroupException.class);

        verify(groupsDao, never()).merge(any());
    }

    @Test
    void shouldHideRetiredAndDuplicateLegacyMembers_whenReadingGroup() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null))
                .thenReturn(true);
        GroupMembers retired = row(3, GROUP_ID);
        retired.setProviderNo("-101");
        GroupMembers inactive = row(4, GROUP_ID);
        inactive.setProviderNo("202");
        when(groupMembersDao.findLocalByGroupId(GROUP_ID))
                .thenReturn(List.of(row(1, GROUP_ID), row(2, GROUP_ID), retired, inactive));
        Provider active = new Provider();
        active.setProviderNo(PROVIDER_NO);
        active.setFirstName("Test");
        active.setLastName("Active");
        when(providerManager.getProviderIfActive(loggedInInfo, PROVIDER_NO)).thenReturn(active);
        when(providerManager.getProviderIfActive(loggedInInfo, "202")).thenReturn(null);

        assertThat(manager.getGroupMembers(loggedInInfo, GROUP_ID))
                .extracting(member -> member.getId().getContactId()).containsExactly(PROVIDER_NO);
        verify(providerManager, never()).getProviderIfActive(loggedInInfo, "-101");
        verify(groupMembersDao, never()).remove(any());
    }

    @Nested
    @DisplayName("addMember")
    class AddMember {

        @Test
        @DisplayName("should return the existing id and write nothing when the contact is already in the group")
        void shouldSkipInsert_whenContactAlreadyInGroup() {
            stubMembership(GROUP_ID, row(42, GROUP_ID));

            int id = manager.addMember(loggedInInfo, contact(), GROUP_ID);

            assertThat(id).isEqualTo(42);
            verify(groupMembersDao, never()).persist(any());
        }

        @Test
        @DisplayName("should not write a second registry row when the contact is already a Messenger member")
        void shouldSkipInsert_whenContactAlreadyRegistered() {
            stubMembership(0, row(5, 0));

            int id = manager.addMember(loggedInInfo, contact(), 0);

            assertThat(id).isEqualTo(5);
            verify(groupMembersDao, never()).persist(any());
        }

        @Test
        @DisplayName("should write only the group row when the contact is registered but not in the group")
        void shouldPersistGroupRowOnly_whenRegisteredButNotInGroup() {
            assignIdsOnPersist();
            stubMembership(GROUP_ID, null);
            stubMembership(0, row(5, 0));

            manager.addMember(loggedInInfo, contact(), GROUP_ID);

            ArgumentCaptor<GroupMembers> saved = ArgumentCaptor.forClass(GroupMembers.class);
            verify(groupMembersDao, times(1)).persist(saved.capture());
            assertThat(saved.getValue().getGroupId()).isEqualTo(GROUP_ID);
            assertThat(saved.getValue().getProviderNo()).isEqualTo(PROVIDER_NO);
        }

        @Test
        @DisplayName("should write the registry row and the group row for a brand-new member")
        void shouldPersistRegistryAndGroupRows_forNewMember() {
            assignIdsOnPersist();
            stubMembership(GROUP_ID, null);
            stubMembership(0, null);

            manager.addMember(loggedInInfo, contact(), GROUP_ID);

            ArgumentCaptor<GroupMembers> saved = ArgumentCaptor.forClass(GroupMembers.class);
            verify(groupMembersDao, times(2)).persist(saved.capture());
            assertThat(saved.getAllValues()).extracting(GroupMembers::getGroupId).containsExactly(0, GROUP_ID);
        }

        @Test
        @DisplayName("should leave the caller's contact identifier group id unchanged")
        void shouldNotMutateCallerIdentifier_duringLookup() {
            assignIdsOnPersist();
            stubMembership(GROUP_ID, null);
            stubMembership(0, null);
            ContactIdentifier contact = contact();
            contact.setGroupId(3);

            manager.addMember(loggedInInfo, contact, GROUP_ID);

            assertThat(contact.getGroupId()).isEqualTo(3);
        }

        @Test
        @DisplayName("should refuse to add without _admin write")
        void shouldThrowSecurityException_whenAdminWriteMissing() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null))
                    .thenReturn(false);

            ContactIdentifier identifier = contact();
            assertThatThrownBy(() -> manager.addMember(loggedInInfo, identifier, GROUP_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
            verify(groupMembersDao, never()).persist(any());
        }
    }

    @Nested
    @DisplayName("isGroupMember")
    class IsGroupMember {

        @Test
        @DisplayName("should report true when a membership row exists")
        void shouldReturnTrue_whenMembershipRowExists() {
            stubMembership(GROUP_ID, row(42, GROUP_ID));

            assertThat(manager.isGroupMember(loggedInInfo, contact(), GROUP_ID)).isTrue();
        }

        @Test
        @DisplayName("should report false when no membership row exists")
        void shouldReturnFalse_whenNoMembershipRow() {
            stubMembership(GROUP_ID, null);

            assertThat(manager.isGroupMember(loggedInInfo, contact(), GROUP_ID)).isFalse();
        }

        @Test
        @DisplayName("should refuse the lookup without _admin read")
        void shouldThrowSecurityException_whenAdminReadMissing() {
            when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null))
                    .thenReturn(false);

            ContactIdentifier identifier = contact();
            assertThatThrownBy(() -> manager.isGroupMember(loggedInInfo, identifier, GROUP_ID))
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin)");
        }
    }

    @Nested
    @DisplayName("getAllLocalMessengerContactList")
    class ContactList {

        private Provider provider(String providerNo, String lastName) {
            Provider provider = new Provider();
            provider.setProviderNo(providerNo);
            provider.setLastName(lastName);
            provider.setFirstName("Test");
            return provider;
        }

        @Test
        @DisplayName("should leave out the system account and every deactivated (negative) provider number")
        void shouldExcludeNegativeProviderNumbers_fromContactList() {
            OscarCommLocations location = new OscarCommLocations();
            location.setId(1);
            when(oscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of(location));
            when(groupMembersDao.getCountAll()).thenReturn(0);
            when(providerManager.getProviders(loggedInInfo, Boolean.TRUE)).thenReturn(List.of(
                    provider("-1", "System"),
                    provider("-101", "Deactivated"),
                    provider("-7", "Retired"),
                    provider("101", "Active"),
                    provider("202", "")));

            List<MsgProviderData> contacts = manager.getAllLocalMessengerContactList(loggedInInfo);

            assertThat(contacts).extracting(c -> c.getId().getContactId()).containsExactly("101");
        }

        @Test
        @DisplayName("should still build the list when no current comm location is configured")
        void shouldUseLocationZero_whenNoCurrentLocation() {
            when(oscarCommLocationsDao.findByCurrent1(1)).thenReturn(List.of());
            when(groupMembersDao.getCountAll()).thenReturn(0);
            when(providerManager.getProviders(loggedInInfo, Boolean.TRUE))
                    .thenReturn(List.of(provider("101", "Active")));

            List<MsgProviderData> contacts = manager.getAllLocalMessengerContactList(loggedInInfo);

            assertThat(contacts).singleElement()
                    .satisfies(c -> assertThat(c.getId().getClinicLocationNo()).isZero());
        }
    }

    /** One Messenger read of groups or members, as a caller makes it. */
    @FunctionalInterface
    private interface MessengerRead {
        void run(MessengerGroupManager manager, LoggedInInfo loggedInInfo);
    }

    private static Stream<Arguments> messengerReads() {
        return Stream.of(
                read("getGroups", MessengerGroupManager::getGroups),
                read("getAllMembers", MessengerGroupManager::getAllMembers),
                read("getAllLocalMembers", MessengerGroupManager::getAllLocalMembers),
                read("getAllGroupsWithMembers", MessengerGroupManager::getAllGroupsWithMembers),
                read("getGroupMembers", (manager, info) -> manager.getGroupMembers(info, GROUP_ID)),
                read("getMemberData(GroupMembers)", (manager, info) -> manager.getMemberData(info, row(1, GROUP_ID))),
                read("getMemberData(ContactIdentifier)", (manager, info) -> manager.getMemberData(info, contact())),
                read("getLocalMember", (manager, info) -> manager.getLocalMember(info, PROVIDER_NO)));
    }

    /** One Messenger read, named after the manager method it calls so each case's report says which refused. */
    private static Arguments read(String method, MessengerRead read) {
        return Arguments.of(Named.of(method, read));
    }

    /**
     * Every read of groups and members checks {@code _msg} read, and its refusal names {@code _msg}:
     * the message tells an administrator which permission to grant, and {@code _admin} would not help.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("messengerReads")
    void shouldNameMsgInTheRefusal_whenMessengerReadIsMissing(MessengerRead read) {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)).thenReturn(false);

        assertThatThrownBy(() -> read.run(manager, loggedInInfo))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_msg)");
        verifyNoInteractions(groupsDao, groupMembersDao, providerManager, oscarCommLocationsDao);
    }

    @Nested
    @DisplayName("isContactableProviderNo")
    class ContactableProviderNo {

        @ParameterizedTest
        @ValueSource(strings = {"-1", "-101", "-"})
        @DisplayName("should reject negative provider numbers")
        void shouldReturnFalse_forNegativeProviderNumbers(String providerNo) {
            assertThat(MessengerGroupManager.isContactableProviderNo(providerNo)).isFalse();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @DisplayName("should reject a missing provider number")
        void shouldReturnFalse_forMissingProviderNumber(String providerNo) {
            assertThat(MessengerGroupManager.isContactableProviderNo(providerNo)).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"101", "999998", "0"})
        @DisplayName("should accept ordinary provider numbers")
        void shouldReturnTrue_forOrdinaryProviderNumbers(String providerNo) {
            assertThat(MessengerGroupManager.isContactableProviderNo(providerNo)).isTrue();
        }
    }
}
