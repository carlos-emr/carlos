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
package io.github.carlos_emr.carlos.commn.web;

import java.io.OutputStreamWriter;
import java.io.Writer;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.commn.dao.UserDSMessagePrefsDao;
import io.github.carlos_emr.carlos.commn.model.UserDSMessagePrefs;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Creates a providers notification record.
 */
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

@PageController
public class ProviderNotificationController extends PageSupport {
    private final SecurityInfoManager securityInfoManager;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private static Logger logger = MiscUtils.getLogger();

    private final UserDSMessagePrefsDao userDsMessagePrefsDao;

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public ProviderNotificationController(SecurityInfoManager securityInfoManager,
            UserDSMessagePrefsDao userDsMessagePrefsDao) {
        this.securityInfoManager = securityInfoManager;
        this.userDsMessagePrefsDao = userDsMessagePrefsDao;
    }

    @RequestMapping(path = "/notification/create", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String resourceId = request.getParameter("id");
        String resourceType = request.getParameter("type");

        if (logger.isDebugEnabled()) {
            logger.debug("Processing notification");
        }

        List<UserDSMessagePrefs> prefs = userDsMessagePrefsDao.findMessages(providerNo, resourceType, resourceId, false);
        for (UserDSMessagePrefs p : prefs) {
            p.setArchived(true);
            userDsMessagePrefsDao.merge(p);
        }

        UserDSMessagePrefs pref = new UserDSMessagePrefs();
        pref.setProviderNo(providerNo);
        pref.setResourceId(resourceId);
        pref.setResourceType(resourceType);
        pref.setArchived(false);
        pref.setResourceUpdatedDate(new Date());

        userDsMessagePrefsDao.persist(pref);

        ObjectNode json = objectMapper.createObjectNode();
        json.put("id", pref.getId());
        json.put("status", "success");

        Writer writer = null;
        try {
            writer = new OutputStreamWriter(response.getOutputStream());
            writer.write(objectMapper.writeValueAsString(json));
            writer.flush();
        } finally {
            writer.close();
        }

        return null;
    }


}
