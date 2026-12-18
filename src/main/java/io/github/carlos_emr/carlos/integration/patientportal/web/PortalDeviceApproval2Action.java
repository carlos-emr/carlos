/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 */
package io.github.carlos_emr.carlos.integration.patientportal.web;

import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalConfigurationException;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalException;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDecisionNotRecordedException;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryApplicationService;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosStaffApprovalService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.io.IOException;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ServletActionContext;

/** Patient-scoped staff approval; CSRFGuard protects POST exactly as other portal actions. */
public final class PortalDeviceApproval2Action extends PortalJsonAction {
    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();
    private final transient SecurityInfoManager security;

    public PortalDeviceApproval2Action() { this(SpringUtils.getBean(SecurityInfoManager.class)); }
    PortalDeviceApproval2Action(SecurityInfoManager security) { this.security = security; }

    @Override protected String handleRequest() throws IOException {
        var request = ServletActionContext.getRequest();
        var response = ServletActionContext.getResponse();
        String operation = request.getParameter("method");
        boolean read = operation == null || "read".equals(operation);
        if (!(read ? "GET" : "POST").equals(request.getMethod())) return methodNotAllowed(response);
        if (!read && !"refresh".equals(operation) && !"approveFirst".equals(operation) && !"remove".equals(operation)) {
            return badRequest(response, getText("mycarlos.approval.error.changed"));
        }
        int patient = positiveInt(request.getParameter("demographicNo"));
        if (patient <= 0) return badRequest(response, getText("mycarlos.approval.error.changed"));
        var info = LoggedInInfo.getLoggedInInfoFromSession(request);
        requirePatientAccess(security, info, patient);
        requirePatientPrivilege(security, info, "_portal.mycarlos.device_approval",
                read ? SecurityInfoManager.READ : SecurityInfoManager.WRITE, patient);
        if (!PortalMyCarlosStaffApprovalService.isEnabled()) return unavailable(response);
        var service = SpringUtils.getBean(PortalMyCarlosStaffApprovalService.class);
        try {
            PortalMyCarlosStaffApprovalService.State state;
            if (read) state = service.read(info, patient);
            else if ("refresh".equals(operation)) state = service.refresh(info, patient, portalService());
            else if ("remove".equals(operation)) {
                // Staff confirm, on the page, that they checked the request came from the patient, and say how.
                if (!"true".equals(request.getParameter("confirmed"))) throw new SecurityException("patient identity check required");
                state = service.remove(info, patient, request.getParameter("deviceKeyId"),
                        request.getParameter("identityCheck"), portalService());
            } else {
                if (!"true".equals(request.getParameter("confirmed"))) throw new SecurityException("device confirmation required");
                state = service.approveFirst(info, patient, request.getParameter("challengeId"),
                        request.getParameter("challengeSha256"), request.getParameter("fingerprint"), portalService());
            }
            var json = newPayload().put("ok", true).put("clinicCodesPaused", state.clinicCodesPaused());
            var refusals = json.putArray("refusedRequests");
            state.refusedRequests().forEach(refusals::add);
            var pending = json.putArray("pending");
            for (var row : state.pending()) pending.addObject().put("challengeId", row.challengeId())
                    .put("challengeSha256", row.challengeSha256()).put("fingerprint", row.fingerprint())
                    .put("expiresAt", row.expiresAt().toString()).put("firstDevice", row.firstDevice()).put("expired", row.expired());
            var devices = json.putArray("devices");
            for (var row : state.devices()) {
                var device = devices.addObject().put("deviceKeyId", row.deviceKeyId()).put("fingerprint", row.fingerprint())
                        .put("acceptedAt", row.acceptedAt().toString());
                if (row.removedAt() == null) device.putNull("removedAt");
                else device.put("removedAt", row.removedAt().toString());
                device.put("removalConfirmed", row.removalConfirmed());
            }
            // The patient's "stop sending", so staff approving a device are not surprised that nothing goes out.
            var sending = sendingOf(info, patient);
            if (sending == null) json.putNull("sending");
            else json.putObject("sending").put("stopped", sending.stopped()).put("by", sending.by()).put("at", sending.atDate());
            return write(response, 200, json);
        } catch (PatientPortalException failure) { return portalFailure(response, failure); }
        catch (PortalMyCarlosDecisionNotRecordedException failure) {
            // The approval or removal rolled back whole because its audit entry could not be written: nothing changed,
            // the device is as it was, and asking again is safe. Say so instead of showing an error page.
            return write(response, 503, newPayload().put("ok", false).put("reason", "not_recorded")
                    .put("message", getText("mycarlos.approval.error.notRecorded")));
        }
        catch (IllegalArgumentException failure) { return badRequest(response, getText("mycarlos.approval.error.changed")); }
        catch (IllegalStateException failure) { return unavailable(response); }
    }
    /** Null when sending to myCarlos is off or not configured, or the patient never stopped sending. */
    PortalMyCarlosDeliveryApplicationService.Sending sendingOf(LoggedInInfo info, int patient) {
        try {
            if (!PortalMyCarlosDeliveryApplicationService.isEnabled()) return null;
            return SpringUtils.getBean(PortalMyCarlosDeliveryApplicationService.class).sending(info, patient).orElse(null);
        } catch (PatientPortalConfigurationException | IllegalStateException off) {
            return null;
        } catch (RuntimeException failure) {
            // The line is optional: the approval panel worked without it and must keep working when
            // it cannot be read. The class name only: a message could carry patient identifiers.
            LOGGER.warn("myCarlos sending line unavailable: {}", failure.getClass().getName());
            return null;
        }
    }
    private String unavailable(jakarta.servlet.http.HttpServletResponse response) throws IOException {
        return write(response, 503, newPayload().put("ok", false).put("reason", "approval_unavailable")
                .put("message", getText("mycarlos.approval.status.unavailable")));
    }
    @Override String allowedMethods() { return "GET, POST"; }
}
