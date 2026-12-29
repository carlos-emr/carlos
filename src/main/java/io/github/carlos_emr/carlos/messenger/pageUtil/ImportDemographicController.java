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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Struts2 action stub for the demographic import page.
 *
 * <p>This action previously handled cross-facility patient demographic import through
 * the removed Integrator system. It now serves as a no-op stub that preserves the
 * request routing, setting message display attributes and returning SUCCESS.</p>
 *
 * <p>Request parameters:</p>
 * <ul>
 *   <li>messageID - The associated message ID</li>
 * </ul>
 *
 * @version 3.0
 * @since 2019
 */
@PageController
public class ImportDemographicController extends PageSupport {
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ImportDemographicController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ImportDemographicController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    private static final Logger logger = LogManager.getLogger(ImportDemographicController.class);

    /**
     * The HTTP request object containing form parameters and session data.
     */
    HttpServletRequest request = CurrentRequest.getRequest();
    
    /**
     * The HTTP response object for sending responses back to the client.
     * Currently not used but maintained for potential future enhancements.
     */
    HttpServletResponse response = CurrentRequest.getResponse();

    /**
     * Sets message display attributes and returns SUCCESS.
     *
     * <p>Cross-facility demographic import functionality has been removed along with
     * the Integrator system. This method now only preserves the message ID and box type
     * for the DisplayMessages.jsp forward.</p>
     *
     * @return SUCCESS constant indicating successful execution and forward to DisplayMessages.jsp
     */
    @RequestMapping(path = "/messenger/ImportDemographic", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(forward = "/messenger/ViewMessage")
    public String execute() {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_msg", "w", null)) {
            throw new SecurityException("missing required sec object (_msg)");
        }

        logger.warn("ImportDemographicController invoked but cross-facility demographic import has been removed");
        String messageID = request.getParameter("messageID");

        request.setAttribute("boxType", "0");
        request.setAttribute("messageID", messageID);

        return SUCCESS;
    }
}
