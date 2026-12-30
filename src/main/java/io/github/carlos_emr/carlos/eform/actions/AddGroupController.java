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


package io.github.carlos_emr.carlos.eform.actions;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.eform.EFormUtil;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

@PageController
public class AddGroupController extends PageSupport {
    private static final int GROUP_NAME_LIMIT = 20; // eform_groups.group_name

    @PostMapping("/eform/addGroup")
    @RequiresPrivilege(value = {"_admin.eform", "_admin"}, level = SecurityInfoManager.WRITE)
    public String execute(HttpServletRequest request,
            @RequestParam(required = false) String groupName) {
        if (groupName == null || groupName.codePointCount(0, groupName.length()) > GROUP_NAME_LIMIT
                || groupName.codePoints().allMatch(AddGroupController::isGroupSpace)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        EFormUtil.addEFormToGroup(groupName, "0");  //marker for group
        return REDIRECT + redirectTarget(request, groupName);
    }

    // Include nonbreaking spaces, the next-line character and the byte order mark used in pasted text.
    private static boolean isGroupSpace(int c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == 0x0085 || c == 0xfeff;
    }

    /**
     * Where the success redirect lands: the group just changed. A redirect, not a forward:
     * the groups page gate refuses POST, so the forward ended on "CARLOS Error: 405" (#4130).
     *
     * @return the application-relative groups page for this group, never null
     */
    String redirectTarget(HttpServletRequest request, String groupName) {
        return EFormGroupRedirect.toGroup(groupName, request);
    }
}
