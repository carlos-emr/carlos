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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.dhdr.assembler.DhdrResumeViewModelAssembler;
import io.github.carlos_emr.carlos.integration.dhdr.service.DhdrAvailabilityResolver;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.util.List;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * {@code GET dhdr/resume}: where ONE ID returns a window that reconnected from the DHDR page (plan
 * section 6.5). It renders one small page and reads nothing about any patient; the window's own
 * note sends it back to its patient's DHDR page, which makes its own access check. Nothing is kept
 * on the server and nothing is written.
 *
 * @since 2026-12-08
 */
@PageController
public class ResumeDhdrSearchController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final ObjectProvider<DhdrAvailabilityResolver> availabilityResolver;
    private final ObjectProvider<DhdrResumeViewModelAssembler> assembler;

    /**
     * @param availabilityResolver DhdrAvailabilityResolver reads DHDR's state
     * @param assembler            DhdrResumeViewModelAssembler builds the page
     */
    public ResumeDhdrSearchController(ObjectProvider<DhdrAvailabilityResolver> availabilityResolver, ObjectProvider<DhdrResumeViewModelAssembler> assembler) {
        this.availabilityResolver = availabilityResolver;
        this.assembler = assembler;
    }

    @GetMapping("/dhdr/resume")
    @RequiresPrivilege("_rx")
    @Outcome(view = "/WEB-INF/jsp/dhdr/resume.jsp")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!availabilityResolver.getObject().resolve().isEnabled()) {
            DhdrWebReplies.sendError(response, HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        DhdrWebReplies.applySensitiveHeaders(response);
        DhdrWebReplies.applyPagePolicy(request, response, List.of());
        request.setAttribute("model",
                assembler.getObject().assemble(request.getContextPath(), LocaleUtils.resolveBundleLocale(request)));
        return SUCCESS;
    }
}
