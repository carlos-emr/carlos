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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.IndicatorTemplate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.dashboard.display.beans.IndicatorBean;
import io.github.carlos_emr.carlos.dashboard.handler.IndicatorTemplateHandler;
import io.github.carlos_emr.carlos.integration.dashboard.model.Clinic;
import io.github.carlos_emr.carlos.integration.dashboard.model.MetricData;
import io.github.carlos_emr.carlos.integration.dashboard.model.MetricOwner;
import io.github.carlos_emr.carlos.integration.dashboard.model.MetricSet;
import io.github.carlos_emr.carlos.integration.dashboard.model.Name;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.DashboardManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import javax.net.ssl.SSLContext;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.entity.UrlEncodedFormEntity;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.ssl.ClientTlsStrategyBuilder;
import org.apache.hc.core5.http.HttpStatus;
import org.apache.hc.core5.http.NameValuePair;
import org.apache.hc.core5.http.message.BasicNameValuePair;
import org.apache.hc.core5.util.Timeout;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Publishes aggregate provider indicator counts to the configured Shared Outcomes Dashboard
 * over HTTPS with strict timeouts, provider opt-in consent enforcement, active/shared template
 * gating, and audit logging (issues #5335, #6659, #6820).
 *
 * @since 2016-09-01
 */
@Service
@Lazy
public class OutcomesDashboardService {

    static final Timeout CONNECT_TIMEOUT = Timeout.ofSeconds(5);
    static final Timeout SOCKET_TIMEOUT = Timeout.ofSeconds(10);
    static final Timeout CONNECTION_REQUEST_TIMEOUT = Timeout.ofSeconds(5);
    static final Timeout RESPONSE_TIMEOUT = Timeout.ofSeconds(10);

    private static final Logger logger = MiscUtils.getLogger();
    private static final ObjectMapper objectMapper = new ObjectMapper();
    private static final String AUDIT_CONTENT = "shared_outcomes_dashboard";

    private final DashboardManager dashboardManager;
    private final ClinicDAO clinicDao;
    private final UserPropertyDAO userPropertyDao;
    private final Supplier<CloseableHttpClient> httpClientFactory;

    @Autowired
    public OutcomesDashboardService(DashboardManager dashboardManager, ClinicDAO clinicDao, UserPropertyDAO userPropertyDao) {
        this(dashboardManager, clinicDao, userPropertyDao, OutcomesDashboardService::buildDefaultHttpClient);
    }

    OutcomesDashboardService(DashboardManager dashboardManager, ClinicDAO clinicDao, UserPropertyDAO userPropertyDao,
            Supplier<CloseableHttpClient> httpClientFactory) {
        this.dashboardManager = dashboardManager;
        this.clinicDao = clinicDao;
        this.userPropertyDao = userPropertyDao;
        this.httpClientFactory = httpClientFactory;
    }

    /**
     * Checks whether the specified provider has explicitly opted into shared dashboard publishing
     * via {@link UserProperty#DASHBOARD_SHARE}.
     *
     * @param providerNo String the target provider number
     * @return boolean true only when the stored preference is {@code "yes"} or {@code "true"}
     */
    public boolean isDashboardSharingEnabled(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        UserProperty property = userPropertyDao.getProp(providerNo, UserProperty.DASHBOARD_SHARE);
        if (property == null || property.getValue() == null) {
            return false;
        }
        String normalized = asciiLower(property.getValue().trim());
        return "yes".equals(normalized) || "true".equals(normalized);
    }

    /**
     * Validates that the configured send URL uses {@code https://} with a non-blank host.
     *
     * @param configuredUrl String raw configured {@code shared_outcomes_dashboard_send_url}
     * @return URI parsed HTTPS URI, or {@code null} if blank, malformed, or non-HTTPS
     */
    static URI parseHttpsSendUri(String configuredUrl) {
        if (configuredUrl == null || configuredUrl.isBlank()) {
            return null;
        }
        try {
            URI uri = URI.create(configuredUrl.trim());
            if ("https".equals(asciiLower(uri.getScheme())) && uri.getHost() != null && !uri.getHost().isBlank()) {
                return uri;
            }
        } catch (IllegalArgumentException _) {
            return null;
        }
        return null;
    }

    private static String asciiLower(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            sb.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c);
        }
        return sb.toString();
    }

    /**
     * Builds the default Apache HttpClient 5 instance with strict connect, socket,
     * connection-request, and response timeouts, and with redirects and retries disabled.
     *
     * @return CloseableHttpClient configured HTTP client
     */
    static CloseableHttpClient buildDefaultHttpClient() {
        return buildHttpClient(null);
    }

    static CloseableHttpClient buildHttpClient(SSLContext sslContext) {
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(CONNECT_TIMEOUT)
                .setSocketTimeout(SOCKET_TIMEOUT)
                .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(CONNECTION_REQUEST_TIMEOUT)
                .setResponseTimeout(RESPONSE_TIMEOUT)
                .build();
        var connectionManager = PoolingHttpClientConnectionManagerBuilder.create()
                .setDefaultConnectionConfig(connectionConfig);
        if (sslContext != null) {
            connectionManager.setTlsSocketStrategy(ClientTlsStrategyBuilder.create()
                    .setSslContext(sslContext).buildClassic());
        }
        return HttpClients.custom()
                .setConnectionManager(connectionManager.build())
                .setDefaultRequestConfig(requestConfig)
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .build();
    }

    /**
     * Computes one provider's indicator panel and publishes it, as a metric set, to the shared
     * outcomes dashboard configured in {@code shared_outcomes_dashboard_send_url} over HTTPS.
     *
     * <p>Each call is one outbound HTTPS POST. Nothing is sent, and {@code false} is returned, when
     * the destination is not configured or not HTTPS, when the provider is unknown or has not
     * opted into sharing, when the template is inactive or not shared, or when the indicator cannot
     * be computed (the caller lacks {@code _dashboardDrilldown}); a destination that answers with
     * anything but a 2xx status also yields {@code false}.</p>
     *
     * @param x                 LoggedInInfo authenticated caller context
     * @param provider          Provider whose aggregate counts are published
     * @param indicatorTemplate IndicatorTemplate active, shared indicator template
     * @return boolean true only when the destination answers with HTTP 2xx
     * @throws IOException if the outbound HTTPS request or JSON serialization fails
     */
    public boolean sendProviderIndicatorData(
            LoggedInInfo x, Provider provider, IndicatorTemplate indicatorTemplate) throws IOException {
        if (provider == null || indicatorTemplate == null) {
            logger.warn("Shared outcomes dashboard publication skipped: provider or indicator template was not found");
            return false;
        }
        String rawSendUrl = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_send_url");
        if (rawSendUrl == null || rawSendUrl.isBlank()) {
            logger.warn("Shared outcomes dashboard publication skipped: shared_outcomes_dashboard_send_url is not configured");
            return false;
        }
        URI sendUri = parseHttpsSendUri(rawSendUrl);
        if (sendUri == null) {
            logger.warn("Refused shared outcomes dashboard send: configured destination URL must use HTTPS");
            auditAttempt(x, provider.getProviderNo(), indicatorTemplate.getId(), "refused_non_https_url");
            return false;
        }
        if (!indicatorTemplate.isShared() || !indicatorTemplate.isActive()) {
            logger.warn("Refused shared outcomes dashboard send for non-shared or inactive template");
            auditAttempt(x, provider.getProviderNo(), indicatorTemplate.getId(), "refused_template_not_shared_active");
            return false;
        }
        if (!isDashboardSharingEnabled(provider.getProviderNo())) {
            logger.warn("Refused shared outcomes dashboard send: target provider has not enabled dashboard sharing");
            auditAttempt(x, provider.getProviderNo(), indicatorTemplate.getId(), "refused_sharing_disabled");
            return false;
        }
        if (indicatorTemplate.getTemplate() == null) {
            return false;
        }

        IndicatorTemplateHandler ith = new IndicatorTemplateHandler(
                x, indicatorTemplate.getTemplate().getBytes(StandardCharsets.UTF_8));
        Document document = ith.getIndicatorTemplateDocument();
        if (document == null) {
            return false;
        }

        String metricSetName = indicatorTemplate.getName();
        NodeList nl = document.getElementsByTagName("sharedMetricSetName");
        if (nl != null && nl.getLength() > 0) {
            metricSetName = nl.item(0).getTextContent();
        }

        String metricDataId = "Result";
        nl = document.getElementsByTagName("sharedMetricDataId");
        if (nl != null && nl.getLength() > 0) {
            metricDataId = nl.item(0).getTextContent();
        }

        Map<String, String> mappings = new HashMap<>();
        nl = document.getElementsByTagName("sharedMapping");
        for (int i = 0; i < nl.getLength(); i++) {
            Node n = nl.item(i);
            String fromLabel = n.getAttributes().getNamedItem("fromLabel").getNodeValue();
            String toLabel = n.getAttributes().getNamedItem("toLabel").getNodeValue();
            mappings.put(fromLabel, toLabel);
        }

        IndicatorBean indicatorBean =
                dashboardManager.getIndicatorPanelForProvider(x, provider.getProviderNo(), indicatorTemplate.getId());
        if (indicatorBean == null) {
            logger.warn("Shared outcomes dashboard publication skipped: indicator panel was not produced");
            return false;
        }

        ObjectNode data = buildPayload(provider, metricSetName, metricDataId, mappings, indicatorBean);

        List<NameValuePair> urlParameters = new ArrayList<>();
        urlParameters.add(new BasicNameValuePair("version", "1.1"));
        urlParameters.add(new BasicNameValuePair("data", data.toString()));

        HttpPost postMethod = new HttpPost(sendUri);
        postMethod.setEntity(new UrlEncodedFormEntity(urlParameters, StandardCharsets.UTF_8));

        // Redirects and retries are disabled: a 302 to a login page answering 200 must never count as accepted.
        try (CloseableHttpClient httpClient = httpClientFactory.get()) {
            int status = httpClient.execute(postMethod, response -> response.getCode());
            auditAttempt(x, provider.getProviderNo(), indicatorTemplate.getId(), "http_" + status);
            if (status >= HttpStatus.SC_SUCCESS && status < HttpStatus.SC_REDIRECTION) {
                logger.info("Shared outcomes dashboard accepted the metric set with HTTP status {}", status);
                return true;
            }
            logger.warn("Shared outcomes dashboard rejected the metric set with HTTP status {}", status);
            return false;
        } catch (IOException e) {
            auditAttempt(x, provider.getProviderNo(), indicatorTemplate.getId(), "error_" + e.getClass().getSimpleName());
            throw e;
        }
    }

    private static void auditAttempt(LoggedInInfo loggedInInfo, String targetProviderNo,
                                     Integer templateId, String outcome) {
        String idStr = templateId == null ? "" : String.valueOf(templateId);
        String detail = "targetProvider=" + targetProviderNo + "; templateId=" + idStr + "; outcome=" + outcome;
        LogAction.addLog(loggedInInfo, LogConst.EXPORT, AUDIT_CONTENT, idStr, null, detail);
    }

    private ObjectNode buildPayload(
            Provider provider,
            String metricSetName,
            String metricDataId,
            Map<String, String> mappings,
            IndicatorBean indicatorBean) throws IOException {
        SimpleDateFormat formatter = new SimpleDateFormat("MMM d, yyyy hh:mm:ss aaa");
        io.github.carlos_emr.carlos.commn.model.Clinic oClinic = clinicDao.getClinic();
        if (oClinic == null) {
            throw new IOException("Shared outcomes clinic configuration is unavailable");
        }
        Clinic clinic = new Clinic();
        clinic.setApplication("oscar");

        String clinicIdentifier = CarlosProperties.getInstance().getProperty("shared_outcomes_dashboard_clinic_id");
        if (clinicIdentifier == null || clinicIdentifier.isEmpty() || clinicIdentifier.length() > 42) {
            clinicIdentifier = oClinic.getClinicName();
        }
        clinic.setIdentifier(clinicIdentifier);
        clinic.setName(oClinic.getClinicName());

        MetricOwner metricOwner = new MetricOwner();
        metricOwner.setCity("");
        metricOwner.setFirstName(provider.getFirstName());
        metricOwner.setLastName(provider.getLastName());
        metricOwner.setPostalCode("");
        metricOwner.setProvince("ON");
        metricOwner.setUniqueIdentifier(null);
        metricOwner.setUsername(provider.getProviderNo());

        MetricSet metricSet = new MetricSet();
        metricSet.setName(metricSetName);
        metricSet.setDate(formatter.format(new Date()));

        ObjectNode plots = (ObjectNode) objectMapper.readTree(indicatorBean.getOriginalJsonPlots());
        ArrayNode arr = (ArrayNode) plots.get("results");
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                ObjectNode obj = (ObjectNode) arr.get(i);
                if (!obj.fieldNames().hasNext()) {
                    continue;
                }
                String name = obj.fieldNames().next();
                int value = obj.get(name).asInt();
                if (mappings.get(name) != null) {
                    name = mappings.get(name);
                }
                metricSet.getMetricData().add(createMetricData(metricDataId, name, value));
            }
        }

        ObjectNode data = objectMapper.createObjectNode();
        data.set("clinic", objectMapper.valueToTree(clinic));
        data.set("metricOwner", objectMapper.valueToTree(metricOwner));
        data.set("metricSet", objectMapper.valueToTree(metricSet));
        return data;
    }

    protected static MetricData createMetricData(String identifier, String label, int value) {
        MetricData md = new MetricData();
        Name n = new Name();
        n.setIdentifier(identifier);
        n.setLabel(label);
        md.getName().add(n);
        md.setValue(value);
        return md;
    }
}
