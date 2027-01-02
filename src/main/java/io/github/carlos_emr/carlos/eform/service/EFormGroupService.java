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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.eform.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;

/**
 * The groups into which a clinic sorts the forms of its eForm library. A group is nothing but its name, so a group without
 * forms is kept by an entry for the form 0, which does not exist.
 *
 * @since 2026-12-31
 */
@Service
@Transactional
public class EFormGroupService {

    private static final int LONGEST_NAME = 20;
    private static final int NO_FORM = 0;
    private static final int NEXT_LINE = 0x0085;
    private static final int BYTE_ORDER_MARK = 0xfeff;

    private final EFormGroupDao groups;

    public EFormGroupService(EFormGroupDao groups) {
        this.groups = groups;
    }

    /** Whether a group can have this name: it fits into the column and something of it can be seen in the list. */
    public static boolean isUsableName(String name) {
        return name != null && name.codePointCount(0, name.length()) <= LONGEST_NAME
                && !name.codePoints().allMatch(EFormGroupService::isBlank);
    }

    private static boolean isBlank(int character) {
        // The last two come with pasted text and are not blanks for Java.
        return Character.isWhitespace(character) || Character.isSpaceChar(character) || character == NEXT_LINE
                || character == BYTE_ORDER_MARK;
    }

    /** Makes a group without forms. If there is one of this name, nothing changes. */
    public void create(String name) {
        groups.addActiveFormIfMissing(name, NO_FORM);
    }

    public void addForm(String name, int formId) {
        groups.addActiveFormIfMissing(name, formId);
    }

    public void removeForm(String name, int formId) {
        groups.deleteByNameAndFormId(name, formId);
    }

    /** Deletes the group. Its forms stay in the library. */
    public void delete(String name) {
        groups.deleteByName(name);
    }
}
