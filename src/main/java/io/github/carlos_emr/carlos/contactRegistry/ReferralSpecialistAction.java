/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.contactRegistry;

import io.github.carlos_emr.carlos.consultation.ReferralSpecialistService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

/** Consultation details and the separately authorized administrative directory. */
@Component("referralSpecialistAction")
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ReferralSpecialistAction extends ActionSupport {
    private final ReferralSpecialistService specialists;
    private final SecurityInfoManager security;

    public ReferralSpecialistAction(ReferralSpecialistService specialists, SecurityInfoManager security) {
        this.specialists = specialists;
        this.security = security;
    }

    /** Never serialize the directory record on the consultation form. */
    private record Details(String firstName, String lastName, String streetAddress, String annotation, Integer eformId) {}

    private LoggedInInfo requireRead(String object) {
        var user = LoggedInInfo.getLoggedInInfoFromSession(ServletActionContext.getRequest());
        if (!security.hasPrivilege(user, object, SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
        return user;
    }

    public String get() throws IOException {
        LoggedInInfo user = requireRead("_con");
        String value = ServletActionContext.getRequest().getParameter("id");
        if (value == null || value.isEmpty()) return NONE;

        var response = ServletActionContext.getResponse();
        int id;
        try {
            id = Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        var row = specialists.find(user, id);
        if (row != null) {
            JsonResponseWriter.write(response, new Details(row.getFirstName(), row.getLastName(),
                    row.getStreetAddress(), row.getAnnotation(), row.getEformId()));
        }
        return NONE;
    }

    public String search() throws IOException {
        LoggedInInfo user = requireRead("_admin");
        String keyword = ServletActionContext.getRequest().getParameter("keyword");
        if (keyword != null && !keyword.isEmpty()) {
            JsonResponseWriter.write(ServletActionContext.getResponse(), specialists.search(user, keyword));
        }
        return NONE;
    }
}
