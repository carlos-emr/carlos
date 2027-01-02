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
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.appointment.service.AppointmentSlotLockService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Keeps the time slot locked that a user has open in Add Appointment, where {@code appointment_locking_timeout} is above 0:
 * the page calls every few seconds, and once more when it closes.
 *
 * <p>Both need the right of the page itself. If they asked for more, such as {@code _admin}, the lock would not work for
 * the receptionists (issue #4917).</p>
 */
@Controller
public class PageMonitoringController {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final AppointmentSlotLockService locks;

    public PageMonitoringController(AppointmentSlotLockService locks) {
        this.locks = locks;
    }

    /** Answers with everybody who has the slot open. */
    @PostMapping("/PageMonitoringUpdate")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public void refreshSlotLock(@RequestParam String pageId, @RequestParam int timeout, LoggedInInfo user,
                                HttpServletResponse response) throws IOException {
        byte[] viewers = JSON.writeValueAsBytes(locks.refresh(user, pageId, timeout));
        response.setContentType("application/json");
        response.getOutputStream().write(viewers);
    }

    @PostMapping("/PageMonitoringCancel")
    @RequiresPrivilege(value = "_appointment", level = SecurityInfoManager.WRITE)
    public void releaseSlotLock(@RequestParam String pageId, LoggedInInfo user, HttpServletResponse response) {
        locks.release(user, pageId);
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }
}
