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

import io.github.carlos_emr.carlos.integration.patientportal.booking.PortalSelfBookingAvailabilityService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.struts2.ServletActionContext;

/** Read-only CARLOS staff preview of a clinic's opt-in self-booking inventory. */
public class PortalSelfBookingAvailability2Action extends PortalJsonAction {
    private static final long serialVersionUID = 1L;
    private final transient SecurityInfoManager security;
    private final transient PortalSelfBookingAvailabilityService availability;

    public PortalSelfBookingAvailability2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class), null);
    }

    PortalSelfBookingAvailability2Action(SecurityInfoManager security,
            PortalSelfBookingAvailabilityService availability) {
        this.security = security;
        this.availability = availability;
    }

    @Override
    protected String handleRequest() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        if (!"POST".equals(request.getMethod())) {
            return methodNotAllowed(response);
        }
        LoggedInInfo session = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (session == null
                || !security.hasPrivilege(session, "_admin", SecurityInfoManager.WRITE, null)
                || !security.hasPrivilege(session, "_appointment", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing self-booking availability preview privileges");
        }

        String providerNo = request.getParameter("providerNo");
        String appointmentType = request.getParameter("appointmentType");
        if (!PortalSelfBookingAvailabilityService.validSelection(providerNo, appointmentType)) {
            return badRequest(response, "A provider number and appointment type are required.");
        }
        PortalSelfBookingAvailabilityService service = availability == null
                ? SpringUtils.getBean(PortalSelfBookingAvailabilityService.class) : availability;
        var times = service.preview(providerNo, appointmentType);
        if (times.isEmpty()) {
            return notFound(response, "self_booking_unavailable",
                    "Self-booking availability is not configured for this selection.");
        }
        var payload = newPayload();
        payload.put("ok", true);
        var openTimes = payload.putArray("times");
        for (var time : times.get()) {
            var item = openTimes.addObject();
            item.put("startsAt", time.start().toString());
            item.put("durationMinutes", time.durationMinutes());
        }
        return write(response, HttpServletResponse.SC_OK, payload);
    }
}
