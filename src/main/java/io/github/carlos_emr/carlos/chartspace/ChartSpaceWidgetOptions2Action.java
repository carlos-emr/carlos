/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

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
@Component(ChartSpaceWidgetOptions2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceWidgetOptions2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceWidgetOptions2Action";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient MeasurementReadingLoader measurements;
    private final transient LinksWidgetType links;

    public ChartSpaceWidgetOptions2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(MeasurementReadingLoader.class),
                SpringUtils.getBean(LinksWidgetType.class));
    }

    @Autowired
    public ChartSpaceWidgetOptions2Action(SecurityInfoManager securityInfoManager, MeasurementReadingLoader measurements,
                                          LinksWidgetType links) {
        this.securityInfoManager = securityInfoManager;
        this.measurements = measurements;
        this.links = links;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
        List<Map<String, Object>> options = new ArrayList<>();
        String list = request.getParameter("list");
        if ("measurements".equals(list)) {
            for (MeasurementReadingLoader.TypeOption type : measurements.types()) {
                options.add(Map.of("value", type.code(), "label", type.displayName()));
            }
        } else if ("eforms".equals(list)) {
            for (EForm form : links.activeForms()) {
                if (form.getId() != null) {
                    options.add(Map.of("value", form.getId(), "label", form.getFormName() == null ? "" : form.getFormName()));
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
