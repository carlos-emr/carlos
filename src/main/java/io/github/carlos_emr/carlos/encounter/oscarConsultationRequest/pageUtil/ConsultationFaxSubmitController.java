/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends or drops the fax of a consultation request that the cover page shows.
 *
 * @since 2026-12-19
 */
@Controller
public class ConsultationFaxSubmitController {

    private final ConsultationFaxSubmissionService submissionService;
    private final CarlosConfirmConsultationViewModelAssembler confirmConsultation;

    public ConsultationFaxSubmitController(ConsultationFaxSubmissionService submissionService,
                                           CarlosConfirmConsultationViewModelAssembler confirmConsultation) {
        this.submissionService = submissionService;
        this.confirmConsultation = confirmConsultation;
    }

    /** The service checks the rights to send faxes and to the patient of the request. */
    @PostMapping("/encounter/oscarConsultationRequest/ConsultationFormFaxQueue")
    @RequiresPrivilege("_con")
    public String queue(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) {
        return switch (submissionService.submit(user, request, response, ConsultationFaxSubmissionInput.fromRequest(request))) {
            case QUEUED -> {
                request.setAttribute("page", confirmConsultation.assemble(request));
                yield "encounter/oscarConsultationRequest/ConfirmConsultationRequest";
            }
            case CORRECTION -> "fax/CoverPage";
            case UNCERTAIN -> "encounter/oscarConsultationRequest/FaxSubmissionUncertain";
            case FAILED -> "forward:/encounter/ViewRequest?error=true";
        };
    }

    /** Goes back to the consultation request; its number is in the form of the cover page. */
    @PostMapping("/encounter/oscarConsultationRequest/ConsultationFormFaxCancel")
    @RequiresPrivilege("_con")
    public String cancel() {
        return "forward:/encounter/ViewRequest";
    }
}
