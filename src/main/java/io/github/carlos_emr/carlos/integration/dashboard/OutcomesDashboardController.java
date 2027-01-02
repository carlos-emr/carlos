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
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateXML;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.managers.ProviderManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

/**
 * Refreshes one provider's shared dashboard indicators on the remote shared outcomes dashboard
 * (issues #5335, #6659, #6820).
 *
 * <p>Binds publication to the authenticated provider unless {@code _admin} or {@code _dashboardChgUser} read privilege
 * is held, verifies the target provider's {@link UserProperty#DASHBOARD_SHARE} opt-in consent,
 * caps the number of requested metric sets, and restricts publication to active shared
 * templates.</p>
 *
 * @since 2016-09-01
 */
@Controller
public class OutcomesDashboardController {

    /** Maximum number of metric set names accepted per refresh request to bound outbound POST fan-out. */
    public static final int MAX_QUERY_LIST_SIZE = 50;
    /** Maximum Base64 request payload length accepted in the {@code data} parameter. */
    public static final int MAX_DATA_LENGTH = 32_768;

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper STRICT_JSON = new ObjectMapper()
            .enable(com.fasterxml.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION.mappedFeature())
            .enable(com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    private final DashboardManager dashboardManager;
    private final ProviderManager2 providerManager;
    private final SecurityInfoManager securityInfoManager;
    private final OutcomesDashboardService outcomes;
    private final ReportCohortAccessResolver cohortAccessResolver;

    public OutcomesDashboardController(DashboardManager dashboardManager, ProviderManager2 providerManager,
            SecurityInfoManager securityInfoManager, OutcomesDashboardService outcomes,
            ReportCohortAccessResolver cohortAccessResolver) {
        this.dashboardManager = dashboardManager;
        this.providerManager = providerManager;
        this.securityInfoManager = securityInfoManager;
        this.outcomes = outcomes;
        this.cohortAccessResolver = cohortAccessResolver;
    }

    /**
     * Publishes the requested active, shared metric sets for an authorized and opted-in provider.
     *
     * @param data once: Base64 of {@code {"username": provider number, "queryList": [names of metric sets]}}
     */
    @PostMapping("/web/dashboard/OutcomesDashboard")
    @RequiresPrivilege("_dashboardDisplay")
    public void refreshIndicators(@RequestParam(required = false) String[] data, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        RefreshPayload payload = parsePayload(data);
        if (payload == null) {
            refuse(response, HttpServletResponse.SC_BAD_REQUEST, "invalid_request");
            return;
        }
        if (!mayPublishFor(user, payload.username())) {
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return;
        }
        if (!outcomes.isDashboardSharingEnabled(payload.username())) {
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "sharing_not_enabled");
            return;
        }
        List<IndicatorTemplate> templates = dashboardManager.getIndicatorLibrary(user, true);
        if (templates == null) {
            refuse(response, HttpServletResponse.SC_FORBIDDEN, "forbidden");
            return;
        }
        publish(payload, templates, user, response);
    }

    private boolean mayPublishFor(LoggedInInfo user, String providerNo) {
        if (providerNo.equals(user.getLoggedInProviderNo())) {
            return true;
        }
        boolean canDelegate = securityInfoManager.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(user, "_dashboardChgUser", SecurityInfoManager.READ, null);
        return canDelegate && cohortAccessResolver.isProviderInScope(user, providerNo);
    }

    private void publish(RefreshPayload payload, List<IndicatorTemplate> templates, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        Provider provider = providerManager.getProvider(user, payload.username());
        int published = 0;
        boolean publishFailed = false;
        for (String metricSetName : payload.queryList()) {
            IndicatorTemplate indicatorTemplate = findIndicatorTemplateBySharedMetricSetName(user, templates, metricSetName);
            if (indicatorTemplate == null) {
                continue;
            }
            try {
                if (outcomes.sendProviderIndicatorData(user, provider, indicatorTemplate)) {
                    published++;
                } else {
                    publishFailed = true;
                }
            } catch (IOException | RuntimeException e) {
                logger.error("Shared outcomes dashboard publication failed: {}", LogSafe.exceptionTrace(e));
                publishFailed = true;
            }
        }
        if (publishFailed) {
            refuse(response, HttpServletResponse.SC_BAD_GATEWAY, "publish_failed");
        } else {
            JsonResponseWriter.write(response, Map.of("published", published));
        }
    }

    private static void refuse(HttpServletResponse response, int status, String code) throws IOException {
        JsonResponseWriter.write(response, status, Map.of("error", code));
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

    /**
     * Finds the first active, shared template whose {@code <sharedMetricSetName>} matches the
     * requested metric set name.
     *
     * @param x                   LoggedInInfo the current login context
     * @param templates           List of candidate indicator templates
     * @param sharedMetricSetName String the shared metric set name to match
     * @return IndicatorTemplate matching active shared template, or {@code null} if none matches
     */
    IndicatorTemplate findIndicatorTemplateBySharedMetricSetName(
            LoggedInInfo x, List<IndicatorTemplate> templates, String sharedMetricSetName) {
        for (IndicatorTemplate template : templates) {
            if (template != null && template.isShared() && template.isActive() && template.getTemplate() != null
                    && sharedMetricSetName.equals(sharedMetricSetNameOf(x, template))) {
                return template;
            }
        }
        return null;
    }

    private static String sharedMetricSetNameOf(LoggedInInfo user, IndicatorTemplate template) {
        Document document = new IndicatorTemplateHandler(user,
                template.getTemplate().getBytes(StandardCharsets.UTF_8)).getIndicatorTemplateDocument();
        NodeList names = document == null ? null : document.getElementsByTagName("sharedMetricSetName");
        return names == null || names.getLength() == 0 ? null : names.item(0).getTextContent();
    }
}
