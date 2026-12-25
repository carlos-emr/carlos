/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisPrivileges;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Qualifier;

/**
 * {@code POST admin/olis/alert/acknowledge}: an administrator has seen the polling alert {@code alertId}, and the
 * settings page stops listing it. The alert stays in its table with the name of the person and the time.
 *
 * <p>Alerts come from polling and stand on the page only while
 * {@link OlisFeatureAvailability#isHl7TransportOffered()}; until then there is none to acknowledge (404).</p>
 *
 * @since 2026-12-25
 */
public class AcknowledgeOlisAlert2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OlisFeatureAvailability featureAvailability;
    private final transient OlisAlertEventDao alertEventDao;
    private final transient Clock clock;

    public AcknowledgeOlisAlert2Action(
            SecurityInfoManager securityInfoManager,
            OlisFeatureAvailability featureAvailability,
            OlisAlertEventDao alertEventDao,
            @Qualifier("olisClock") Clock clock) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.featureAvailability = Objects.requireNonNull(featureAvailability, "featureAvailability");
        this.alertEventDao = Objects.requireNonNull(alertEventDao, "alertEventDao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Records who acknowledged the alert and goes back to the settings page.
     *
     * @return String {@link #NONE}
     * @throws IOException if writing an HTTP error fails
     */
    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, OlisPrivileges.ADMIN_OLIS, "w", null)) {
            throw new SecurityException("missing required sec object (" + OlisPrivileges.ADMIN_OLIS + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            OlisWebReplies.sendError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!featureAvailability.isAvailable() || !featureAvailability.isHl7TransportOffered()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        Integer alertId = OlisWebReplies.parsePositiveInt(request.getParameter("alertId"));
        if (alertId == null) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (alertEventDao.acknowledge(alertId.longValue(), loggedInInfo.getLoggedInProviderNo(), clock.instant())
                .isEmpty()) {
            OlisWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        OlisWebReplies.sendValidatedPrgRedirect(
                request, response, "/admin/olis/settings?outcome=ALERT_ACKNOWLEDGED");
        return NONE;
    }
}
