/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: rewritten from WLWaitingListNameUtil.java and WLEditWaitingListName2Action.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.waitinglist.service;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.WaitingListDao;
import io.github.carlos_emr.carlos.commn.dao.WaitingListNameDao;
import io.github.carlos_emr.carlos.commn.model.WaitingListName;

/**
 * Creates, renames and removes the waiting lists of a schedule group.
 *
 * <p>Only its own group changes a list, and a list that is removed stays as history. A name that a current list of the group
 * has is refused. The table has no unique key for it, so two users who create the same name at the same moment both get a
 * list.</p>
 *
 * @since 2026-12-31
 */
@Service
public class WaitingListNameService {

    /** {@code waitingListName.name} is VARCHAR(80). */
    public static final int NAME_MAX_LENGTH = 80;

    /** What became of a change. Nothing is stored unless it is {@link #DONE}. */
    public enum Outcome {
        DONE,
        NO_GROUP,
        NO_LIST_CHOSEN,
        NO_NAME,
        NAME_TOO_LONG,
        /** Another current list of the group has the name. */
        NAME_EXISTS,
        /** Patients are on the list. */
        IN_USE,
        /** The group has no such list, or it was removed in the meantime. */
        NO_SUCH_LIST
    }

    private final WaitingListNameDao lists;
    private final WaitingListDao entries;

    public WaitingListNameService(WaitingListNameDao lists, WaitingListDao entries) {
        this.lists = lists;
        this.entries = entries;
    }

    /** @param provider who creates the list */
    @Transactional
    public Outcome create(String group, String name, String provider) {
        Outcome problem = StringUtils.isBlank(group) ? Outcome.NO_GROUP : checked(group, name);
        if (problem != Outcome.DONE) {
            return problem;
        }
        WaitingListName list = new WaitingListName();
        list.setName(name);
        list.setGroupNo(group);
        list.setProviderNo(provider);
        list.setIsHistory("N");
        lists.persist(list);
        return Outcome.DONE;
    }

    @Transactional
    public Outcome rename(String group, int listId, String name) {
        WaitingListName list = lists.lockForMembershipChange(listId);
        Outcome problem = checked(group, listId, list);
        if (problem == Outcome.DONE) {
            problem = checked(group, name);
        }
        if (problem == Outcome.DONE) {
            list.setName(name);
        }
        return problem;
    }

    /** Removes a list on which nobody is. While its row is locked, nobody can be added to it. */
    @Transactional
    public Outcome remove(String group, int listId) {
        WaitingListName list = lists.lockForMembershipChange(listId);
        Outcome problem = checked(group, listId, list);
        if (problem == Outcome.DONE && !entries.findByWaitingListId(listId).isEmpty()) {
            problem = Outcome.IN_USE;
        }
        if (problem == Outcome.DONE) {
            list.setIsHistory("Y");
        }
        return problem;
    }

    private static Outcome checked(String group, int listId, WaitingListName list) {
        if (listId <= 0) {
            return Outcome.NO_LIST_CHOSEN;
        }
        boolean own = list != null && StringUtils.isNotBlank(group) && group.equals(list.getGroupNo());
        return own && !"Y".equals(list.getIsHistory()) ? Outcome.DONE : Outcome.NO_SUCH_LIST;
    }

    private Outcome checked(String group, String name) {
        if (StringUtils.isBlank(name)) {
            return Outcome.NO_NAME;
        }
        if (name.codePointCount(0, name.length()) > NAME_MAX_LENGTH) {
            return Outcome.NAME_TOO_LONG;
        }
        return lists.findCurrentByNameAndGroup(name, group).isEmpty() ? Outcome.DONE : Outcome.NAME_EXISTS;
    }
}
