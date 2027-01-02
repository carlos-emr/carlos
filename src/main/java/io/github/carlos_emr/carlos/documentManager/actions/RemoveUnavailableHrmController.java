/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationEditVersion;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.IOException;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** CSRFGuard-protected native endpoint; tokens identify relationships only in the current session. */
@Controller
public class RemoveUnavailableHrmController {

    private final UnavailableHrmAttachmentService unavailableHrmAttachmentService;
    public RemoveUnavailableHrmController(UnavailableHrmAttachmentService unavailableHrmAttachmentService) {
        this.unavailableHrmAttachmentService = unavailableHrmAttachmentService;
    }

    @PostMapping("/documentManager/removeUnavailableHrm")
    @RequiresPrivilege(value = "_con", level = SecurityInfoManager.WRITE)
    public void execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var info = LoggedInInfo.getLoggedInInfoFromSession(request);
        try {
            String[] versions = request.getParameterValues(ConsultationEditVersion.PARAMETER);
            String editVersion = versions != null && versions.length == 1 ? versions[0] : null;
            String refreshed = unavailableHrmAttachmentService.remove(info,
                    request.getParameter("selection"), request.getSession(false), editVersion);
            if (refreshed != null) response.setHeader("X-Consultation-Version", refreshed);
            response.setContentType("application/json");
            response.getWriter().write("{\"success\":true}");
        } catch (SecurityException denied) {
            response.sendError(403);
        } catch (IllegalArgumentException expired) {
            response.sendError(409);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Unavailable attachment removal failed: {}", LogSafe.exceptionTrace(failure));
            response.sendError(500);
        }
    }
}
