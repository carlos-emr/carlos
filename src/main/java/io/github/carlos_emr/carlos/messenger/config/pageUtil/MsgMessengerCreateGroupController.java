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

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.MessengerGroupManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import io.github.carlos_emr.carlos.messenger.data.MsgAddressBookMaker;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 Action class for creating and renaming messenger groups in the OpenO EMR system.
 * 
 * <p>This action handles the creation of new messenger groups and the renaming of existing groups
 * within the healthcare provider organization structure. It enforces administrative privileges
 * and maintains the hierarchical group structure used for organizing healthcare providers
 * in the internal messaging system.</p>
 * 
 * <p>The action supports two operations:
 * <ul>
 *   <li>Type 1: Create a new group under a specified parent group</li>
 *   <li>Type 2: Rename an existing group</li>
 * </ul>
 * </p>
 * 
 * <p>After any group modification, the system's address book is automatically updated
 * to reflect the changes for all users.</p>
 * 
 * @version 1.0
 * @since 2002
 * @see MsgMessengerAdminController
 * @see MsgAddressBookMaker
 */
@PageController
public class MsgMessengerCreateGroupController extends PageSupport {
    private final transient MessengerGroupManager messengerGroupManager;
    private final transient SecurityInfoManager securityInfoManager;

    public MsgMessengerCreateGroupController(MessengerGroupManager messengerGroupManager, SecurityInfoManager securityInfoManager) {
        this.messengerGroupManager = messengerGroupManager;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Main execution method that handles group creation or renaming operations.
     * 
     * <p>This method performs the following steps:
     * <ol>
     *   <li>Validates that the current user has administrative write privileges</li>
     *   <li>Retrieves and validates the group name and operation type</li>
     *   <li>For type 1: Creates a new group with the specified parent</li>
     *   <li>For type 2: Renames an existing group</li>
     *   <li>Updates the system address book to reflect changes</li>
     * </ol>
     * </p>
     * 
     * Non-POST requests receive 405. Invalid names, identifiers, operations and stale groups
     * receive 400 without refreshing the address book.
     *
     * @return SUCCESS for a completed mutation, or NONE after an HTTP error response
     * @throws IOException if there's an I/O error during processing
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if the user lacks administrative privileges
     */
    @RequestMapping(path = "/messenger/AddGroup", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/config/MessengerAdmin.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response, @ModelAttribute MsgMessengerCreateGroupForm form)
            throws IOException, ServletException {

        // Enforce security: only administrators can create or modify groups
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }

        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String groupName = form.getGroupName();
        String parent = form.getParentID();
        String operation = form.getType2();
        try {
            int groupId = Integer.parseInt(parent);
            if (groupId < 0) throw new IllegalArgumentException("Invalid Messenger group id");
            if ("1".equals(operation)) {
                messengerGroupManager.addGroup(LoggedInInfo.getLoggedInInfoFromSession(request), groupName, groupId);
            } else if ("2".equals(operation)) {
                messengerGroupManager.renameGroup(LoggedInInfo.getLoggedInInfoFromSession(request), groupId, groupName);
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid Messenger group operation");
                return NONE;
            }
        } catch (IllegalArgumentException _) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid Messenger group request");
            return NONE;
        }
        new MsgAddressBookMaker().updateAddressBook();
        request.setAttribute("groupNo", parent);
        return SUCCESS;
    }
}
