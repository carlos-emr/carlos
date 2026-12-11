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
package io.github.carlos_emr.carlos.commn.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.util.LabelValueBean;

public class DemographicExtService2Action extends ActionSupport {
    private HttpServletRequest request = ServletActionContext.getRequest();
    private HttpServletResponse response = ServletActionContext.getResponse();
    private DemographicExtDao demographicExtDao = SpringUtils.getBean(DemographicExtDao.class);
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    @Override
    public String execute() throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "w", null)) {
            throw new SecurityException("missing required sec object (_demographic)");
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        int demographicNo = Integer.parseInt(request.getParameter("demographicNo"));
        String requestedKey = request.getParameter("key");
        String value = request.getParameter("value");
        DemographicExt row = demographicExtDao.getDemographicExt(demographicNo, requestedKey);
        // A case-insensitive database lookup can return a row with a different spelling.
        String key = row == null ? requestedKey : row.getKey();
        PhoneField contact = PhoneFields.find("demographicExt", key)
                .filter(field -> field.category() == PhoneField.Category.CONTACT).orElse(null);

        if (contact == null || !unchangedContact(row, value, contact.kind())) {
            if (row == null) {
                row = new DemographicExt(providerNo, demographicNo, key, value);
                row.setDateCreated(new Date());
                demographicExtDao.persist(row);
            } else {
                row.setValue(value);
                demographicExtDao.merge(row);
            }
            LogAction.addLog(providerNo, "write", row.getId().toString(), auditDetail(contact, key, value));
        }

        String id = row == null ? "" : row.getId().toString();
        String json = objectMapper.writeValueAsString(new LabelValueBean("id", id));
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().println(json);
        return NONE;
    }

    private static boolean unchangedContact(DemographicExt row, String typed, PhoneFieldKind kind) {
        if (typed == null) {
            return true; // An omitted form field leaves the extra alone.
        }
        String current = null;
        if (row != null) {
            current = kind == PhoneFieldKind.EXTENSION ? row.getValue() : row.valueAsNumber().stored();
        }
        return PhoneColumn.unchanged(current, typed, kind);
    }

    private static String auditDetail(PhoneField contact, String key, String value) {
        if (contact != null) {
            return contact.key();
        }
        if ("informedConsent".equals(key) && ("yes".equals(value) || "no".equals(value))) {
            return value;
        }
        return "demographicExt.value";
    }
}
