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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Saves or resets a ChartSpace layout from the page (#4349): {@code encounter/chartspace/layout}.
 *
 * <p>Parameters: {@code method} is {@code save}, {@code reset} or {@code preset}; {@code scope} is
 * {@code provider} (the signed-in provider's own layout, a personal preference, so {@code _pref w})
 * or {@code clinic} (the clinic default, {@code _admin w}); {@code layout} is the layout document
 * for a save. {@code preset} switches the provider to a built-in preset (the {@code preset}
 * parameter, a {@link ChartSpacePreset} id), dropping their customised layout; it has no clinic
 * scope, which is chosen on the administration page. {@code check} (provider scope only) answers
 * what a save of {@code layout}, or a switch to {@code preset}, would give, and stores nothing: the
 * template editor opened from a chart uses it to change that chart's layout until the provider
 * saves. A provider can only ever save their own layout: the owner comes from the session, never
 * from the request.</p>
 *
 * <p>Check order is the contract: POST only (405 otherwise, before anything else), signed in,
 * known method and scope (400), privilege for the scope, then the work. A layout the validator
 * refuses is a 400 and nothing is stored. The answer is the layout the provider now sees, as JSON:
 * {@code {"layout": ..., "source": "PROVIDER", "customised": true}}; for {@code check}, the checked
 * layout, with {@code "checked": true} and the provider's stored layout unchanged. It never
 * contains patient data, and the request is not about a patient.</p>
 *
 * @since 2026-12-03
 */
@Component(ChartSpaceLayout2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceLayout2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceLayout2Action";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceLayoutService layoutService;

    /**
     * Creates the action for Struts-managed instantiation paths, resolving collaborators from the
     * Spring context.
     */
    public ChartSpaceLayout2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(ChartSpaceLayoutService.class));
    }

    /**
     * @param securityInfoManager privilege checks
     * @param layoutService       stored layouts
     */
    @Autowired
    public ChartSpaceLayout2Action(SecurityInfoManager securityInfoManager, ChartSpaceLayoutService layoutService) {
        this.securityInfoManager = securityInfoManager;
        this.layoutService = layoutService;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // A write: refuse every other method before any other work, GET and HEAD included.
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        String method = request.getParameter("method");
        String scope = request.getParameter("scope");
        boolean clinic = "clinic".equals(scope);
        boolean known = "save".equals(method) || "reset".equals(method)
                || ("preset".equals(method) || "check".equals(method)) && !clinic;
        if (!known || !(clinic || "provider".equals(scope))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        if (clinic) {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)) {
                throw new SecurityException("missing required sec object (_admin)");
            }
        } else if (!securityInfoManager.hasPrivilege(loggedInInfo, "_pref", "w", null)) {
            throw new SecurityException("missing required sec object (_pref)");
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if ("check".equals(method)) {
            return writeChecked(response, providerNo, request.getParameter("layout"), request.getParameter("preset"));
        }
        if ("save".equals(method)) {
            // A page sends the version of the layout it showed (basedOn); another window may have
            // saved since. Last save wins would drop that window's change without a word, so the
            // save is refused (409) with the layout now stored, which the page shows instead.
            String basedOn = request.getParameter("basedOn");
            if (basedOn != null && !basedOn.equals(layoutService.version(clinic, providerNo))) {
                return writeConflict(response, providerNo, clinic);
            }
            String submitted = request.getParameter("layout");
            Optional<ChartSpaceLayout> saved = clinic
                    ? layoutService.saveClinicLayout(submitted, providerNo)
                    : layoutService.saveProviderLayout(providerNo, submitted);
            if (saved.isEmpty()) {
                // The submitted document is not echoed: it is caller-controlled text.
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        } else if ("preset".equals(method)) {
            Optional<ChartSpacePreset> preset = ChartSpacePreset.fromId(request.getParameter("preset"));
            if (preset.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            layoutService.applyProviderPreset(providerNo, preset.get());
        } else if (clinic) {
            layoutService.resetClinicLayout();
        } else {
            layoutService.resetProviderLayout(providerNo);
        }

        // What the provider now sees, which differs from a clinic save when they have their own layout.
        ChartSpaceLayoutService.Resolved now = layoutService.resolve(providerNo);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("layout", now.layout());
        answer.put("source", now.source().name());
        answer.put("customised", now.customised());
        answer.put("version", layoutService.version(clinic, providerNo));
        // Serialize before touching the response so a failure still yields a clean error, not half a body.
        byte[] body = JSON.writeValueAsBytes(answer);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }

    /**
     * Answers a save based on a layout another window has replaced since: 409 with the layout now
     * stored (what the provider sees, or the clinic's for the clinic scope) and its version.
     */
    private String writeConflict(HttpServletResponse response, String providerNo, boolean clinic) throws IOException {
        ChartSpaceLayoutService.Resolved now = layoutService.resolve(clinic ? "" : providerNo);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("conflict", true);
        answer.put("layout", now.layout());
        answer.put("source", now.source().name());
        answer.put("customised", now.customised());
        answer.put("version", layoutService.version(clinic, providerNo));
        byte[] body = JSON.writeValueAsBytes(answer);
        response.setStatus(HttpServletResponse.SC_CONFLICT);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }

    /**
     * Answers a check: the layout a save of {@code submitted}, or a switch to {@code presetId}, would
     * give. Nothing is stored. Exactly one of the two must be sent, and be valid, else 400.
     *
     * <p>A chart shows the answer before it is saved, and loads each widget's rows by its id from the
     * saved layout, so a widget the saved layout knows by another widget's id is given a fresh id
     * ({@link ChartSpaceLayoutService#separateWidgetIds}).</p>
     */
    private String writeChecked(HttpServletResponse response, String providerNo, String submitted, String presetId)
            throws IOException {
        Optional<ChartSpaceLayout> checked;
        if (presetId != null && submitted == null) {
            checked = ChartSpacePreset.fromId(presetId).map(layoutService::presetLayout);
        } else if (submitted != null && presetId == null) {
            checked = layoutService.checkLayout(submitted);
        } else {
            checked = Optional.empty();
        }
        if (checked.isEmpty()) {
            // The submitted document is not echoed: it is caller-controlled text.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        ChartSpaceLayout saved = layoutService.resolve(providerNo).layout();
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("layout", ChartSpaceLayoutService.separateWidgetIds(checked.get(), saved));
        answer.put("checked", true);
        byte[] body = JSON.writeValueAsBytes(answer);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }
}
