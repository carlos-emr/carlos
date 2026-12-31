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
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The changes that staff make to a hospital report on its page. {@code hrmActions.js} sends them and shows what became
 * of them, so every answer is JSON, also that to a value the service refuses.
 *
 * @since 2026-12-19
 */
@Controller
@RequiresPrivilege(value = "_hrm", level = SecurityInfoManager.WRITE)
public class HrmReportModifyController {

    private final HrmReportMutationService mutations;

    public HrmReportModifyController(HrmReportMutationService mutations) {
        this.mutations = mutations;
    }

    /** One click signs one report: the service refuses a request that names two. */
    @PostMapping("/hospitalReportManager/ModifySignOff")
    public void signOff(@RequestParam(required = false) String[] reportId,
                        @RequestParam(required = false) String[] signedOff,
                        LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.signOff(user, reportId, signedOff));
    }

    @PostMapping("/hospitalReportManager/ModifyAssignProvider")
    public void assignProvider(@RequestParam(required = false) String reportId,
                               @RequestParam(required = false) String providerNo,
                               LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.assignProvider(user, reportId, providerNo));
    }

    @PostMapping("/hospitalReportManager/ModifyRemoveProvider")
    public void removeProvider(@RequestParam(required = false) String providerMappingId,
                               LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.removeProvider(user, providerMappingId));
    }

    @PostMapping("/hospitalReportManager/ModifyDismissUnknownRecipients")
    public void dismissUnknownRecipients(@RequestParam(required = false) String reportId,
                                         LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.dismissUnknownRecipients(user, reportId));
    }

    @PostMapping("/hospitalReportManager/ModifyAssignDemographic")
    public void assignDemographic(@RequestParam(required = false) String reportId,
                                  @RequestParam(required = false) String demographicNo,
                                  LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.assignDemographic(user, reportId, demographicNo));
    }

    @PostMapping("/hospitalReportManager/ModifyRemoveDemographic")
    public void removeDemographic(@RequestParam(required = false) String reportId,
                                  LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.removeDemographic(user, reportId));
    }

    @PostMapping("/hospitalReportManager/ModifyMakeActiveSubClass")
    public void makeActiveSubClass(@RequestParam(required = false) String reportId,
                                   @RequestParam(required = false) String subClassId,
                                   LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.makeActiveSubClass(user, reportId, subClassId));
    }

    @PostMapping("/hospitalReportManager/ModifyMakeIndependent")
    public void makeIndependent(@RequestParam(required = false) String reportId,
                                LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.makeIndependent(user, reportId));
    }

    @PostMapping("/hospitalReportManager/ModifyUpdateCategory")
    public void updateCategory(@RequestParam(required = false) String reportId,
                               @RequestParam(required = false) String categoryId,
                               LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.updateCategory(user, reportId, categoryId));
    }

    @PostMapping("/hospitalReportManager/ModifySetDescription")
    public void setDescription(@RequestParam(required = false) String reportId,
                               @RequestParam(required = false) String description,
                               Locale locale, LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.setDescription(user, reportId, description, locale));
    }

    @PostMapping("/hospitalReportManager/ModifyAddComment")
    public void addComment(@RequestParam(required = false) String reportId,
                           @RequestParam(required = false) String comment,
                           LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.addComment(user, reportId, comment));
    }

    @PostMapping("/hospitalReportManager/ModifyDeleteComment")
    public void deleteComment(@RequestParam(required = false) String commentId,
                              LoggedInInfo user, HttpServletResponse response) throws IOException {
        answer(response, mutations.deleteComment(user, commentId));
    }

    private static void answer(HttpServletResponse response, HrmReportMutationOutcome outcome) throws IOException {
        response.setStatus(outcome.httpStatus());
        JsonResponseWriter.write(response, outcome);
    }
}
