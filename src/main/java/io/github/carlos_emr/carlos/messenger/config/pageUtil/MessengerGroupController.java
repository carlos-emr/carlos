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

package io.github.carlos_emr.carlos.messenger.config.pageUtil;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Groups;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.messenger.data.ContactIdentifier;
import io.github.carlos_emr.carlos.messenger.data.MsgProviderData;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * The contacts of the messenger and the groups they stand in. The page sends every change by script and looks at
 * the status of the answer.
 */
@Controller
public class MessengerGroupController {

    /** The number of a provider, then up to three numbers: the facility, the clinic location and the group. */
    private static final Pattern CONTACT = Pattern.compile("\\w{1,6}(?:-\\d+){0,3}");

    private final MessengerGroupManager messengerGroupManager;

    public MessengerGroupController(MessengerGroupManager messengerGroupManager) {
        this.messengerGroupManager = messengerGroupManager;
    }

    @GetMapping(path = "/messenger",
            params = {"method!=add", "method!=remove", "method!=create", "method!=delete", "method!=update"})
    @RequiresPrivilege("_admin")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        Map<Groups, List<MsgProviderData>> rawGroups = messengerGroupManager.getAllGroupsWithMembers(user);
        List<MsgProviderData> rawContacts = messengerGroupManager.getAllLocalMessengerContactList(user);
        List<MessengerGroupAdminViewModel.Contact> contacts = mapContacts(rawContacts);
        List<MessengerGroupAdminViewModel.Group> groups = mapGroups(rawGroups);
        MessengerGroupAdminViewModel.Settings settings = new MessengerGroupAdminViewModel.Settings(
                ctx + "/messenger",
                ctx + "/messenger/AddMember",
                ctx + "/messenger/RemoveMember",
                ctx + "/messenger/RemoveGroupMember",
                ctx + "/messenger/CreateGroup",
                ctx + "/messenger/DeleteGroup");
        model.addAttribute("page", new MessengerGroupAdminViewModel(contacts, groups, settings));
        return "messenger/config/MessengerAdmin";
    }

    private static List<MessengerGroupAdminViewModel.Contact> mapContacts(List<MsgProviderData> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<MessengerGroupAdminViewModel.Contact> contacts = new ArrayList<>(raw.size());
        for (MsgProviderData data : raw) {
            ContactIdentifier id = data.getId();
            String compositeId = id == null || id.getCompositeId() == null ? "" : id.getCompositeId();
            String memberKey = id == null ? "" : (id.getContactId() == null ? "" : id.getContactId()) + "-" + id.getFacilityId();
            contacts.add(new MessengerGroupAdminViewModel.Contact(
                    compositeId,
                    memberKey,
                    data.getLastName() == null ? "" : data.getLastName(),
                    data.getFirstName() == null ? "" : data.getFirstName(),
                    data.getProviderType() == null ? "" : data.getProviderType(),
                    data.isMember()));
        }
        return contacts;
    }

    private static List<MessengerGroupAdminViewModel.Group> mapGroups(Map<Groups, List<MsgProviderData>> raw) {
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<MessengerGroupAdminViewModel.Group> groups = new ArrayList<>(raw.size());
        for (Map.Entry<Groups, List<MsgProviderData>> entry : raw.entrySet()) {
            Groups group = entry.getKey();
            groups.add(new MessengerGroupAdminViewModel.Group(
                    group.getId() == null ? "" : group.getId().toString(),
                    group.getGroupDesc() == null ? "" : group.getGroupDesc(),
                    mapContacts(entry.getValue())));
        }
        return groups;
    }

    /**
     * Makes a provider a contact of the messenger, and a member of the group if there is one. The answer for a
     * member that is there already is 409, because a second row would deliver every message twice.
     */
    @PostMapping("/messenger/AddMember")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void addMember(@RequestParam String member, @RequestParam(defaultValue = "0") int group,
            LoggedInInfo user, HttpServletResponse response) throws IOException {
        boolean added;
        try {
            added = messengerGroupManager.addMemberIfAbsent(user, contact(member), group).created();
        } catch (MessengerGroupManager.UnknownGroupException deleted) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, deleted);
        }
        if (added) {
            JsonResponseWriter.write(response, Map.of("success", true));
        } else {
            conflict(response, "duplicate");
        }
    }

    /** The provider is no contact of the messenger any more, and leaves every group. */
    @PostMapping("/messenger/RemoveMember")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void removeMember(@RequestParam String member, LoggedInInfo user, HttpServletResponse response) {
        messengerGroupManager.removeMember(user, contact(member));
        response.setStatus(HttpServletResponse.SC_OK);
    }

    /** The provider leaves this group only and stays a contact. */
    @PostMapping("/messenger/RemoveGroupMember")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void removeGroupMember(@RequestParam String member, @RequestParam int group,
            LoggedInInfo user, HttpServletResponse response) {
        if (group <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        ContactIdentifier contact = contact(member);
        contact.setGroupId(group);
        messengerGroupManager.removeGroupMember(user, contact);
        response.setStatus(HttpServletResponse.SC_OK);
    }

    @PostMapping("/messenger/CreateGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void createGroup(@RequestParam String groupName, @RequestParam(defaultValue = "0") int parentId,
            LoggedInInfo user, HttpServletResponse response) {
        try {
            messengerGroupManager.addGroup(user, groupName, parentId);
        } catch (IllegalArgumentException unusable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unusable);
        }
        response.setStatus(HttpServletResponse.SC_OK);
    }

    @PostMapping("/messenger/RenameGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public String renameGroup(@RequestParam int group, @RequestParam String groupName, LoggedInInfo user) {
        try {
            messengerGroupManager.renameGroup(user, group, groupName);
        } catch (IllegalArgumentException unusable) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, unusable);
        }
        return "redirect:/messenger";
    }

    /** The members stay contacts. A group with groups below it is not deleted: the answer is 409. */
    @PostMapping("/messenger/DeleteGroup")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void deleteGroup(@RequestParam int group, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        try {
            if (!messengerGroupManager.removeGroup(user, group)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            response.setStatus(HttpServletResponse.SC_OK);
        } catch (MessengerGroupManager.GroupHasChildrenException inUse) {
            conflict(response, "children");
        }
    }

    private static void conflict(HttpServletResponse response, String reason) throws IOException {
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        JsonResponseWriter.write(response, new Refusal(false, reason));
    }

    private static ContactIdentifier contact(String member) {
        if (!CONTACT.matcher(member).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String[] parts = member.split("-");
        ContactIdentifier contact = new ContactIdentifier();
        contact.setContactId(parts[0]);
        try {
            if (parts.length > 1) {
                contact.setFacilityId(Integer.parseInt(parts[1]));
            }
            if (parts.length > 2) {
                contact.setClinicLocationNo(Integer.parseInt(parts[2]));
            }
            if (parts.length > 3) {
                contact.setGroupId(Integer.parseInt(parts[3]));
            }
        } catch (NumberFormatException tooLarge) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, null, tooLarge);
        }
        return contact;
    }

    private record Refusal(boolean success, String reason) {
    }
}
