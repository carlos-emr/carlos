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
package io.github.carlos_emr.carlos.integration.dashboard;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.w3c.dom.NodeList;

/**
 * Refreshes one provider's shared dashboard indicators on the remote shared outcomes dashboard
 * (issues #5335, #6659, #6820).
 *
 * <p>POST-only endpoint requiring {@code _dashboardDisplay} read privilege. Binds publication to
 * the authenticated provider unless {@code _admin} or {@code _dashboardChgUser} read privilege
 * is held, verifies the target provider's {@link UserProperty#DASHBOARD_SHARE} opt-in consent,
 * caps the number of requested metric sets, and restricts publication to active shared
 * templates.</p>
 *
 * @since 2016-09-01
 */
@PageController
public class OutcomesDashboardController extends PageSupport {

    /** Maximum number of metric set names accepted per refresh request to bound outbound POST fan-out. */
    public static final int MAX_QUERY_LIST_SIZE = 50;
    /** Maximum Base64 request payload length accepted in the {@code data} parameter. */
    public static final int MAX_DATA_LENGTH = 32_768;

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ObjectMapper STRICT_JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature())
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final DashboardManager dashboardManager;
    private final ProviderManager2 providerManager;
    private final SecurityInfoManager securityInfoManager;
    private final UserPropertyDAO userPropertyDao;

    public OutcomesDashboardController(DashboardManager dashboardManager, ProviderManager2 providerManager,
            SecurityInfoManager securityInfoManager, UserPropertyDAO userPropertyDao) {
        this.dashboardManager = dashboardManager;
        this.providerManager = providerManager;
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Entry point for {@code POST /web/dashboard/OutcomesDashboard}.
     *
     * @return {@link #NONE}; every outcome writes its JSON status body directly
     * @throws IOException if writing the response fails
     */
    @RequestMapping(path = "/web/dashboard/OutcomesDashboard", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return refreshIndicators(request, response);
    }

    /**
     * Publishes the requested active, shared metric sets for an authorized and opted-in provider.
     *
     * @return {@link #NONE}; every outcome writes its JSON status body directly
     * @throws IOException if writing the response fails
     */
    public String refreshIndicators(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "method_not_allowed");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardDisplay", "r", null)) {
            throw new SecurityException("missing required sec object (_dashboardDisplay)");
        }

        RefreshPayload payload = parsePayload(request.getParameterValues("data"));
        if (payload == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "invalid_request");
            return NONE;
        }

        String actorProviderNo = loggedInInfo.getLoggedInProviderNo();
        String targetProviderNo = payload.username();
        if (!targetProviderNo.equals(actorProviderNo)) {
            boolean canDelegate = securityInfoManager.hasPrivilege(loggedInInfo, "_admin", SecurityInfoManager.READ, null)
                    || securityInfoManager.hasPrivilege(loggedInInfo, "_dashboardChgUser", SecurityInfoManager.READ, null);
            if (!canDelegate || !ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                    .isProviderInScope(loggedInInfo, targetProviderNo)) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
                return NONE;
            }
        }

        if (!OutcomesDashboardUtils.isDashboardSharingEnabled(userPropertyDao, targetProviderNo)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "sharing_not_enabled");
            return NONE;
        }

        List<IndicatorTemplate> templates = dashboardManager.getIndicatorLibrary(loggedInInfo, true);
        if (templates == null) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return NONE;
        }

        List<IndicatorTemplate> sharedActiveTemplates = templates.stream()
                .filter(t -> t != null && t.isShared() && t.isActive())
                .toList();

        Provider provider = providerManager.getProvider(loggedInInfo, targetProviderNo);
        int published = 0;
        boolean publishFailed = false;

        for (String metricSetName : payload.queryList()) {
            IndicatorTemplate indicatorTemplate =
                    findIndicatorTemplateBySharedMetricSetName(loggedInInfo, sharedActiveTemplates, metricSetName);
            if (indicatorTemplate == null || !indicatorTemplate.isShared() || !indicatorTemplate.isActive()) {
                continue;
            }
            try {
                if (OutcomesDashboardUtils.sendProviderIndicatorData(loggedInInfo, provider, indicatorTemplate)) {
                    published++;
                } else {
                    publishFailed = true;
                }
            } catch (IOException | RuntimeException e) {
                logger.error("Shared outcomes dashboard publication failed ({})", e.getClass().getSimpleName());
                publishFailed = true;
            }
        }

        if (publishFailed) {
            writeError(response, HttpServletResponse.SC_BAD_GATEWAY, "publish_failed");
        } else {
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode().put("published", published));
        }
        return NONE;
    }

    private record RefreshPayload(String username, List<String> queryList) {
    }

    private static RefreshPayload parsePayload(String[] values) {
        if (values == null || values.length != 1) {
            return null;
        }
        String data = values[0];
        if (data == null || data.isBlank() || data.length() > MAX_DATA_LENGTH) {
            return null;
        }
        JsonNode root;
        try {
            byte[] decoded = Base64.getDecoder().decode(data.trim());
            try (JsonParser parser = STRICT_JSON.createParser(new String(decoded, StandardCharsets.UTF_8))) {
                root = STRICT_JSON.readTree(parser);
                if (parser.nextToken() != null) {
                    return null;
                }
            }
        } catch (IllegalArgumentException | IOException _) {
            return null;
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        JsonNode usernameNode = root.get("username");
        JsonNode listNode = root.get("queryList");
        if (usernameNode == null || !usernameNode.isTextual() || listNode == null || !listNode.isArray()) {
            return null;
        }
        String username = usernameNode.asText();
        try {
            IndicatorTemplateXML.validateProviderNo(username, false);
        } catch (IllegalArgumentException _) {
            return null;
        }
        if (listNode.size() > MAX_QUERY_LIST_SIZE) {
            return null;
        }
        List<String> names = new ArrayList<>(listNode.size());
        for (JsonNode entry : listNode) {
            if (!entry.isTextual()) {
                return null;
            }
            names.add(entry.asText());
        }
        return new RefreshPayload(username, names);
    }

    private void writeError(HttpServletResponse response, int status, String code) throws IOException {
        writeJson(response, status, JSON.createObjectNode().put("error", code));
    }

    private void writeJson(HttpServletResponse response, int status, JsonNode body) throws IOException {
        byte[] payload = JSON.writeValueAsBytes(body);
        response.setStatus(status);
        response.setContentType("application/json; charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setContentLength(payload.length);
        response.getOutputStream().write(payload);
    }

    /**
     * Finds the first active, shared template whose {@code <sharedMetricSetName>} matches the
     * requested metric set name.
     *
     * @param x                   LoggedInInfo the current login context
     * @param templates           List of candidate indicator templates
     * @param sharedMetricSetName String the shared metric set name to match
     * @return IndicatorTemplate matching active shared template, or {@code null} if none matches
     */
    protected IndicatorTemplate findIndicatorTemplateBySharedMetricSetName(
            LoggedInInfo x, List<IndicatorTemplate> templates, String sharedMetricSetName) {
        for (IndicatorTemplate template : templates) {
            if (template == null || !template.isShared() || !template.isActive() || template.getTemplate() == null) {
                continue;
            }
            IndicatorTemplateHandler ith = new IndicatorTemplateHandler(x, template.getTemplate().getBytes(StandardCharsets.UTF_8));
            if (ith.getIndicatorTemplateDocument() == null) {
                continue;
            }
            NodeList nl = ith.getIndicatorTemplateDocument().getElementsByTagName("sharedMetricSetName");
            if (nl != null && nl.getLength() > 0 && sharedMetricSetName.equals(nl.item(0).getTextContent())) {
                return template;
            }
        }
        return null;
    }
}
