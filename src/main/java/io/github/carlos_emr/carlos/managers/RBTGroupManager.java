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

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import io.github.carlos_emr.carlos.commn.dao.RBTGroupDao;
import io.github.carlos_emr.carlos.commn.model.RBTGroup;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;


@Service
public class RBTGroupManager {

    /** A refusal that the user can correct; its text is made for the page. Failures of the database keep their type. */
    public static final class GroupValidationException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        private GroupValidationException(String message) {
            super(message);
        }
    }

    /** Length of the {@code rbt_groups.group_name} column (varchar(255)), counted in Unicode code points. */
    public static final int MAX_GROUP_NAME_LENGTH = 255;

    /** What the page says about a group that somebody has deleted in the meantime. */
    public static final String NO_SUCH_GROUP = "This Report by Template group no longer exists";

    /** The template number of the row that stands for the group itself. */
    private static final int GROUP_ITSELF = 0;

    private final RBTGroupDao rbtGroupDao;
    private final SecurityInfoManager securityInfoManager;

    public RBTGroupManager(RBTGroupDao rbtGroupDao, SecurityInfoManager securityInfoManager) {
        this.rbtGroupDao = rbtGroupDao;
        this.securityInfoManager = securityInfoManager;
    }

    private void requireAdmin(LoggedInInfo loggedInInfo, String level) {
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", level, null)) {
            throw new AccessDeniedException("Unauthorised Access. Object[_admin]");
        }
    }

    /**
     * Removes all templates in a given template group and deletes the group from the database.
     *
     * @param loggedInInfo User current login information and credentials
     * @param name         Group name to be deleted
     */
    @Transactional
    public void delTemplateGroup(LoggedInInfo loggedInInfo, String name) {
        requireAdmin(loggedInInfo, SecurityInfoManager.WRITE);
        rbtGroupDao.deleteByName(name);
    }

    /**
     * Creates a group without templates. A row with the template number 0 stands for the group itself.
     *
     * @param loggedInInfo User current login information and credentials
     * @param groupName    Name of the new group
     * @throws GroupValidationException if the stripped group name is null, blank, longer than
     *                                  {@link #MAX_GROUP_NAME_LENGTH} code points, contains control
     *                                  characters or names a group that already exists
     */
    @Transactional
    public void createGroup(LoggedInInfo loggedInInfo, String groupName) {
        requireAdmin(loggedInInfo, SecurityInfoManager.WRITE);
        String name = validName(groupName);
        // rbt_groups uses a case- and accent-insensitive collation (utf8mb4_general_ci), so "Zoe" and "Zoë"
        // address the same group in every lookup and delete; a second group that the database cannot tell apart
        // would silently merge with, and be deleted with, the first. getByGroupName compares with the
        // database collation, so it is the right test. The page's JavaScript check is feedback only.
        if (!rbtGroupDao.getByGroupName(name).isEmpty()) {
            throw new GroupValidationException("A Report by Template group with this name already exists");
        }
        store(name, GROUP_ITSELF);
    }

    /**
     * Adds templates to a group: all of them or, when one cannot be stored, none. A template that is in the group
     * already keeps its one row.
     *
     * @param loggedInInfo User current login information and credentials
     * @param groupName    Name of the template group to add the templates to
     * @param templateIds  Numbers of the templates
     * @throws GroupValidationException if a number is not positive, for a name that {@link #createGroup} refuses, or
     *                                  if the group no longer exists
     */
    @Transactional
    public void addTemplatesToGroup(LoggedInInfo loggedInInfo, String groupName, List<Integer> templateIds) {
        requireAdmin(loggedInInfo, SecurityInfoManager.WRITE);
        if (templateIds.stream().anyMatch(id -> id == null || id <= GROUP_ITSELF)) {
            throw new GroupValidationException("Report by Template template IDs must be positive");
        }
        String name = validName(groupName);
        Set<Integer> members = rbtGroupDao.findByGroupNameForUpdate(name).stream().map(RBTGroup::getTemplateId)
                .collect(Collectors.toSet());
        if (members.isEmpty()) {
            throw new GroupValidationException(NO_SUCH_GROUP);
        }
        for (int templateId : templateIds) {
            if (members.add(templateId)) {
                store(name, templateId);
            }
        }
    }

    private void store(String groupName, int templateId) {
        RBTGroup rbtGroup = new RBTGroup();
        rbtGroup.setTemplateId(templateId);
        rbtGroup.setGroupName(groupName);
        rbtGroupDao.persist(rbtGroup);
    }

    private static String validName(String typed) {
        // The label is persisted exactly as typed (trimmed). It is user text, not Java source, so it is
        // NOT run through Encode.forJava (#5639): that rewrote apostrophes, accents and backslashes into
        // escape sequences that every later render then showed. Output encoding belongs at render time
        // (templateGroups.jsp / homePage.jsp use the CARLOS encoders), which is what keeps this safe.
        if (typed == null) {
            throw new GroupValidationException("Report by Template group name is required");
        }
        // Not String.trim()/strip(): trim() ignores Unicode spaces and strip() leaves no-break spaces
        // (NBSP) alone, while the page's JavaScript trim() removes both. Matching the browser keeps a
        // label the page treats as blank from being stored as an invisible group.
        String groupName = stripEdgeWhitespace(typed);
        if (groupName.isEmpty()) {
            throw new GroupValidationException("Report by Template group name is required");
        }
        // rbt_groups.group_name is varchar(255), which MariaDB counts in characters (code points), not
        // UTF-16 units; String.length() would reject 200 emoji that the column holds. Refuse rather than
        // let the database truncate or fail.
        if (groupName.codePointCount(0, groupName.length()) > MAX_GROUP_NAME_LENGTH) {
            throw new GroupValidationException(
                    "Report by Template group name exceeds " + MAX_GROUP_NAME_LENGTH + " characters");
        }
        // Control characters (NUL, newline, ...) are not valid label text and cannot survive the
        // HTML attribute round trip: the encoder replaces them, so the hidden groupName field would
        // name a different group than the stored one.
        if (groupName.chars().anyMatch(Character::isISOControl)) {
            throw new GroupValidationException("Report by Template group name contains control characters");
        }
        return groupName;
    }

    /**
     * Removes a template from an existing template group relationship
     *
     * @param loggedInInfo User current login information and credentials
     * @param groupName    Name of the template group from which to delete the template
     * @param tid          Template id of the template to delete from the group
     */
    @Transactional
    public void remTemplateFromGroup(LoggedInInfo loggedInInfo, String groupName, int tid) {
        requireAdmin(loggedInInfo, SecurityInfoManager.WRITE);

        rbtGroupDao.deleteByNameAndTemplateId(groupName, tid);
    }

    /**
     * Returns a list of template groups from the database
     *
     * @param loggedInInfo User current login information and credentials
     */
    public List<String> getTemplateGroups(LoggedInInfo loggedInInfo) {
        requireAdmin(loggedInInfo, SecurityInfoManager.READ);

        return rbtGroupDao.getGroupNames();
    }

    /**
     * Returns a list of templates in a given template group
     *
     * @param loggedInInfo User current login information and credentials
     * @param groupName    Name of the group to retrieve
     */
    public List<RBTGroup> getGroup(LoggedInInfo loggedInInfo, String groupName) {
        requireAdmin(loggedInInfo, SecurityInfoManager.READ);

        return rbtGroupDao.getByGroupName(groupName);
    }

    /**
     * Removes leading and trailing whitespace the way JavaScript's {@code String.trim()} does.
     *
     * <p>Not {@code String.trim()}/{@code strip()} (they miss Unicode spaces / no-break spaces) and not
     * a regular expression: the input is an unbounded request parameter, and an anchored
     * {@code [\s...]+$} pattern is quadratic on a long run of spaces followed by another character.
     * This is a single linear scan.</p>
     */
    private static String stripEdgeWhitespace(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && isEdgeWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && isEdgeWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(start, end);
    }

    /**
     * Whitespace as JavaScript's {@code String.trim()} defines it: ASCII whitespace, every Unicode space
     * separator (including no-break spaces), line/paragraph separators and the byte order mark.
     */
    private static boolean isEdgeWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r'
                || Character.isSpaceChar(c) || c == '\uFEFF';
    }

}
