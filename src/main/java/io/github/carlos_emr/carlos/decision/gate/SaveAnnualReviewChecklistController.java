/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute and/or modify it under GPL version 3 or later.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision.gate;

import java.io.IOException;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import io.github.carlos_emr.carlos.decision.AnnualReviewConfig;

import org.springframework.web.bind.annotation.PostMapping;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** POST endpoint for the shared annual review checklist document. */
@PageController
public final class SaveAnnualReviewChecklistController extends AnnualReviewEditorController {
    /** Creates a save action with the shared privilege service. */
    public SaveAnnualReviewChecklistController(SecurityInfoManager security) {
        super(security);
    }

    /** Accepts an authorized POST for the annual review checklist document. */
    @PostMapping("/decision/annualreview/SaveAnnualReviewChecklist")
    @RequiresPrivilege(value = "_form", level = SecurityInfoManager.WRITE)
    @Outcome(redirect = "/decision/annualreview/checklistedit")
    @Outcome(name = "input", view = "/WEB-INF/jsp/decision/annualreview/checklistedit.jsp")
    @Override
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return save(request, response, AnnualReviewConfig.CHECKLIST);
    }
}
