/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.tickler.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * View gate for {@code tickler/ticklerSuggestedText.jsp}. Enforces {@code _tickler}
 * {@code w} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/tickler/} location. Part of the tickler-module JSP-gating migration (PR #1670).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewTicklerSuggestedTextController extends PageSupport {

    /**
     * Executes the privilege check and forwards to the gated JSP.
     *
     * @return {@code SUCCESS} when the caller holds {@code _tickler w};
     *         the package-level {@code global-exception-mappings} in
     *         {@code struts-scheduling.xml} routes the {@link SecurityException}
     *         thrown on denial to {@code /securityError}.
     * @throws Exception if the underlying {@code ActionSupport.execute} contract
     *         declares one (not thrown by this implementation)
     * @since 2026-04-13
     */
    @GetOrPostMapping("/tickler/ViewTicklerSuggestedText")
    @RequiresPrivilege(value = "_tickler", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/tickler/ticklerSuggestedText.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
