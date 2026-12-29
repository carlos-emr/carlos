/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.ResponseDefaultsFilter;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

/** {@code form/nativeHistory}: the saved records of one form of one patient, whether or not the form is installed. */
public class NativeHistory2Action extends ActionSupport {
    static final String ATTRIBUTE = "formHistory";
    private final transient HistoryPageAssembler pages;
    private final transient SecurityInfoManager security;
    private final transient FormAudit audit;

    public NativeHistory2Action(HistoryPageAssembler pages, SecurityInfoManager security, FormAudit audit) {
        this.pages = pages;
        this.security = security;
        this.audit = audit;
    }

    @Override
    public String execute() throws IOException, ServletException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        if (!FormRouteAction.reads(request)) {
            JsonReply.allowOnly(response, "GET, HEAD");
            return NONE;
        }
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (user == null) throw new SecurityException("missing required sec object (_form)");
        response.setHeader(ResponseDefaultsFilter.CONTENT_SECURITY_POLICY_HEADER, NativeForm2Action.POLICY);
        JsonReply.noStore(response);
        Locale locale = PageTexts.locale(user, request);
        FormAddress address = FormAddress.NONE;
        try {
            address = FormAddress.of(request).requirePatientAndForm();
            // These checks also lock the session of somebody who tries the chart of a blocked patient.
            String patient = Integer.toString(address.patient());
            String right = pages.right(address);
            PatientRecordAccess.require(security, user, patient, "_demographic", SecurityInfoManager.READ);
            PatientRecordAccess.require(security, user, patient, right, SecurityInfoManager.READ);
            Integer page = FormAddress.positive(request, "page");
            request.setAttribute(ATTRIBUTE, pages.page(user, locale, address.patient(), address.form(), page == null ? 1 : page));
            request.setAttribute(PageTexts.CONFIDENTIALITY, PageTexts.confidentiality());
            audit.write(user, FormAudit.Event.OPENED, address.form(), null, null, address.patient(), "history");
            return SUCCESS;
        } catch (RequestRefused refusal) {
            audit.write(user, FormAudit.Event.REFUSED, address, "invalid");
            FormExplanation.of(FormExplanation.Reason.INVALID, locale, null, null, null, 0).show(request, response);
            return NONE;
        } catch (SecurityException denied) {
            audit.write(user, FormAudit.Event.REFUSED, address, "denied");
            throw denied;
        }
    }
}
