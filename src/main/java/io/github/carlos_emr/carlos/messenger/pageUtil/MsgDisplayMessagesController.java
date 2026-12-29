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
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for displaying and managing the main message inbox/outbox interface.
 * 
 * <p>This action serves as the primary controller for the message listing interface,
 * handling message display, search functionality, bulk deletion, and read/unread
 * status operations. It manages the user's message view state through session beans
 * and provides different initialization paths based on how the user accesses the
 * messaging system.</p>
 *
 * <p>Key features:</p>
 * <ul>
 *   <li>Initializes message session for different access patterns</li>
 *   <li>Provides search and filter capabilities for messages</li>
 *   <li>Handles bulk message archiving (sets status to "del" via {@link MessageList#setDeleted(boolean)})</li>
 *   <li>Handles bulk mark-as-read and mark-as-unread operations</li>
 *   <li>Maintains view state across requests via session beans</li>
 * </ul>
 *
 * <p>Session initialization:</p>
 * <ul>
 *   <li>Always creates the session bean from the logged-in provider's session,
 *       looking up the provider name from the database</li>
 *   <li>If a valid session bean already exists for the logged-in user, reuses it</li>
 * </ul>
 *
 * <p>Operations:</p>
 * <ul>
 *   <li>btnSearch - Filters messages based on search string</li>
 *   <li>btnClearSearch - Removes active search filter</li>
 *   <li>btnDelete - Archives selected messages (sets status to deleted)</li>
 *   <li>btnRead - Marks selected messages as read</li>
 *   <li>btnUnread - Marks selected messages as unread</li>
 * </ul>
 * 
 * <p>Security:</p>
 * <ul>
 *   <li>Requires "_msg" read privilege for page load; mutation operations (delete, read,
 *       unread) additionally require write privilege</li>
 *   <li>Provider identity is always derived from the authenticated session, never from
 *       request parameters. Message operations are scoped to the authenticated provider
 *       by the DAO query layer, preventing cross-provider access.</li>
 *   <li>User names are always resolved from the database to prevent spoofing</li>
 * </ul>
 *
 * @version 2.0 Struts2 migration
 * @since 2003-07-21
 * @see MsgSessionBean
 * @see MsgDisplayMessagesBean
 * @see MsgBulkOperationHelper
 */
@PageController
public class MsgDisplayMessagesController extends PageSupport {
    /**
     * HTTP request object for accessing parameters and session.
     */
    HttpServletRequest request = CurrentRequest.getRequest();
    
    /**
     * HTTP response object used for redirect on session timeout.
     */
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Security manager for enforcing access control on messaging operations.
     */
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgDisplayMessagesController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgDisplayMessagesController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the message display and management workflow.
     * 
     * <p>This method handles multiple operations based on request parameters:</p>
     * <ol>
     *   <li>Validates security permissions for message access</li>
     *   <li>Initializes or retrieves the message session bean</li>
     *   <li>Processes search, clear search, delete, read, and unread operations</li>
     *   <li>Maintains view state through session beans</li>
     * </ol>
     * 
     * <p>Session initialization logic:</p>
     * <ul>
     *   <li>Always creates/refreshes session bean from the logged-in provider's session</li>
     *   <li>Reuses existing session bean if it already belongs to the logged-in user</li>
     * </ul>
     * 
     * <p>The method supports five main operations triggered by button parameters:</p>
     * <ul>
     *   <li>Search: Applies a text filter to the message list</li>
     *   <li>Clear Search: Removes any active filters</li>
     *   <li>Delete: Archives selected messages (sets status to deleted)</li>
     *   <li>Read: Marks selected messages as read</li>
     *   <li>Unread: Marks selected messages as unread</li>
     * </ul>
     * 
     * @return String "success" to forward to the message display page, or {@code null}
     *         if the response was redirected (e.g., session timeout redirect to index)
     * @throws IOException if there's an I/O error during redirect
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if no valid session exists, if the user lacks "_msg" read
     *         permissions (or write permissions for mutation operations), or if the provider
     *         record is not found in the database
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @RequestMapping(path = "/messenger/DisplayMessages", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/DisplayMessages.jsp")
    @SuppressFBWarnings(value = {"IMPROPER_UNICODE", "UNVALIDATED_REDIRECT"}, justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL")
    public String execute() throws IOException, ServletException {

        // Retrieve and validate logged-in provider session
        boolean mutation = request.getParameter("btnDelete") != null || request.getParameter("btnRead") != null
                || request.getParameter("btnUnread") != null;
        MsgSessionBean bean = null;
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            throw new SecurityException("No valid session found");
        }

        // Verify user has read permission for page load (mutation operations check write below)
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "r", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }
        if (mutation && !"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String loggedInProviderNo = loggedInInfo.getLoggedInProviderNo();

        if ("3".equals(request.getParameter("boxType"))
                && !MsgAttachmentAccess.canReadChart(loggedInInfo, request.getParameter("demographic_no"))) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Initialize forward location
        String findForward = "success";

        // Always derive provider identity from session — never from request parameters.
        // Reuse existing session bean if it belongs to the logged-in user; otherwise create new.
        bean = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");
        if (bean == null || !loggedInProviderNo.equals(bean.getProviderNo())) {
            ProviderManager2 providerManager = SpringUtils.getBean(ProviderManager2.class);
            Provider p = providerManager.getProvider(loggedInInfo, loggedInProviderNo);
            if (p == null) {
                MiscUtils.getLogger().error("Provider record not found for logged-in provider");
                throw new SecurityException("Unable to initialize messaging session: provider record not found");
            }
            bean = new MsgSessionBean();
            bean.setProviderNo(loggedInProviderNo);
            bean.setUserName(p.getFirstName() + " " + p.getLastName());
            request.getSession().setAttribute("msgSessionBean", bean); // nosemgrep: tainted-session-from-http-request -- session bean built from authenticated providerNo and DAO-loaded provider name
        }

        // Search and sort belong to this request, so another inbox window cannot change them.
        MsgDisplayMessagesBean displayMsgBean = new MsgDisplayMessagesBean();
        displayMsgBean.setProviderNo(loggedInInfo.getLoggedInProviderNo());
        if (request.getParameter("btnClearSearch") == null) {
            displayMsgBean.setFilter(request.getParameter("searchString"));
        }
        request.setAttribute("DisplayMessagesBeanId", displayMsgBean);

        if (request.getParameter("btnDelete") != null) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
                throw new SecurityException("missing required sec object (_msg) for write");
            }
            if (getMessageNo().length == 0) {
                MiscUtils.getLogger().info("No messages selected for deletion, returning back to page");
                return findForward;
            }
            MsgBulkOperationHelper.updateSelectedMessages(request, bean.getProviderNo(), getMessageNo(), msg -> msg.setDeleted(true));

        } else if (request.getParameter("btnRead") != null) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
                throw new SecurityException("missing required sec object (_msg) for write");
            }
            if (getMessageNo().length == 0) {
                MiscUtils.getLogger().info("No messages selected for marking as read, returning back to page");
                return findForward;
            }
            MsgBulkOperationHelper.updateSelectedMessages(request, bean.getProviderNo(), getMessageNo(), msg -> msg.setStatus(MessageList.STATUS_READ));

        } else if (request.getParameter("btnUnread") != null) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
                throw new SecurityException("missing required sec object (_msg) for write");
            }
            if (getMessageNo().length == 0) {
                MiscUtils.getLogger().info("No messages selected for marking as unread, returning back to page");
                return findForward;
            }
            MsgBulkOperationHelper.updateSelectedMessages(request, bean.getProviderNo(), getMessageNo(), msg -> msg.setStatus(MessageList.STATUS_NEW));

        } else {
            if ("POST".equalsIgnoreCase(request.getMethod())) {
                MiscUtils.getLogger().warn("POST with no recognized action in MsgDisplayMessagesController");
            }
        }

        return findForward;
    }

    /**
     * Array of message IDs selected for bulk operations (delete, mark read, mark unread).
     * Populated from form submission when user selects messages via checkboxes.
     */
    @FormField
    String[] messageNo;

    /**
     * Gets the array of message IDs selected for processing.
     *
     * @return String[] array of message IDs selected for processing, never null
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
     * <p>This method is called by the Struts framework when processing
     * form submissions containing selected messages. Used for deletion,
     * marking as read, and marking as unread operations.</p>
     *
     * @param mess String[] array of message IDs selected for processing
     */
    public void setMessageNo(String[] mess) {
        this.messageNo = mess;
    }
}
