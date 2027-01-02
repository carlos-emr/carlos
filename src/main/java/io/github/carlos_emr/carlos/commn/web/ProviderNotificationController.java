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

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.service.ProviderNotificationPersister;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Notes that a provider has seen a message about a resource, such as a warning of a drug. */
@Controller
public class ProviderNotificationController {

    private final ProviderNotificationPersister notifications;

    public ProviderNotificationController(ProviderNotificationPersister notifications) {
        this.notifications = notifications;
    }

    @PostMapping("/notification/create")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void create(@RequestParam String type, @RequestParam String id, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        if (StringUtils.length(type) > ProviderNotificationPersister.LONGEST
                || StringUtils.length(id) > ProviderNotificationPersister.LONGEST) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        JsonResponseWriter.write(response, Map.of("id", notifications.replace(user.getLoggedInProviderNo(), type, id),
                "status", "success"));
    }
}
