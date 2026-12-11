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
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.DemographicExt;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.phone.PhoneColumn;
import io.github.carlos_emr.carlos.phone.PhoneField;
import io.github.carlos_emr.carlos.phone.PhoneFieldKind;
import io.github.carlos_emr.carlos.phone.PhoneFields;
import io.github.carlos_emr.carlos.phone.PhoneNumberParser;
import io.github.carlos_emr.carlos.phone.PhoneReadContext;
import io.github.carlos_emr.carlos.phone.PhoneReading;
import io.github.carlos_emr.carlos.phone.PhoneRoute;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao;
import io.github.carlos_emr.carlos.phone.archive.PhoneOriginalRow;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.log.LogAction;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.util.LabelValueBean;

public class DemographicExtService2Action extends ActionSupport {
    private static final String CELL = "demo_cell";
    private static final String PREFERENCE = "phone_preference";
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
        DemographicExt row;
        if (CELL.equalsIgnoreCase(requestedKey) && value != null) {
            row = new TransactionTemplate(SpringUtils.getBean(PlatformTransactionManager.class)).execute(status -> {
                if (SpringUtils.getBean(DemographicDao.class).findForUpdate(demographicNo) == null) return null;
                return writeExtension(demographicNo, requestedKey, value, providerNo);
            });
        } else {
            row = writeExtension(demographicNo, requestedKey, value, providerNo);
        }

        String id = row == null ? "" : row.getId().toString();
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

        if (contact == null || !unchangedContact(row, value, contact.kind())) {
            PhoneReading reading = CELL.equals(key) ? PhoneNumberParser.read(value,
                    PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.MACHINE)) : null;
            String stored = reading == null || reading.outcome() == PhoneReading.Outcome.REFUSED
                    ? value : reading.number().stored();
            if (row == null) {
                row = new DemographicExt(providerNo, demographicNo, key, stored);
                row.setDateCreated(new Date());
                demographicExtDao.persist(row);
            } else {
                row.setValue(stored);
                demographicExtDao.merge(row);
            }
            if (reading != null) saveCellPreference(row, providerNo, value, reading);
            LogAction.addLog(providerNo, "write", row.getId().toString(), auditDetail(contact, key, value));
        }
        return row;
    }

    private void saveCellPreference(DemographicExt cell, String providerNo, String value, PhoneReading reading) {
        if (reading.markedPreferred() || reading.outcome() == PhoneReading.Outcome.EMPTY) {
            var preference = demographicExtDao.getLatestDemographicExt(cell.getDemographicNo(), PREFERENCE);
            if (preference != null && !PREFERENCE.equals(preference.getKey())) {
                throw new IllegalStateException("Patient's phone preference key collides with another chart field");
            }
            if (reading.markedPreferred()) {
                if (preference == null) preference = new DemographicExt(providerNo, cell.getDemographicNo(), PREFERENCE, "cell");
                else preference.setValue("cell");
                demographicExtDao.saveEntity(preference);
            } else if (preference != null && "cell".equals(preference.getValue())) {
                preference.setValue("");
                demographicExtDao.saveEntity(preference);
            }
        }
        if (reading.markedPreferred() || reading.fix() != null || reading.movedText() != null) {
            var detail = objectMapper.createObjectNode().put("markedPreferred", reading.markedPreferred());
            if (reading.movedText() != null) detail.put("movedText", reading.movedText());
            String fix = reading.fix() == null ? null : reading.fix().name();
            String rowKey = cell.getId().toString();
            var original = new PhoneOriginalRow(null, "machine", fix == null ? "formatted" : "typo-fixed",
                    "demographicExt", CELL, rowKey, value, cell.storedValue(), fix, detail.toString());
            SpringUtils.getBean(PhoneOriginalDao.class).save(List.of(original), rowKey);
        }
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
