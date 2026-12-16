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
package io.github.carlos_emr.carlos.integration.patientportal.web;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalService;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalStaffContext;
import io.github.carlos_emr.carlos.integration.patientportal.PortalStaffContextResolver;
import io.github.carlos_emr.carlos.integration.patientportal.PortalUploadRequestService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import org.apache.struts2.ServletActionContext;

/**
 * Staff JSON contract for "Ask the patient to send something" on the patient's record.
 *
 * <p>POST only, whatever the method: {@code panel} and {@code list} read the clinic's record of
 * what was asked and need {@code _portal.upload_request} read for the patient; {@code create} makes
 * a request and needs write. The requesting provider is always the signed-in provider: the browser
 * cannot name another, so the one-open-request-per-provider limit cannot be sidestepped. The
 * CSRFGuard filter protects every POST.
 *
 * <p>The words staff write go to the patient's apps sealed; the audit line carries the request's
 * opaque reference and the patient number, never the words.
 *
 * @since 2026-12-15
 */
public class PortalUploadRequest2Action extends PortalJsonAction {
    private static final long serialVersionUID = 1L;
    private static final int LIST_LIMIT = 20;

    /** What the screen says for each reason a request was not made. */
    private static final Map<String, String> MESSAGES = Map.ofEntries(
            Map.entry("disabled", "Asking patients to send files is turned off for this clinic."),
            Map.entry("not_connected",
                    "This patient has no myCarlos app connected. Ask them to connect one, or contact them directly."),
            Map.entry("patient_limit",
                    "This patient already has three open requests. Wait for an answer, or for one to expire."),
            Map.entry("provider_limit", "You already have an open request for this patient."),
            Map.entry("signing_unavailable",
                    "The clinic signing key is unavailable, so nothing was sent. Tell your administrator."),
            Map.entry("devices_changed", "The patient's connected apps changed. Nothing was sent; try again."),
            Map.entry("too_many_devices",
                    "This patient has too many connected apps to send to. Tell your administrator."),
            Map.entry("portal_refused", "The portal refused the request. Nothing was sent."),
            Map.entry("outcome_unknown",
                    "The portal did not answer. The request may or may not have reached the patient; it is"
                            + " listed as open."),
            Map.entry("need_empty", "Say what you need from the patient."),
            Map.entry("why_empty", "Say why you need it."),
            Map.entry("need_too_long", "\"What you need\" is too long. Keep it under 512 bytes."),
            Map.entry("why_too_long", "\"Why\" is too long. Keep it under 512 bytes."),
            Map.entry("object_too_large", "The request is too long. Shorten what you need and why."),
            Map.entry("lifetime_too_long", "A request can stay open for 1 to 30 days."),
            Map.entry("bad_limit", "A request can ask for 1 to 10 files."));
    private static final String TEXT_REFUSED =
            "The text has characters that cannot be sent (for example hidden formatting). Retype it and try again.";
    private static final String NAME_REFUSED =
            "Your name as recorded in CARLOS cannot be shown to the patient. Tell your administrator.";

    private final transient SecurityInfoManager security;
    private final transient PortalStaffContextResolver resolver;
    private final transient PortalUploadRequestService injectedRequests;

    public PortalUploadRequest2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), null,
                SpringUtils.getBean(PortalStaffContextResolver.class), null);
    }

    PortalUploadRequest2Action(SecurityInfoManager security, PatientPortalService service,
            PortalStaffContextResolver resolver, PortalUploadRequestService requests) {
        super(service);
        this.security = security;
        this.resolver = resolver;
        this.injectedRequests = requests;
    }

    private PortalUploadRequestService requests() {
        return injectedRequests != null ? injectedRequests : SpringUtils.getBean(PortalUploadRequestService.class);
    }

    @Override
    protected String handleRequest() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        // Before anything else: a GET or HEAD never reaches a privilege check, the record or the portal.
        if (!"POST".equals(request.getMethod())) {
            return methodNotAllowed(response);
        }
        LoggedInInfo session = LoggedInInfo.getLoggedInInfoFromSession(request);
        int patient = positiveInt(request.getParameter("demographicNo"));
        if (patient <= 0) {
            return badRequest(response, "a patient must be selected");
        }
        requirePatientAccess(security, session, patient);
        String method = request.getParameter("method");
        if (!Set.of("create", "list", "panel").contains(method == null ? "" : method)) {
            return badRequest(response, "unsupported upload request action");
        }
        boolean create = "create".equals(method);
        requirePatientPrivilege(security, session, PortalStaffContextResolver.OBJECT_UPLOAD_REQUEST,
                create ? SecurityInfoManager.WRITE : SecurityInfoManager.READ, patient);
        PortalUploadRequestService requests = requests();
        ObjectNode payload = newPayload();
        payload.put("ok", true);
        if (!create) {
            payload.put("enabled", requests.isEnabled());
            payload.put("mayCreate", requests.isEnabled() && security.hasPrivilege(session,
                    PortalStaffContextResolver.OBJECT_UPLOAD_REQUEST, SecurityInfoManager.WRITE,
                    String.valueOf(patient)));
            var items = payload.putArray("requests");
            for (PortalUploadRequestService.Listed listed : requests.latest(patient, LIST_LIMIT)) {
                items.add(json(listed));
            }
            return write(response, HttpServletResponse.SC_OK, payload);
        }
        int maxFiles = bounded(request.getParameter("maxFiles"), PortalUploadRequestService.DEFAULT_FILES);
        int days = bounded(request.getParameter("days"), PortalUploadRequestService.DEFAULT_DAYS);
        if (maxFiles < 0 || days < 0) {
            return badRequest(response, "upload request is invalid");
        }
        PatientPortalService portal = portalService();
        if (portal == null) {
            return portalNotConfigured(response);
        }
        PatientPortalStaffContext staff = resolver.resolveForPatient(session,
                Set.of(PortalStaffContextResolver.OBJECT_UPLOAD_REQUEST), patient);
        String provider = session.getLoggedInProviderNo();
        PortalUploadRequestService.Listed made;
        try {
            made = requests.ask(new PortalUploadRequestService.Ask(patient, provider, staff.providerName(), provider,
                    request.getParameter("need"), request.getParameter("why"), maxFiles, days), portal, staff);
        } catch (PortalUploadRequestService.Refusal refusal) {
            String reason = refusal.reason();
            if ("outcome_unknown".equals(reason)) {
                // The request may be with the patient; the audit trail must show the attempt.
                audit(session, "PortalUploadRequest2Action.create.unconfirmed", 0, patient, "");
            }
            return conflict(response, reason, message(reason));
        }
        audit(session, "PortalUploadRequest2Action.create", 0, patient, "ref:" + made.requestRef());
        payload.set("request", json(made));
        return write(response, HttpServletResponse.SC_CREATED, payload);
    }

    private static String message(String reason) {
        String known = MESSAGES.get(reason);
        if (known != null) {
            return known;
        }
        // bad_provider: a recorded name that is empty or too long to show (the contract's own check).
        if (reason.startsWith("provider_") || reason.equals("bad_provider")) {
            return NAME_REFUSED;
        }
        if (reason.startsWith("need_") || reason.startsWith("why_")) {
            return TEXT_REFUSED;
        }
        return "The request could not be made. Nothing was sent.";
    }

    /** A whole number from the form; the fallback when absent, and -1 when it is not a number. */
    private static int bounded(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(value.strip());
            return parsed < 0 ? -1 : parsed;
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    private ObjectNode json(PortalUploadRequestService.Listed listed) {
        ObjectNode node = newPayload();
        node.put("ref", listed.requestRef());
        node.put("providerNo", listed.providerNo());
        node.put("need", listed.need());
        node.put("why", listed.why());
        node.put("maxFiles", listed.maxFiles());
        node.put("createdAt", listed.createdAt());
        node.put("expiresAt", listed.expiresAt());
        node.put("state", listed.state());
        return node;
    }
}
