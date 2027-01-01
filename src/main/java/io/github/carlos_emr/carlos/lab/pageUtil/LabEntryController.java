/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.IOException;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.LabTest;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService;
import io.github.carlos_emr.carlos.lab.service.ManualLabEntryService.Outcome;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The window in which staff type in a laboratory report that came on paper. */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class LabEntryController {

    private static final String PAGE = "oscarMDS/CreateLab";
    private static final String ADDRESS = "/oscarMDS/ViewCreateLab";

    private final ManualLabEntryService labs;

    public LabEntryController(ManualLabEntryService labs) {
        this.labs = labs;
    }

    /**
     * Shows an empty form.
     *
     * @param submission names what became of the report that this window has just sent
     */
    @GetMapping(ADDRESS)
    public String show(@RequestParam(required = false) String submission, HttpServletRequest request,
                       Model model, PageMessages messages) {
        // HEAD comes here as well, and must not use up the message that the user is to see.
        if ("GET".equals(request.getMethod())) {
            Outcome outcome = ManualLabSubmissionReceipt.consume(request.getSession(false), submission);
            switch (outcome) {
                case STORED -> messages.addNote("oscarMDS.createLab.submitSuccess");
                case ALREADY_RECORDED -> messages.addError("oscarMDS.createLab.submitDuplicate");
                case UNKNOWN -> messages.addError("oscarMDS.createLab.submitUnknown");
                case null -> { }
            }
        }
        model.addAttribute("testNamePattern", LabTest.TEST_NAME_PATTERN);
        return PAGE;
    }

    /** Sends the boxes of one more test, which the page puts below the others. */
    @GetMapping("/oscarMDS/ViewCreateLabTest")
    public String showTest(@RequestParam(required = false) String id, Model model, HttpServletResponse response)
            throws IOException {
        if (id != null && !id.matches("[0-9]{1,9}")) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid test id");
            return null;
        }
        model.addAttribute("testRowId", id == null ? "0" : id);
        model.addAttribute("testNamePattern", LabTest.TEST_NAME_PATTERN);
        return "oscarMDS/CreateLabTest";
    }

    /** Stores the report, or shows the form again with everything typed and the reason. */
    @PostMapping("/oscarMDS/SaveManualLab")
    public String submit(@Valid @ModelAttribute ManualLabForm form, BindingResult problems, LoggedInInfo user,
                         HttpServletRequest request, HttpServletResponse response, Model model, PageMessages messages) {
        List<ManualLabTestInput> tests = ManualLabTestInput.read(request);
        List<String> testProblems = form.testProblems(tests);
        if (!problems.hasErrors() && testProblems.isEmpty()) {
            ManualLabEntryService.Result result = labs.submit(form.toLab(tests), user, request.getRemoteAddr());
            if (result.outcome() != null) {
                showResultInEmptyForm(result.outcome(), request, response);
                return null;
            }
            messages.addError(result.problem());
        } else {
            messages.addErrors(problems);
            testProblems.forEach(messages::addError);
        }
        // The page fills its boxes from the request; it only has to know which tests to draw.
        model.addAttribute("testNamePattern", LabTest.TEST_NAME_PATTERN);
        model.addAttribute("submittedLabRows", tests.stream().map(ManualLabTestInput::row).toList());
        model.addAttribute("lastSubmittedLabRow", tests.isEmpty() ? 0 : tests.getLast().row());
        return PAGE;
    }

    /**
     * A reload of the answer must not send the report again: its text carries the time, so that the second one would
     * be stored as well.
     */
    private static void showResultInEmptyForm(Outcome outcome, HttpServletRequest request,
                                              HttpServletResponse response) {
        String receipt = ManualLabSubmissionReceipt.save(request.getSession(), outcome);
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader(HttpHeaders.LOCATION,
                request.getContextPath() + LocalAddress.of(ADDRESS).with("submission", receipt));
    }
}
