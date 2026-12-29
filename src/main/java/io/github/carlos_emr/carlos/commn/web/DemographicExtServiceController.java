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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.util.Date;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.MachinePhoneInput;
import io.github.carlos_emr.carlos.phone.PatientPhoneCompanions;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

import io.github.carlos_emr.carlos.log.LogAction;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.util.LabelValueBean;

@PageController
public class DemographicExtServiceController extends PageSupport {
    private HttpServletRequest request = CurrentRequest.getRequest();
    private HttpServletResponse response = CurrentRequest.getResponse();
    private final DemographicExtDao demographicExtDao;
    private final SecurityInfoManager securityInfoManager;
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private final PlatformTransactionManager platformTransactionManager;
    private final DemographicDao demographicDao;

    public DemographicExtServiceController(DemographicExtDao demographicExtDao, SecurityInfoManager securityInfoManager,
            PlatformTransactionManager platformTransactionManager, DemographicDao demographicDao) {
        this.demographicExtDao = demographicExtDao;
        this.securityInfoManager = securityInfoManager;
        this.platformTransactionManager = platformTransactionManager;
        this.demographicDao = demographicDao;
    }

    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @RequestMapping(path = "/DemographicExtService", method = {RequestMethod.GET, RequestMethod.POST})
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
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
        String patient = request.getParameter("demographicNo");
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, patient, "_demographic", "w");
        int demographicNo = Integer.parseInt(patient);
        String requestedKey = request.getParameter("key");
        String value = request.getParameter("value");
        // The database collation decides which stored key a request matches. Lock before
        // looking it up so every spelling that resolves to the cell row uses the same transaction.
        String id = new TransactionTemplate(platformTransactionManager).execute(status -> {
            if (demographicDao.findForUpdate(demographicNo) == null) return "";
            DemographicExt row = writeExtension(demographicNo, requestedKey, value, providerNo);
            // An omitted or unchanged blank contact can legitimately have no physical row.
            return row == null ? "" : row.getId().toString();
        });
        String json = objectMapper.writeValueAsString(new LabelValueBean("id", id));
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().println(json);
        return NONE;
    }

    private DemographicExt writeExtension(int demographicNo, String requestedKey, String value, String providerNo) {
        DemographicExt row = demographicExtDao.getDemographicExt(demographicNo, requestedKey);
        // A case-insensitive database lookup can return a row with a different spelling.
        String key = row == null ? requestedKey : row.getKey();
        PhoneField contact = PhoneFields.find("demographicExt", key)
                .filter(field -> field.category() == PhoneField.Category.CONTACT).orElse(null);

        if (contact != null && value == null) return row;
        var input = contact == null ? null : MachinePhoneInput.read("eform-endpoint", "demographicExt", key,
                row == null ? null : row.storedValue(), value, null);
        if (input != null && !input.changed()) return row;
        String stored = input == null ? value : input.normalized();
        if (row == null) {
            row = new DemographicExt(providerNo, demographicNo, key, stored);
            row.setDateCreated(new Date());
            demographicExtDao.persist(row);
        } else {
            row.setValue(stored);
            demographicExtDao.merge(row);
        }
        if (input != null) PatientPhoneCompanions.record(demographicExtDao, demographicNo, providerNo, row, List.of(input));
        LogAction.addLog(providerNo, "write", row.getId().toString(), auditDetail(contact, key, value));
        return row;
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
