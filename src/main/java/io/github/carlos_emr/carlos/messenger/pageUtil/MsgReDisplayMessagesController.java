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


package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.io.IOException;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for bulk message operations on the deleted/archived message view.
 *
 * <p>This action restores selected archived messages to the inbox by setting their
 * status to {@link MessageList#STATUS_READ "read"}.</p>
 *
 * <p>Key functionality:</p>
 * <ul>
 *   <li>Validates write permissions for messaging operations</li>
 *   <li>Processes an array of message IDs for the restore operation</li>
 *   <li>Updates message status to "read" in the database for each selected message</li>
 *   <li>Returns to the message display page with updated statuses</li>
 * </ul>
 *
 * <p>Important notes:</p>
 * <ul>
 *   <li>The action requires an active session with a MsgSessionBean</li>
 *   <li>Each message is individually updated in the database (not batch processed)</li>
 * </ul>
 *
 * @version 2.0 Struts2 migration
 * @since 2003-07-21
 * @see MsgBulkOperationHelper
 * @see MsgSessionBean
 * @see MsgDisplayMessagesController
 */
@PageController
public class MsgReDisplayMessagesController extends PageSupport {
    /**
     * HTTP request object for accessing session and parameters.
     */
    HttpServletRequest request = CurrentRequest.getRequest();
    
    /**
     * HTTP response object used for redirect on session timeout.
     */
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Security manager for enforcing write permissions on messaging operations.
     */
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgReDisplayMessagesController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgReDisplayMessagesController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the bulk message operation for selected messages.
     *
     * <p>This method performs the following operations:</p>
     * <ol>
     *   <li>Validates that the user has write permissions for messaging</li>
     *   <li>Retrieves the message session bean from the HTTP session</li>
     *   <li>Restores selected messages from the archive by setting their status to read</li>
     *   <li>Returns success to redisplay the updated message list</li>
     * </ol>
     * 
     * @return SUCCESS to redisplay the message list, or NONE if the action handled the response
     * @throws IOException if there's an I/O error during redirect
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if user lacks "_msg" write permissions, or if the session
     *         bean's provider does not match the logged-in user (defensive check)
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/messenger/ReDisplayMessages", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/DisplayMessages.jsp")
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws IOException, ServletException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        // Validate session and permissions
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        // Retrieve session bean for provider context
        MsgSessionBean bean = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");

        if (bean == null) {
            MiscUtils.getLogger().warn("MsgSessionBean is null in MsgReDisplayMessagesController; redirecting to login.");
            response.sendRedirect(request.getContextPath() + "/index");
            return NONE;
        }

        // Defensive check: verify the session bean's provider matches the logged-in user.
        // MsgDisplayMessagesController always creates the bean from session, so this guard
        // should never trigger under normal operation. Retained as defense-in-depth to
        // ensure fail-closed behavior if session state is corrupted.
        if (!loggedInInfo.getLoggedInProviderNo().equals(bean.getProviderNo())) {
            throw new SecurityException("Cannot access another provider's messages");
        }

        String providerNo = bean.getProviderNo();

        // Check if there are messages to process
        if (messageNo == null || messageNo.length == 0) {
            return SUCCESS;
        }

        // Delegate to shared helper which validates IDs and logs failures per-message
        MsgBulkOperationHelper.updateSelectedMessages(
                request, providerNo, messageNo,
                msg -> msg.setStatus(MessageList.STATUS_READ));

        return SUCCESS;
    }

    /**
     * Array of message IDs selected for the unarchive (restore) operation.
     */
    @FormField
    String[] messageNo;

    /**
     * Gets the array of message IDs selected for processing.
     *
     * @return String[] array of message IDs, never null
     */
    public String[] getMessageNo() {
        if (messageNo == null) {
            messageNo = new String[]{};
        }
        return messageNo;
    }

    /**
     * Sets the array of message IDs for bulk operations.
     *
     * @param mess String[] array of message IDs selected for processing
     */
    public void setMessageNo(String[] mess) {
        this.messageNo = mess;
    }
}
