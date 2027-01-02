/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.config.pageUtil;

import java.util.List;

/**
 * View model for {@code messenger/config/MessengerAdmin.jsp}.
 *
 * @param localContacts List&lt;Contact&gt; clinic providers available for the Messenger address book
 * @param groups        List&lt;Group&gt; configured contact groups with their members
 * @param settings      Settings endpoint URLs for {@code js/messenger/messengerAdmin.js}
 * @since 2026-12-31
 */
public record MessengerGroupAdminViewModel(
        List<Contact> localContacts,
        List<Group> groups,
        Settings settings) {

    public MessengerGroupAdminViewModel {
        localContacts = List.copyOf(localContacts);
        groups = List.copyOf(groups);
    }

    /**
     * One provider contact row.
     *
     * @param compositeId  String full composite identifier
     * @param memberKey    String provider-and-facility key used for duplicate detection
     * @param lastName     String provider last name
     * @param firstName    String provider first name
     * @param providerType String provider type label
     * @param member       boolean {@code true} when enabled in the Messenger directory
     */
    public record Contact(
            String compositeId,
            String memberKey,
            String lastName,
            String firstName,
            String providerType,
            boolean member) {
    }

    /**
     * One Messenger contact group tab and its member list.
     *
     * @param id          String group identifier
     * @param description String group display name
     * @param members     List&lt;Contact&gt; members belonging to this group
     */
    public record Group(String id, String description, List<Contact> members) {
        public Group {
            members = List.copyOf(members);
        }
    }

    /**
     * Endpoint addresses used by {@code js/messenger/messengerAdmin.js}.
     *
     * @param adminUrl             String address of the admin page for fragment reloads
     * @param addMemberUrl         String POST address to add a contact/group member
     * @param removeMemberUrl      String POST address to remove a contact from all groups
     * @param removeGroupMemberUrl String POST address to remove a member from one group
     * @param createGroupUrl       String POST address to create a group
     * @param deleteGroupUrl       String POST address to delete a group
     */
    public record Settings(
            String adminUrl,
            String addMemberUrl,
            String removeMemberUrl,
            String removeGroupMemberUrl,
            String createGroupUrl,
            String deleteGroupUrl) {
    }
}
