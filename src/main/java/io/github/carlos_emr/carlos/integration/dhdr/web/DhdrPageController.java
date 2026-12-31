/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrResumeViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrRxLinksViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrFramePolicyResolver;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrSearchService;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * The page with the dispensed drugs of one patient (plan sections 5.2 and 11.3), its links on the prescribing screen
 * and the way back from ONE ID.
 *
 * @since 2026-12-08
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class DhdrPageController {

    /** The name under which each page of the medication history finds its values. */
    private static final String MODEL = "model";

    private final SecurityInfoManager rights;
    private final DhdrRequestResolver requests;
    private final DhdrResumeViewModelAssembler returns;
    private final DhdrRxLinksViewModelAssembler links;
    // Created on first use, because not every clinic has DHDR: each is asked for by the request that needs it.
    private final ObjectProvider<DhdrHistoryViewModelAssembler> histories;
    private final ObjectProvider<DhdrSearchService> searches;
    private final ObjectProvider<DhdrFramePolicyResolver> framePolicy;

    public DhdrPageController(SecurityInfoManager rights, DhdrRequestResolver requests,
            ObjectProvider<DhdrHistoryViewModelAssembler> histories, DhdrResumeViewModelAssembler returns,
            DhdrRxLinksViewModelAssembler links, ObjectProvider<DhdrSearchService> searches,
            ObjectProvider<DhdrFramePolicyResolver> framePolicy) {
        this.rights = rights;
        this.requests = requests;
        this.histories = histories;
        this.returns = returns;
        this.links = links;
        this.searches = searches;
        this.framePolicy = framePolicy;
    }

    /**
     * Opens with the identity of the patient in CARLOS and the usual period. The user starts the search; the script does
     * so only for a search that waited for ONE ID. Switched on but not set up, the page says what an administrator has
     * to finish.
     */
    @GetMapping("/dhdr/history")
    @RequiresSignIn("asks for _rx for the patient itself")
    public String showHistory(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            Locale locale, Model model) {
        var asked = requests.patient(request, user, locale);
        boolean canSaveDefault = rights.hasPrivilege(user, "_pref", "w", null);
        model.addAttribute(MODEL, histories.getObject().assemble(asked.demographicNo(), asked.providerNo(),
                asked.availability(), canSaveDefault, locale, searches.getObject().today())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        asked.log(LogConst.READ, "history");
        DhdrWebReplies.applySensitiveHeaders(response);
        // The consent viewlet is framed from an allowlisted origin, and may sign in to ONE ID in
        // its frame; any other frame is refused by the browser and reported to the page.
        DhdrWebReplies.applyPagePolicy(request, response, framePolicy.getObject().frameOrigins());
        return "dhdr/history";
    }

    /**
     * Where ONE ID returns a window that connected again from the DHDR page (plan section 6.5). It reads nothing about
     * a patient: the window keeps a note of its own, which sends it back to the page of its patient, and that page asks
     * for the right.
     */
    @GetMapping("/dhdr/resume")
    @RequiresPrivilege("_rx")
    public String resume(HttpServletRequest request, HttpServletResponse response, Locale locale, Model model) {
        requests.enabled();
        DhdrWebReplies.applySensitiveHeaders(response);
        DhdrWebReplies.applyPagePolicy(request, response, List.of());
        model.addAttribute(MODEL, returns.assemble(request.getContextPath(), locale));
        return "dhdr/resume";
    }

    /**
     * The links that the prescribing screen loads beside "Timeline Drug Profile" (plan section 11.2). The two about
     * coverage are required whether or not DHDR is switched on. While its tables cannot be read there are none, because
     * their addresses are settings. Nothing about the patient is read, so there is no entry in the access log.
     */
    @GetMapping("/dhdr/rxLinks")
    @RequiresSignIn("asks for _rx for the patient itself")
    public String showRxLinks(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            Locale locale, Model model) {
        int demographicNo = requests.requirePatient(request, user);
        DhdrWebReplies.applySensitiveHeaders(response);
        model.addAttribute(MODEL,
                links.assemble(requests.now(), demographicNo, DhdrRequestResolver.texts(locale)));
        return "dhdr/rxLinks";
    }
}
