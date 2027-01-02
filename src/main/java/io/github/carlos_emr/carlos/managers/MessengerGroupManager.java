/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import io.github.carlos_emr.carlos.commn.model.*;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.GroupMembersDao;
import io.github.carlos_emr.carlos.commn.dao.GroupsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarCommLocationsDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgAddressBookMaker;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;

import java.util.*;

@Service
public class MessengerGroupManager {

    @Autowired
    private SecurityInfoManager securityInfoManager;
    @Autowired
    private GroupMembersDao groupMembersDao;
    @Autowired
    private GroupsDao groupsDao;
    @Autowired
    private ProviderManager2 providerManager;
    @Autowired
    private OscarCommLocationsDao oscarCommLocationsDao;
    @Autowired
    private ProviderDao providerDao;

    private static Logger logger = MiscUtils.getLogger();

    /**
     * Get all the member group names and ids
     *
     * @param loggedInInfo
     * @return
     */
    public List<Groups> getGroups(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        int available = groupsDao.getCountAll();
        return groupsDao.findAll(0, available);
    }

    /**
     * Get all Messenger members from the local clinic.
     * Organize the results in groups of location name.
     *
     * @param loggedInInfo
     * @return
     */
    public Map<String, List<MsgProviderData>> getAllMembers(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        Map<String, List<MsgProviderData>> allMembers = new TreeMap<String, List<MsgProviderData>>();

        List<MsgProviderData> localMembers = getAllLocalMembers(loggedInInfo);
        allMembers.put("Local Members", localMembers);

        return allMembers;
    }

    /**
     * All local members enrolled as a Oscar messenger contact.
     * Sorted alphabetically.
     *
     * @param loggedInInfo
     * @return
     */
    public List<MsgProviderData> getAllLocalMembers(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        // default facility Id for local members is 0
        List<GroupMembers> localMembers = groupMembersDao.findByFacilityId(0);

        // remove any duplicate providers.
        Map<String, GroupMembers> hashMap = null;
        for (GroupMembers localMember : localMembers) {
            if (hashMap == null) {
                hashMap = new HashMap<String, GroupMembers>();
            }

            hashMap.put(localMember.getProviderNo(), localMember);
        }

        if (hashMap != null && hashMap.size() > 0) {
            localMembers.clear();
            localMembers.addAll(hashMap.values());
        }

        List<MsgProviderData> localMemberData = getMemberData(loggedInInfo, localMembers);
        Collections.sort(localMemberData, new SortLastName());
        return localMemberData;
    }

    /**
     * Get all groups that contain all local members.
     * All members sorted alphabetically into groups of assigned groups.
     *
     * @param loggedInInfo
     * @return
     */
    public Map<Groups, List<MsgProviderData>> getAllGroupsWithMembers(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        Map<Groups, List<MsgProviderData>> groupsMap = new TreeMap<Groups, List<MsgProviderData>>();
        List<Groups> groups = getGroups(loggedInInfo);
        for (Groups group : groups) {
            List<MsgProviderData> groupMembers = getGroupMembers(loggedInInfo, group.getId());

            groupsMap.put(group, groupMembers);
        }
        return groupsMap;
    }

    /**
     * Get all members contained in the given group id.
     *
     * @param loggedInInfo
     * @param groupId
     * @return
     */
    public List<MsgProviderData> getGroupMembers(LoggedInInfo loggedInInfo, int groupId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        List<GroupMembers> groupMembers = Collections.emptyList();

        groupMembers = groupMembersDao.findLocalByGroupId(groupId);

        List<MsgProviderData> messengerContactList = getMemberData(loggedInInfo, groupMembers);
        Collections.sort(messengerContactList, new SortLastName());
        return messengerContactList;
    }

    /**
     * Get all the member data (name, location, id etc...) for each of the members in the given collection.
     *
     * @param loggedInInfo
     * @param groupMemberList
     * @return List<MsgProviderData>
     */
    private List<MsgProviderData> getMemberData(LoggedInInfo loggedInInfo, List<GroupMembers> groupMemberList) {
        List<MsgProviderData> memberDataList = new ArrayList<>();
        // Older databases can contain repeated memberships. Preserve their rows,
        // but expose each local recipient only once to group message composition.
        Set<String> recipients = new HashSet<>();
        for (GroupMembers groupMember : groupMemberList) {
            MsgProviderData messengerContact = getMemberData(loggedInInfo, groupMember);
            if (messengerContact != null && recipients.add(messengerContact.getId().getContactId())) {
                memberDataList.add(messengerContact);
            }
        }
        return memberDataList;
    }

    /**
     * Get the member details (name, location, id etc...) for each of the given member.
     * Details are returned in a MsgProviderData object.
     *
     * @param loggedInInfo
     * @param groupMember
     * @return MsgProviderData
     */
    public MsgProviderData getMemberData(LoggedInInfo loggedInInfo, GroupMembers groupMember) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        return getMemberData(loggedInInfo, groupMember.getFacilityId(), groupMember.getProviderNo());
    }

    public MsgProviderData getMemberData(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        return getMemberData(loggedInInfo, contactIdentifier.getFacilityId(), contactIdentifier.getContactId());
    }

    private MsgProviderData getMemberData(LoggedInInfo loggedInInfo, int facilityId, String providerNo) {
        if (facilityId == 0 || io.github.carlos_emr.carlos.utility.ClinicFacilityFallback.isKnownLocalFacilityId(facilityId)) {
            return getLocalMember(loggedInInfo, providerNo);
        }
        logger.warn("Ignoring non-local or invalid facility ID {} for provider {}", facilityId, providerNo);
        return null;
    }

    /**
     * Get the local member details(name, location, id etc...) for the given Oscar Provider Number
     *
     * @param loggedInInfo
     * @param providerNo
     * @return MsgProviderData
     */
    public MsgProviderData getLocalMember(LoggedInInfo loggedInInfo, String providerNo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        if (!isContactableProviderNo(providerNo)) {
            return null;
        }
        MsgProviderData msgProviderData = null;
        Provider provider = providerManager.getProviderIfActive(loggedInInfo, providerNo);
        if (provider != null) {
            msgProviderData = new MsgProviderData(provider);
            msgProviderData.getId().setClinicLocationNo(getCurrentLocationId());
        }
        return msgProviderData;
    }

    /**
     * Helper Method:
     * Check a list of contacts for membership status against the members and groups table
     * If the user is a member the MsgProviderData.isMember parameter will be set to true.
     */
    private void checkMembership(List<MsgProviderData> msgProviderDataList) {
        List<GroupMembers> groupMembers = groupMembersDao.findAll(0, groupMembersDao.getCountAll());

        if (groupMembers == null) {
            return;
        }

        for (MsgProviderData msgProviderData : msgProviderDataList) {
            inner:
            for (GroupMembers groupMember : groupMembers) {
                if (msgProviderData.getId().getContactId().equals(groupMember.getProviderNo())
                        && msgProviderData.getId().getFacilityId() == groupMember.getFacilityId()) {
                    msgProviderData.setMember(Boolean.TRUE);
                    msgProviderData.getId().setGroupId(groupMember.getGroupId());
                    continue inner;
                }
            }
        }
    }

    /**
     * All provider contacts (potential Messenger Members) from the local clinic.
     * This list is used in the Messenger Configuration to present potential members that can be enrolled into
     * the Messenger system.
     *
     * @param loggedInInfo
     * @return Map containing local provider data
     */
    public Map<String, List<MsgProviderData>> getAllMessengerContacts(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        Map<String, List<MsgProviderData>> providersMap = new TreeMap<String, List<MsgProviderData>>();
        List<MsgProviderData> localMessengerContactList = getAllLocalMessengerContactList(loggedInInfo);
        providersMap.put("Local Providers", localMessengerContactList);
        return providersMap;
    }

    /**
     * All provider contacts (potential Messenger members) from the local server.
     * This list is used in the Messenger Configuration to present potential members that can be enrolled into
     * the Messenger system.
     *
     * <p>Providers with a negative provider number are excluded: {@code -1} is the system
     * account and other negative numbers mark deactivated providers.</p>
     *
     * @param loggedInInfo
     * @return List<MsgProviderData>
     */
    public List<MsgProviderData> getAllLocalMessengerContactList(LoggedInInfo loggedInInfo) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        List<MsgProviderData> messengerContactList = new ArrayList<MsgProviderData>();
        List<Provider> localProviders = providerManager.getProviders(loggedInInfo, Boolean.TRUE);

        for (Provider provider : localProviders) {
            if (isContactableProviderNo(provider.getProviderNo())
                    && provider.getLastName() != null
                    && !provider.getLastName().isEmpty()) {
                MsgProviderData messengerContact = new MsgProviderData(provider);
                messengerContactList.add(messengerContact);
            }
        }
        checkMembership(messengerContactList);
        /*
         * LocationNo: not sure why. It may be related to "multisites", but then how
         * is each providers identified??  Adding it anyway.
         */
        setLocalLocationId(messengerContactList);
        Collections.sort(messengerContactList, new SortLastName());
        return messengerContactList;
    }

    /**
     * Add a new empty group for adding Messenger members.
     *
     * @param loggedInInfo
     * @param groupName
     * @param parentId
     * @return the new Group ID
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int addGroup(LoggedInInfo loggedInInfo, String groupName, int parentId) {
        lockGroupChange(loggedInInfo, parentId);
        Groups group = new Groups();
        group.setGroupDesc(validGroupName(groupName));
        group.setParentId(parentId);
        groupsDao.persist(group);
        return group.getId();
    }

    /**
     * Renames an existing non-root group under the same lock as creation and deletion, and writes the
     * address book of the clinic anew, which holds the names of the groups.
     *
     * @param info current user; requires administrator write privilege
     * @param groupId existing group identifier, greater than zero
     * @param groupName nonblank display name, at most 50 characters after trimming
     * @throws UnknownGroupException if the group was deleted or the root was selected
     * @throws IllegalArgumentException if the display name is invalid
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void renameGroup(LoggedInInfo info, int groupId, String groupName) {
        lockGroupChange(info, groupId);
        if (groupId == 0) throw new UnknownGroupException();
        Groups group = groupsDao.findForUpdate(groupId);
        group.setGroupDesc(validGroupName(groupName));
        groupsDao.merge(group);
        new MsgAddressBookMaker(oscarCommLocationsDao, groupsDao, groupMembersDao).updateAddressBook();
    }

    private static String validGroupName(String name) {
        String normalized = name == null ? "" : name.strip();
        if (normalized.isEmpty() || normalized.codePointCount(0, normalized.length()) > 50) {
            throw new IllegalArgumentException("Invalid Messenger group name");
        }
        return normalized;
    }

    private void lockGroupChange(LoggedInInfo info, int groupId) {
        if (!securityInfoManager.hasPrivilege(info, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        groupMembersDao.lockMembershipChanges();
        if (groupId < 0 || (groupId != 0 && groupsDao.findForUpdate(groupId) == null)) {
            throw new UnknownGroupException();
        }
    }

    /**
     * Remove all members from the given group and delete it from the database.
     * Members will still remain Messenger members.
     *
     * @param loggedInInfo
     * @param groupId
     * @return true if removed; false for the root or a missing group
     * @throws GroupHasChildrenException if deleting the group would orphan child groups
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean removeGroup(LoggedInInfo loggedInInfo, int groupId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        groupMembersDao.lockMembershipChanges();
        if (groupId <= 0 || groupsDao.findForUpdate(groupId) == null) return false;
        if (!groupsDao.findByParentId(groupId).isEmpty()) throw new GroupHasChildrenException();
        boolean removed = false;
        if (groupsDao.remove(groupId)) {
            // remove all members from this group id
            List<GroupMembers> groupMembers = groupMembersDao.findMembershipsForUpdate(groupId, null);
            for (GroupMembers groupMember : groupMembers) {
                ContactIdentifier contact = new ContactIdentifier();
                contact.setContactId(groupMember.getProviderNo());
                contact.setFacilityId(groupMember.getFacilityId());
                if (groupMembersDao.findMembershipsForUpdate(0, contact).isEmpty()) {
                    groupMember.setGroupId(0);
                    groupMembersDao.merge(groupMember);
                } else {
                    groupMembersDao.remove(groupMember.getId());
                }
            }

            removed = Boolean.TRUE;
        }
        return removed;
    }

    /**
     * Replaces legacy group selections atomically, validating the group before changing rows.
     *
     * @param info current user; requires administrator write privilege
     * @param groupId existing group identifier, or zero for the general registry
     * @param providers selected local providers; null or empty clears the group's selection
     * @throws UnknownGroupException if a non-root group no longer exists
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void replaceGroupMembers(LoggedInInfo info, int groupId, String[] providers) {
        lockGroupChange(info, groupId);
        Map<String, List<ContactIdentifier>> previousContacts = new HashMap<>();
        for (GroupMembers member : groupMembersDao.findMembershipsForUpdate(groupId, null)) {
            ContactIdentifier contact = new ContactIdentifier();
            contact.setContactId(member.getProviderNo());
            contact.setFacilityId(member.getFacilityId());
            contact.setClinicLocationNo(member.getClinicLocationNo());
            previousContacts.computeIfAbsent(member.getProviderNo(), _ -> new ArrayList<>()).add(contact);
            groupMembersDao.remove(member.getId());
        }
        if (providers != null) {
            for (String provider : new LinkedHashSet<>(Arrays.asList(providers))) {
                // The legacy form selects provider numbers only. Retain every existing
                // facility identity and location; newly selected providers are local.
                List<ContactIdentifier> contacts = previousContacts.get(provider);
                if (contacts == null) contacts = List.of(new ContactIdentifier(provider));
                for (ContactIdentifier contact : contacts) insertMemberUnderLock(contact, groupId);
            }
        }
    }

    public static class UnknownGroupException extends IllegalArgumentException {
        public UnknownGroupException() { super("Messenger group no longer exists"); }
    }

    /** Deletion was refused because the group's children must be removed first. */
    public static class GroupHasChildrenException extends IllegalArgumentException {
        public GroupHasChildrenException() { super("Messenger group has child groups"); }
    }

    /** Result of the atomic membership operation, including whether this request inserted it. */
    public record AddMemberResult(int id, boolean created) { }

    /** Compatibility entry point: return the existing id on a duplicate. */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int addMember(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier, int groupId) {
        lockGroupChange(loggedInInfo, groupId);
        return insertMemberUnderLock(contactIdentifier, groupId).id();
    }

    /**
     * Atomically create a membership and its registry entry, or report an existing membership.
     * READ_COMMITTED avoids a pre-lock permission-check snapshot on MariaDB 11.6+,
     * whose default snapshot isolation rejects rows inserted while this transaction waited.
     * The database coordination lock supplies serialization for membership writes.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public AddMemberResult addMemberIfAbsent(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier, int groupId) {
        lockGroupChange(loggedInInfo, groupId);
        return insertMemberUnderLock(contactIdentifier, groupId);
    }

    /** Caller holds the coordination/group locks in its public transactional entry point. */
    private AddMemberResult insertMemberUnderLock(ContactIdentifier contactIdentifier, int groupId) {
        List<GroupMembers> existing = groupMembersDao.findMembershipsForUpdate(groupId, contactIdentifier);
        if (!existing.isEmpty()) return new AddMemberResult(existing.getFirst().getId(), false);

        GroupMembers member = new GroupMembers();
        member.setFacilityId(contactIdentifier.getFacilityId());
        member.setGroupId(groupId);
        member.setProviderNo(contactIdentifier.getContactId());
        member.setClinicLocationNo(contactIdentifier.getClinicLocationNo());
        if (groupId > 0 && groupMembersDao.findMembershipsForUpdate(0, contactIdentifier).isEmpty()) {
            GroupMembers registered = new GroupMembers();
            BeanUtils.copyProperties(member, registered);
            registered.setGroupId(0);
            groupMembersDao.persist(registered);
        }
        groupMembersDao.persist(member);
        return new AddMemberResult(member.getId(), true);
    }

    /**
     * Remove a member from Messenger membership.
     * Member is also removed from all groups.
     *
     * @param loggedInInfo
     * @param contactIdentifier
     * @return
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean removeMember(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        groupMembersDao.lockMembershipChanges();
        List<GroupMembers> groupMembers = groupMembersDao.findMembershipsForUpdate(null, contactIdentifier);
        boolean removed = false;
        for (GroupMembers groupMember : groupMembers) {
            removed = groupMembersDao.remove(groupMember.getId());
        }
        return removed;
    }

    /**
     * Remove a messenger member from any given group.
     * Does not remove member from other groups or from the main messenger membership registry.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean removeGroupMember(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        groupMembersDao.lockMembershipChanges();
        List<GroupMembers> groupMembers = groupMembersDao.findMembershipsForUpdate(contactIdentifier.getGroupId(), contactIdentifier);
        boolean removed = false;
        for (GroupMembers groupMember : groupMembers) {
            removed = groupMembersDao.remove(groupMember.getId());
        }
        return removed;
    }

    public int getCurrentLocationId() {
        List<OscarCommLocations> oscarCommLocations = oscarCommLocationsDao.findByCurrent1(1);
        Integer oscarCommLocationsID = null;

        if (oscarCommLocations != null && !oscarCommLocations.isEmpty()) {
            oscarCommLocationsID = oscarCommLocations.get(0).getId();
        }

        if (oscarCommLocationsID == null) {
            oscarCommLocationsID = 0;
        }

        return oscarCommLocationsID;
    }

    private void setLocalLocationId(List<MsgProviderData> msgProviderDataList) {
        int currentLocationId = getCurrentLocationId();
        for (MsgProviderData msgProviderData : msgProviderDataList) {
            msgProviderData.getId().setClinicLocationNo(currentLocationId);
        }
    }

    /**
     * Report whether a contact is already a member of a group. Group {@code 0} is the general
     * Messenger membership registry, so {@code isGroupMember(info, contact, 0)} answers whether
     * the contact is a Messenger member at all.
     *
     * @param loggedInInfo the current user; requires {@code _admin} read
     * @param contactIdentifier the contact; only its contact id and facility id are compared
     * @param groupId the group to look in
     * @return {@code true} when a membership row already exists for that contact and group
     * @throws SecurityException if the user lacks {@code _admin} read
     */
    public boolean isGroupMember(LoggedInInfo loggedInInfo, ContactIdentifier contactIdentifier, int groupId) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        return findMembership(contactIdentifier, groupId) != null;
    }

    /**
     * Whether a provider number may be offered as a Messenger contact. {@code -1} is the
     * system account, and administrators deactivate a provider by renumbering it to another
     * negative value, so no negative number is a real, reachable contact.
     */
    static boolean isContactableProviderNo(String providerNo) {
        return providerNo != null && !providerNo.isEmpty() && !providerNo.startsWith("-");
    }

    /**
     * Find an existing membership row for the contact in the given group. The lookup uses a copy
     * of the identifier so the caller's {@code groupId} is never mutated. When legacy duplicate
     * rows already exist the first one is returned (the DAO caps the query at one row).
     */
    private GroupMembers findMembership(ContactIdentifier contactIdentifier, int groupId) {
        ContactIdentifier lookup = new ContactIdentifier();
        lookup.setContactId(contactIdentifier.getContactId());
        lookup.setFacilityId(contactIdentifier.getFacilityId());
        lookup.setGroupId(groupId);
        GroupMembers groupMember = groupMembersDao.findByIdentity(lookup);
        return groupMember != null && groupMember.getId() != null ? groupMember : null;
    }

    public boolean checkProviderStatus(String providerNo) {
        boolean status = Boolean.FALSE;
        Provider provider = providerDao.getProvider(providerNo);
        if ("1".equals(provider.getStatus())) {
            status = Boolean.TRUE;
        }
        return status;
    }

    /**
     * Helper class.
     * Sort MsgProviderData by last name.
     */
    private class SortLastName implements Comparator<MsgProviderData> {
        @Override
        public int compare(MsgProviderData o1, MsgProviderData o2) {
            if (o1 == null || o2 == null) {
                return -1;
            }
            return o1.getLastName().compareTo(o2.getLastName());
        }
    }

}
