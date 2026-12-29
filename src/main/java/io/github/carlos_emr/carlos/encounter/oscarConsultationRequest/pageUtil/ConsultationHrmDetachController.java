// SPDX-License-Identifier: GPL-3.0-or-later
// Copyright (c) 2026 CARLOS Contributors
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.NoSuchElementException;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** Same-origin CSRF-protected POST; success changes no unsaved clinical form fields. */
@PageController
public class ConsultationHrmDetachController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final ConsultationHrmAttachmentPersister persister;
    public ConsultationHrmDetachController(SecurityInfoManager securityInfoManager,
            ConsultationHrmAttachmentPersister persister) {
        this.securityInfoManager = securityInfoManager;
        this.persister = persister;
    }

    @RequestMapping(path = "/encounter/DetachConsultationHrm", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        var request = CurrentRequest.getRequest();
        var response = CurrentRequest.getResponse();
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.setStatus(405);
            return NONE;
        }
        var info = LoggedInInfo.getLoggedInInfoFromSession(request);
        // The common exception interceptor records the entry refusal and returns 403.
        if (!securityInfoManager.hasPrivilege(info, "_con", SecurityInfoManager.READ, (String) null)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        try {
            int requestId = positiveId(request.getParameter("requestId"));
            int associationId = positiveId(request.getParameter("associationId"));
            String version = request.getParameter(ConsultationEditVersion.PARAMETER);
            if (version == null) {
                persister.detach(info, requestId, associationId);
            } else {
                String updated = persister.detach(info, requestId, associationId, version);
                if (updated != null) response.setHeader("X-Consultation-Version", updated);
            }
            response.setStatus(204);
        } catch (SecurityException | NoSuchElementException unavailable) {
            // An inaccessible consultation and an absent attachment have the same response.
            response.sendError(404);
        } catch (IllegalArgumentException invalid) {
            response.sendError(400);
        }
        return NONE;
    }

    private static int positiveId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,9}")) throw new IllegalArgumentException();
        return Integer.parseInt(value);
    }
}
