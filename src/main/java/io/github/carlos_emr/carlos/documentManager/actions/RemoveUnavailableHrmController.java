/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.documentManager.UnavailableHrmAttachmentService;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationEditVersion;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** CSRFGuard-protected native endpoint; tokens identify relationships only in the current session. */
@PageController
public class RemoveUnavailableHrmController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final UnavailableHrmAttachmentService unavailableHrmAttachmentService;
    public RemoveUnavailableHrmController(SecurityInfoManager securityInfoManager,
            UnavailableHrmAttachmentService unavailableHrmAttachmentService) {
        this.securityInfoManager = securityInfoManager;
        this.unavailableHrmAttachmentService = unavailableHrmAttachmentService;
    }

    @RequestMapping(path = "/documentManager/removeUnavailableHrm", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        var info = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (info == null || !securityInfoManager
                .hasPrivilege(info, "_con", "w", (String) null)) {
            response.sendError(403);
            return NONE;
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST"); response.sendError(405); return NONE;
        }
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
            io.github.carlos_emr.carlos.utility.MiscUtils.getLogger().error("Unavailable attachment removal failed", failure);
            response.sendError(500);
        }
        return NONE;
    }
}
