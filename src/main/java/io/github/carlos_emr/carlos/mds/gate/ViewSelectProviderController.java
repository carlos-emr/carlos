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
package io.github.carlos_emr.carlos.mds.gate;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.mds.web.ForwardRecipientsViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RequestNegotiation;

/**
 * The choice of the providers to whom a lab or document is forwarded. The lab pages open it as a window, and
 * {@code ForwardSelectedRows} of {@code oscarMDSIndex.js} loads it into the dialog of the Inbox and the document viewers.
 *
 * @since 2026-04-13
 */
@Controller
public class ViewSelectProviderController {

    private final ForwardRecipientsViewModelAssembler recipients;

    public ViewSelectProviderController(ForwardRecipientsViewModelAssembler recipients) {
        this.recipients = recipients;
    }

    @GetOrPostMapping("/oscarMDS/ViewSelectProvider")
    @RequiresPrivilege("_lab")
    public String show(HttpServletRequest request, LoggedInInfo user, Model model) {
        boolean window = !RequestNegotiation.isAjax(request);
        model.addAttribute("page", recipients.assemble(user.getLoggedInProviderNo(), window));
        return window ? "oscarMDS/SelectProvider" : "oscarMDS/forwardRecipients";
    }
}
