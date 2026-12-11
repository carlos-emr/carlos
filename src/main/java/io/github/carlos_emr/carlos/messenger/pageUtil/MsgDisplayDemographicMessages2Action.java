/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import org.apache.logging.log4j.Logger;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.commn.dao.MsgDemoMapDao;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.messenger.util.MsgDemoMap;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;


/**
 * Struts2 action for displaying and managing messages associated with a specific patient demographic.
 * 
 * <p>This action provides functionality to view all messages linked to a particular patient
 * (demographic) record and allows unlinking selected messages from that patient. It serves
 * as the patient-centric view of the messaging system, showing all communications related
 * to a specific patient's care.</p>
 * 
 * <p>Key features:</p>
 * <ul>
 *   <li>Displays all messages linked to a specific demographic number</li>
 *   <li>Allows unlinking multiple messages from the patient record</li>
 *   <li>Initializes message session bean if not present</li>
 *   <li>Enforces security permissions for message access</li>
 * </ul>
 * 
 * <p>The action operates in two modes:</p>
 * <ul>
 *   <li><b>Display Mode:</b> Shows messages linked to the demographic</li>
 *   <li><b>Unlink Mode:</b> Removes association between selected messages and the patient</li>
 * </ul>
 * 
 * <p>Security: The shared list requires patient-specific messaging and demographic read
 * privileges and access to that patient's record. Unlinking requires POST, messaging write
 * privilege and local sender/recipient access to every selected message before any write.</p>
 * 
 * <p>Request parameters:</p>
 * <ul>
 *   <li>demographic_no - The patient's demographic number</li>
 *   <li>userName - The current user's name</li>
 *   <li>messageNo - Array of message IDs to unlink (optional)</li>
 * </ul>
 * 
 * @version 2.0
 * @since 2005
 * @see MsgSessionBean
 * @see MsgDemoMap
 * @see MsgDisplayMessagesBean
 */
public class MsgDisplayDemographicMessages2Action extends ActionSupport {
    /**
     * HTTP request object for accessing session and parameters.
     */
    HttpServletRequest request = ServletActionContext.getRequest();
    
    /**
     * HTTP response object, maintained for consistency but not actively used.
     */
    HttpServletResponse response = ServletActionContext.getResponse();

    /**
     * Security manager for enforcing access control on message operations.
     */
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public MsgDisplayDemographicMessages2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public MsgDisplayDemographicMessages2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the demographic message display and management workflow.
     * 
     * <p>This method performs the following operations:</p>
     * <ol>
     *   <li>Validates security permissions for message access</li>
     *   <li>Initializes or retrieves the message session bean</li>
     *   <li>Processes any message unlinking requests</li>
     *   <li>Prepares the view for displaying demographic-linked messages</li>
     * </ol>
     * 
     * <p>If the session bean doesn't exist, it creates a new one and initializes it
     * with the current provider number, username, and demographic number. This ensures
     * the session maintains context about which patient's messages are being viewed.</p>
     * 
     * <p>When messageNo array is provided, the method iterates through each message ID
     * and removes its association with the current demographic, effectively unlinking
     * those messages from the patient's record.</p>
     * 
     * @return "demoMsg" to forward to the demographic messages display page,
     *         or "error" if required parameters are missing
     * @throws IOException if there's an I/O error
     * @throws ServletException if there's a servlet processing error
     * @throws SecurityException if the user lacks required permissions
     */
    public String execute()
            throws IOException, ServletException {

        // Verify user has permission to read messages
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_msg", "r", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }


        MiscUtils.getLogger().debug("this is displayDemographicMessages.Action");

        // Retrieve or create the message session bean
        MsgSessionBean bean = (MsgSessionBean) request.getSession().getAttribute("msgSessionBean");

        if (bean == null) {
            // Create new session bean for first-time access
            bean = new MsgSessionBean();
            String providerNo = (String) request.getSession().getAttribute("user");
            String userName = request.getParameter("userName");
            String demographicNo = request.getParameter("demographic_no");
            
            // Validate required parameters before proceeding
            if (providerNo == null || userName == null || demographicNo == null) {
                MiscUtils.getLogger().error("Missing required parameters: providerNo={}, userName={}, demographic_no={}",
                    providerNo != null ? "present" : "null",
                    userName != null ? "present" : "null",
                    demographicNo != null ? "present" : "null");
                return "error"; 
            }

            // Validate demographicNo is numeric before storing in session bean
            if (!demographicNo.matches("\\d+")) {
                Logger logger = MiscUtils.getLogger();
                if (logger.isErrorEnabled()) {
                    logger.error("Invalid non-numeric demographic_no received; value omitted from log");
                }
                // Clear any stale session bean to prevent PHI leakage from a previous request
                request.getSession().removeAttribute("msgSessionBean");
                return "error";
            }
            
            // Initialize the session bean with demographic context
            bean.setProviderNo(providerNo);
            bean.setUserName(userName);
            bean.setDemographic_no(demographicNo);

            // demographicNo validated as numeric; userName is unsanitized — JSPs must use OWASP encoding
            request.getSession().setAttribute("msgSessionBean", bean); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
            Logger logger = MiscUtils.getLogger();
            if (logger.isDebugEnabled()) {
                String safeProvider = LogSafe.sanitize(providerNo);
                logger.debug("Created new MsgSessionBean for providers: {}", safeProvider);
            }
        }

        if (!MsgAttachmentAccess.canReadChart(LoggedInInfo.getLoggedInInfoFromSession(request),
                request.getParameter("demographic_no"))) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // Process message unlinking if requested
        if (messageNo != null && messageNo.length > 0) {
            if (!"POST".equals(request.getMethod())) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
            if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_msg", "w", null)) {
                throw new SecurityException("missing required sec object (_msg)");
            }
            // Validate the complete selection before changing any links.
            for (String selectedMessage : messageNo) {
                if (MsgAttachmentAccess.find(LoggedInInfo.getLoggedInInfoFromSession(request),
                        io.github.carlos_emr.carlos.util.ConversionUtils.fromIntString(selectedMessage)) == null) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return NONE;
                }
            }
            MsgDemoMapDao msgDemoMap = SpringUtils.getBean(MsgDemoMapDao.class);
            // Unlink each selected message from the demographic
            for (int i = 0; i < messageNo.length; i++) {
                msgDemoMap.remove(io.github.carlos_emr.carlos.util.ConversionUtils.fromIntString(messageNo[i]),
                        io.github.carlos_emr.carlos.util.ConversionUtils.fromIntString(request.getParameter("demographic_no")));
            }
        }

        return "demoMsg";
    }


    /**
     * Array of message IDs to be unlinked from the demographic.
     * Populated from form submission when user selects messages to unlink.
     */
    String[] messageNo;

    /**
     * Gets the array of message IDs selected for unlinking.
     * 
     * <p>This method ensures that a non-null array is always returned,
     * initializing an empty array if messageNo is null to prevent
     * NullPointerExceptions in calling code.</p>
     *
     * @return String[] array of message IDs to unlink, never null
     */
    public String[] getMessageNo() {
        if (messageNo == null) {
            messageNo = new String[]{};
        }
        return messageNo;
    }

    /**
     * Sets the array of message IDs to be unlinked from the demographic.
     * 
     * <p>This method is called by the Struts framework when processing
     * form submissions containing selected messages for unlinking.</p>
     *
     * @param mess String[] array of message IDs selected for unlinking
     */
    @StrutsParameter
    public void setMessageNo(String[] mess) {
        this.messageNo = mess;
    }
}
