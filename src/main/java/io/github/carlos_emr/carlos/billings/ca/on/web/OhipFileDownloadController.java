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
 *
 * Modifications by CARLOS Contributors, 2026.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipFileDownloadService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.StoredFileDownload;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.FileNotFoundException;
import java.io.IOException;

/** Sends a claim file for OHIP, or the list of its claims, from the page of the claim files. */
@Controller
public class OhipFileDownloadController {

    private final OhipFileDownloadService files;

    public OhipFileDownloadController(OhipFileDownloadService files) {
        this.files = files;
    }

    /** The right to see bills opens the page with the links; the service then asks whose bills are in the file. */
    @GetMapping("/billing/CA/ON/OhipFileDownload")
    @RequiresPrivilege("_billing")
    public void send(@RequestParam String filename, LoggedInInfo user, HttpServletRequest request,
                     HttpServletResponse response) throws IOException {
        try (var file = files.open(user, filename)) {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_OHIP, file.name(),
                    request.getRemoteAddr());
            StoredFileDownload.send(response, file);
        } catch (FileValidationException _) {
            // A name that no file can have is a mistake in the request, not a refused right.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid filename parameter.");
        }
    }

    @ExceptionHandler
    public void reportMissing(FileNotFoundException failure, HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND, "Download file not found.");
    }

    /** The file may not be sent now. The reason is a text written for the user. */
    @ExceptionHandler
    public void explainConflict(BillingFileWriteException failure, HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_CONFLICT, failure.reason().publicMessage());
    }
}
