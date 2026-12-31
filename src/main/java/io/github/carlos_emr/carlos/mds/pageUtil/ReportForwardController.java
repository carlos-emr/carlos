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
package io.github.carlos_emr.carlos.mds.pageUtil;

import java.io.IOException;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.ReportForwardingService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Forwards reports to other providers: the ticked ones of the inbox or of the list of reports, or the one that a page
 * shows.
 */
@Controller
@RequiresSignIn("asks for _lab itself, because the inbox reads a refusal as JSON")
public class ReportForwardController {

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final ReportForwardingService forwarding;

    public ReportForwardController(SecurityInfoManager securityInfoManager, ReportForwardingService forwarding) {
        this.securityInfoManager = securityInfoManager;
        this.forwarding = forwarding;
    }

    /** The inbox forwards by a script, which sends {@code ajax=yes}. The list of reports is shown again. */
    @PostMapping("/oscarMDS/ReportReassign")
    public String forwardSelection(@ModelAttribute ReportForwardForm form, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        if ("yes".equals(form.ajax())) {
            answerInbox(form, user, response);
            return null;
        }
        forward(form, user);
        return "redirect:" + returnTo("/lab/ViewDemographicLab", form, user);
    }

    @PostMapping("/oscarMDS/Forward")
    public String forwardMdsReport(@ModelAttribute ReportForwardForm form, LoggedInInfo user) {
        return forwardShownReport("/oscarMDS/ViewSegmentDisplay", form, user);
    }

    @PostMapping("/lab/CA/ON/Forward")
    public String forwardCmlReport(@ModelAttribute ReportForwardForm form, LoggedInInfo user) {
        return forwardShownReport("/lab/CA/ON/ViewCMLDisplay", form, user);
    }

    @PostMapping("/lab/CA/BC/Forward")
    public String forwardPathNetReport(@ModelAttribute ReportForwardForm form, LoggedInInfo user) {
        return forwardShownReport("/lab/CA/BC/ViewLabDisplay", form, user);
    }

    private String forwardShownReport(String page, ReportForwardForm form, LoggedInInfo user) {
        forward(form, user);
        return "redirect:" + returnTo(page, form, user).with("segmentID", form.reports().getFirst()[0]);
    }

    private static LocalAddress returnTo(String page, ReportForwardForm form, LoggedInInfo user) {
        return LocalAddress.of(page).with("providerNo", user.getLoggedInProviderNo())
                .withOptional("searchProviderNo", form.searchProviderNo()).withOptional("status", form.status());
    }

    private void forward(ReportForwardForm form, LoggedInInfo user) {
        if (!securityInfoManager.hasPrivilege(user, "_lab", SecurityInfoManager.WRITE, null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }
        List<String> favorites;
        try {
            favorites = form.favorites();
            forwarding.forward(form.reports(), form.recipients(), user);
        } catch (IllegalArgumentException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Not a selection of reports and providers",
                    invalid);
        }
        if (favorites != null) {
            try {
                forwarding.replaceFavorites(user.getLoggedInProviderNo(), favorites);
            } catch (RuntimeException failure) {
                // The reports are forwarded, and an error would make the user do it again.
                logger.error("The favourite recipients of a provider were not stored: {}",
                        LogSafe.exceptionTrace(failure));
            }
        }
    }

    /**
     * {@code accepted} says that the reports may have been forwarded. The inbox then asks its user to look before
     * trying again.
     */
    private void answerInbox(ReportForwardForm form, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        try {
            forward(form, user);
        } catch (RuntimeException failure) {
            logger.warn("Reports of the inbox were not forwarded: {}", LogSafe.exceptionTrace(failure));
            response.setStatus(switch (failure) {
                case SecurityException _ -> HttpServletResponse.SC_FORBIDDEN;
                case ResponseStatusException _ -> HttpServletResponse.SC_BAD_REQUEST;
                default -> HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
            });
            JsonResponseWriter.write(response, failure instanceof CommonLabResultData.RoutingNotConfirmedException
                    ? Map.of("success", false, "accepted", true) : Map.of("success", false));
            return;
        }
        JsonResponseWriter.write(response, Map.of("success", true, "files", form.files()));
    }
}
