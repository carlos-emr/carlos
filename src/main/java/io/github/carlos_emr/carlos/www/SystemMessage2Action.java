/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.www;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.Date;
import java.util.List;


import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.commn.dao.SystemMessageDao;
import io.github.carlos_emr.carlos.commn.model.SystemMessage;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.struts2.interceptor.parameter.StrutsParameter;

public class SystemMessage2Action extends MessageBannerAction {

    private static Logger logger = MiscUtils.getLogger();

    private SystemMessageDao systemMessageDao = SpringUtils.getBean(SystemMessageDao.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    protected SecurityInfoManager securityInfoManager() {
        return securityInfoManager;
    }

    @Override
    public String list() {
        List<SystemMessage> activeMessages = systemMessageDao.findAll();
        request.setAttribute("ActiveMessages", activeMessages);
        return "list";
    }

    @Override
    public String edit() {
        HttpSession session = LoggedInInfo.requireHttpSession(request);
        String messageId = request.getParameter("id");

        if (messageId != null) {
            int parsedId;
            try {
                parsedId = Integer.parseInt(messageId);
            } catch (NumberFormatException e) {
                logger.warn("Non-numeric message ID rejected: {}", messageId);
                return list();
            }

            SystemMessage msg = systemMessageDao.find(parsedId);

            if (msg == null) {
                session.removeAttribute("systemMessageId");
                addActionMessage(getText("system_message.missing"));
                return list();
            }
            session.setAttribute("systemMessageId", String.valueOf(msg.getId())); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): msg.getId() is DAO-sourced primary key
        } else {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- value is hardcoded empty string literal, not user input
            session.setAttribute("systemMessageId", "");
        }

        return "edit";
    }

    @Override
    public String save() {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        SystemMessage msg = this.getSystem_message();
        msg.setCreationDate(new Date());
        int messageId = 0;
        String messageId_str = (String) LoggedInInfo.requireHttpSession(request).getAttribute("systemMessageId");
        if (messageId_str != null && !messageId_str.isEmpty()) {
            try {
                messageId = Integer.valueOf(messageId_str).intValue();
            } catch (NumberFormatException e) {
                logger.warn("Non-numeric session message ID rejected: {}", messageId_str);
                return list();
            }
        }

        if (messageId > 0) {
            msg.setId(messageId);
            systemMessageDao.merge(msg);
        } else {
            // New message: ensure attacker cannot set ID via @StrutsParameter POST
            if (msg.getId() != null && msg.getId() > 0) {
                msg.setId(null);
            }
            systemMessageDao.persist(msg);
        }

        addActionMessage(getText("system_message.saved"));

        return list();
    }

    @Override
    public String view() {
        List<SystemMessage> messages = systemMessageDao.findAll();
        if (messages.size() > 0) {
            request.setAttribute("messages", messages);
        }
        return "view";
    }

    private SystemMessage system_message;

    @StrutsParameter(depth = 1)
    public SystemMessage getSystem_message() {
        return system_message;
    }

    @StrutsParameter
    public void setSystem_message(SystemMessage system_message) {
        this.system_message = system_message;
    }
}
