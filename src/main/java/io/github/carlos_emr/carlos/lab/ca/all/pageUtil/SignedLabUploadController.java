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
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.lab.service.SignedLabImportService;
import io.github.carlos_emr.carlos.lab.service.SignedLabImportService.Answer;
import io.github.carlos_emr.carlos.lab.service.SignedLabImportService.Delivery;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

/**
 * The address to which laboratory interfaces outside CARLOS send their reports. Address, parameters and the XML answer are the
 * protocol of these programs; {@code docs/excelleris-pull.md} describes one of them.
 */
@Controller
@RequiresPrivilege(value = "_lab", level = SecurityInfoManager.WRITE)
public class SignedLabUploadController {

    private final SignedLabImportService reports;

    public SignedLabUploadController(SignedLabImportService reports) {
        this.reports = reports;
    }

    /** @param withStatus sent with any value by a sender that reads the HTTP status instead of the page */
    @PostMapping("/lab/newLabUpload")
    public String receive(@RequestParam(required = false) MultipartFile importFile, @RequestParam(required = false) String service,
            @RequestParam(required = false) String key, @RequestParam(required = false) String signature,
            @RequestParam(name = "use_http_response_code", required = false) String withStatus,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        Answer answer = reports.receive(user, new Delivery(importFile, service, key, signature, request.getRemoteAddr()));
        if (withStatus != null) {
            if (answer.status() >= HttpServletResponse.SC_BAD_REQUEST && !answer.reasonNamed()) {
                response.sendError(answer.status(), answer.outcome());
                return null;
            }
            // Not sendError: its page has no room for the reason, and it answers a status below 400 with 500.
            response.setStatus(answer.status());
        }
        return page(answer, model);
    }

    /** A request without a file gets the answer that one with an unusable file gets. */
    @GetMapping("/lab/newLabUpload")
    public String refuse(Model model) {
        return page(Answer.withoutFile(), model);
    }

    /** An empty or oversized file. The status stays 200, as before: a sender would take another one for a fault of the server. */
    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return "common/uploadRejected";
    }

    private static String page(Answer answer, Model model) {
        model.addAttribute("outcome", answer.outcome());
        model.addAttribute("audit", answer.audit());
        return "lab/CA/ALL/uploadComplete";
    }
}
