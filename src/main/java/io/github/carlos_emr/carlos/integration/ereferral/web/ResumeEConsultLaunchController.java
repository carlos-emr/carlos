/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.launch.web.EConsultResumeController;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import java.io.IOException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@code GET /econsult/resume}: returns the window to its OntarioMD OTNhub Contextual Launch after ONE ID
 * step-up re-authentication ({@code OneIdReturnDestination.ECONSULT_RESUME}).
 *
 * <p>Follows CARLOS {@code Resume*} GET action naming conventions and delegates directly to
 * {@link EConsultResumeController}.</p>
 *
 * @since 2026-12-21
 */
@PageController
public class ResumeEConsultLaunchController extends EConsultResumeController {

    private static final long serialVersionUID = 1L;

    public ResumeEConsultLaunchController(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            ObjectProvider<ContextualLaunchService> contextualLaunchService) {
        super(securityInfoManager, availability, contextualLaunchService);
    }

    @RequestMapping(path = "/econsult/resume", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/launch/econsultResume.jsp")
    public String resume(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }
}
