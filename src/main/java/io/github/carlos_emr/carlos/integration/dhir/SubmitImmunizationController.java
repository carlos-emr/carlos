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
package io.github.carlos_emr.carlos.integration.dhir;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.DHIRSubmissionManager;
import io.github.carlos_emr.carlos.commn.model.DHIRSubmissionLog;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.hl7.fhir.dstu3.model.Bundle;
import org.hl7.fhir.dstu3.model.Immunization;
import org.hl7.fhir.dstu3.model.Patient;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Date;
import java.util.Map;

/** Submit the consented, session-held bundle once. The result view has no transport or persistence code. */
@PageController
public class SubmitImmunizationController extends PageSupport {

    private final transient DhirSubmissionService transport;
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators.
     */
    public SubmitImmunizationController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public SubmitImmunizationController(SecurityInfoManager securityInfoManager) {
        this(securityInfoManager, new DhirSubmissionService());
    }

    SubmitImmunizationController(SecurityInfoManager securityInfoManager, DhirSubmissionService transport) {
        this.securityInfoManager = securityInfoManager;
        this.transport = transport;
    }

    @RequestMapping(path = "/dhir/submit", method = RequestMethod.POST)
    @Outcome(view = "/WEB-INF/jsp/prevention/dhirSubmission.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        if (!"POST".equals(request.getMethod())) {
            HttpServletResponse response = CurrentRequest.getResponse();
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("DHIR submission requires an authenticated session");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_prevention", "w", null)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }
        CurrentRequest.getResponse().setHeader("Cache-Control", "no-store");
        try {
            request.setAttribute("dhirSubmitted", submit(request, loggedInInfo));
        } catch (IOException | IllegalArgumentException | IllegalStateException e) {
            // Neither clinical content nor the transport error (which may include request data) belongs in logs.
            MiscUtils.getLogger().warn("Unable to confirm DHIR submission ({})", e.getClass().getSimpleName());
            request.setAttribute("dhirSubmitted", false);
        }
        return SUCCESS;
    }

    private boolean submit(HttpServletRequest request, LoggedInInfo actor) throws IOException {
        var session = request.getSession(false);
        String uuid = request.getParameter("uuid");
        if (session == null || uuid == null || uuid.isBlank()
                || !(session.getAttribute("bundles") instanceof Map<?, ?> bundles)) return false;
        Object value;
        synchronized (session) {
            value = bundles.get(uuid);
        }
        if (!(value instanceof Bundle bundle) || !uuid.equals(bundle.getId())) return false;

        Integer patient = null;
        var ids = new ArrayList<Integer>();
        for (var entry : bundle.getEntry()) {
            if (entry.getResource() instanceof Patient person) {
                if (patient != null) return false;
                patient = Integer.valueOf(person.getIdElement().getIdPart());
            } else if (entry.getResource() instanceof Immunization immunization) {
                int id = Integer.parseInt(immunization.getIdElement().getIdPart());
                if (id <= 0) return false;
                ids.add(id);
            }
        }
        String provider = actor.getLoggedInProviderNo();
        if (patient == null || patient <= 0 || ids.isEmpty() || provider == null || provider.isBlank()) return false;
        if (!securityInfoManager.hasPrivilege(actor, "_prevention", "w", patient.toString())
                || !securityInfoManager.isAllowedAccessToPatientRecord(actor, patient)) {
            throw new SecurityException("missing required sec object (_prevention)");
        }

        Object delegate = session.getAttribute("delegateOneIdEmail");
        Object identity = delegate instanceof String delegated && !delegated.isBlank()
                ? delegated : session.getAttribute("oneIdEmail");
        if (!(identity instanceof String email) || email.isBlank()
                || !(session.getAttribute("oneid_token") instanceof String token) || token.isBlank()) return false;
        var config = CarlosProperties.getInstance();
        var endpoints = DhirSubmissionService.Endpoints.configured(config.getProperty("backendEconsultUrl"),
                config.getProperty("dhir.url"), config.getProperty("dhir.timeout", "60"));
        var manager = SpringUtils.getBean(DHIRSubmissionManager.class);
        // Keep the server-generated bundle identifier stable across retries of this review.
        String requestId = uuid;
        var logs = new ArrayList<DHIRSubmissionLog>();
        for (Integer id : ids) {
            var log = new DHIRSubmissionLog();
            log.setDateCreated(new Date());
            log.setDemographicNo(patient);
            log.setPreventionId(id);
            log.setSubmitterProviderNo(provider);
            log.setBundleId(uuid);
            log.setClientRequestId(requestId);
            logs.add(log);
        }
        // Validation and the durable claim happen before consuming the review.
        // A failed claim has made no outbound request and leaves the review retryable.
        synchronized (session) {
            if (bundles.get(uuid) != bundle) return false;
            try {
                if (!manager.claim(logs)) return false;
            } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                    | jakarta.persistence.PersistenceException e) {
                MiscUtils.getLogger().warn("DHIR claim unavailable ({})", e.getClass().getSimpleName());
                request.setAttribute("dhirRetry", true);
                return false;
            }
            bundles.remove(uuid);
        }
        request.setAttribute("dhirPending", true);
        var result = transport.submit(endpoints, bundle, requestId, email, token);
        if (result == null) return false;
        if (!result.delivered()) {
            // Nothing reached the registry: free the claim and hand the review back so the user can
            // send it again (with the same request id) once ONE ID or the network is available.
            try {
                manager.release(logs);
            } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                     | jakarta.persistence.PersistenceException e) {
                MiscUtils.getLogger().warn("DHIR release requires reconciliation ({})", e.getClass().getSimpleName());
                return false;
            }
            @SuppressWarnings("unchecked")
            var reviews = (Map<Object, Object>) bundles;
            synchronized (session) {
                reviews.putIfAbsent(uuid, bundle);
            }
            request.removeAttribute("dhirPending");
            request.setAttribute("dhirNotSent", true);
            return false;
        }
        try {
            if (result.rejected()) {
                manager.reject(logs);
                request.setAttribute("dhirRejected", true);
            } else {
                manager.acknowledge(logs, result.transaction(), result.responseId());
            }
            request.removeAttribute("dhirPending");
        } catch (org.springframework.dao.DataAccessException | org.springframework.transaction.TransactionException
                | jakarta.persistence.PersistenceException e) {
            // Keep the durable pending claim if the registry outcome could not be recorded locally.
            MiscUtils.getLogger().warn("DHIR acknowledgement requires reconciliation ({})", e.getClass().getSimpleName());
        }
        return !result.rejected();
    }
}
