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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.providers.data.ProviderData;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for initiating a new message composition for a specific patient demographic.
 * 
 * <p>This action sets up the messaging session for composing a new message that will be
 * associated with a specific patient's demographic record. It's typically invoked from
 * a patient's chart or demographic view when a provider wants to send a message related
 * to that patient's care.</p>
 * 
 * <p>Key functionality:</p>
 * <ul>
 *   <li>Creates a new message session bean with provider context</li>
 *   <li>Validates write permissions for messaging operations</li>
 *   <li>Sets up the provider's name and number in the session</li>
 *   <li>Preserves the demographic number for message association</li>
 * </ul>
 * 
 * <p>This action serves as the entry point for demographic-specific messaging, ensuring
 * that messages can be properly linked to patient records for medical documentation
 * and care coordination purposes.</p>
 * 
 * @version 2.0
 * @since 2006
 * @see MsgSessionBean
 * @see ProviderData
 * @see MsgCreateMessageController
 */
@PageController
public class MsgSendDemographicMessageController extends PageSupport {
    /**
     * HTTP request object for accessing session and parameters.
     */
    HttpServletRequest request = CurrentRequest.getRequest();
    
    /**
     * HTTP response object, maintained for consistency but not actively used.
     */
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Security manager for enforcing write permissions on messaging operations.
     */
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgSendDemographicMessageController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgSendDemographicMessageController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the demographic message initialization workflow.
     * 
     * <p>This method performs the following operations:</p>
     * <ol>
     *   <li>Retrieves the current provider number from the session</li>
     *   <li>Validates that the user has write permissions for messaging</li>
     *   <li>Creates a new message session bean</li>
     *   <li>Sets the provider number and name in the session bean</li>
     *   <li>Stores the session bean for use in message composition</li>
     *   <li>Preserves the demographic number for message association</li>
     * </ol>
     * 
     * <p>After successful execution, the user is forwarded to the message
     * composition page with the session properly initialized and the
     * demographic context preserved.</p>
     * 
     * @return SUCCESS constant to forward to message composition page
     * @throws IOException if there's an I/O error
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if user lacks write permissions for messaging
     */
    @RequestMapping(path = "/messenger/SendDemoMessage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/messenger/CreateMessage.jsp")
    public String execute() throws IOException, ServletException {
        // Get current provider number from session
        String provNo = (String) request.getSession().getAttribute("user");

        // Verify user has write permission for messages
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_msg", "w", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        // Create and initialize new message session bean
        MsgSessionBean bean = new MsgSessionBean();
        bean.setProviderNo(provNo);
        
        // Set provider name using utility class
        // Note: Creating ProviderData instance is unnecessary here
        ProviderData pd = new ProviderData();
        bean.setUserName(ProviderData.getProviderName(provNo));

        // Store session bean and demographic context
        request.getSession().setAttribute("msgSessionBean", bean); // nosemgrep: tainted-session-from-http-request -- session bean built from authenticated providerNo and DAO-loaded provider name
        request.setAttribute("demographic_no", request.getParameter("demographic_no"));
        
        return SUCCESS;
    }
}
