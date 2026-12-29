/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * What a provider can choose from in "Add a widget" (#4349): {@code encounter/chartspace/widgetOptions}.
 * {@code list=measurements} answers the clinic's measurement types; {@code list=eforms} the clinic's
 * active eForms. Both are clinic configuration, never patient data, as JSON
 * {@code [{"value": ..., "label": ...}]}.
 *
 * <p>Read-only: GET or HEAD only (405 otherwise). Offered to the providers who may change their own
 * layout, so it requires {@code _pref w}, like saving one. The widget types check every chosen value
 * again when a layout is saved.</p>
 *
 * @since 2026-12-03
 */
@PageController
public class ChartSpaceWidgetOptionsController extends PageSupport {

    /** Measurement codes are strings and form IDs are integers on the wire. */
    private record OptionDto<T>(T value, String label) { }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient MeasurementReadingLoader measurements;
    private final transient LinksWidgetType links;

    @Autowired
    public ChartSpaceWidgetOptionsController(SecurityInfoManager securityInfoManager, MeasurementReadingLoader measurements,
                                          LinksWidgetType links) {
        this.securityInfoManager = securityInfoManager;
        this.measurements = measurements;
        this.links = links;
    }

    @RequestMapping(path = "/encounter/chartspace/widgetOptions", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        // HTTP method names are case-sensitive tokens (RFC 9110), so an exact match is the right test.
        if (!"GET".equals(request.getMethod()) && !"HEAD".equals(request.getMethod())) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }
        List<OptionDto<?>> options = new ArrayList<>();
        String list = request.getParameter("list");
        if ("measurements".equals(list)) {
            for (MeasurementReadingLoader.TypeOption type : measurements.types()) {
                options.add(new OptionDto<>(type.code(), type.displayName()));
            }
        } else if ("eforms".equals(list)) {
            for (EForm form : links.activeForms()) {
                if (form.getId() != null) {
                    options.add(new OptionDto<>(form.getId(), form.getFormName() == null ? "" : form.getFormName()));
                }
            }
        } else {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        byte[] body = JSON.writeValueAsBytes(options);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }
}
