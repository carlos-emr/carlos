/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shows a PDF that the server has prepared for an e-mail, before the e-mail is sent.
 *
 * @since 2026-12-31
 */
@Controller
public class PreparedPdfController {
    private final PdfPreviewCapabilityService preparedPdfs;

    public PreparedPdfController(PdfPreviewCapabilityService preparedPdfs) {
        this.preparedPdfs = preparedPdfs;
    }

    /** @param previewToken stands for one file, for a short time and only for the user and session that prepared it */
    @GetMapping("/previewPreparedPdf")
    @RequiresSignIn("the token is valid only for the user and the session that prepared the PDF")
    public void show(@RequestParam(required = false) String previewToken, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        Path pdf = preparedPdfs.resolve(request, user, previewToken);
        if (pdf == null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        response.setContentType("application/pdf");
        response.setContentLengthLong(Files.size(pdf));
        // nosemgrep: semgrep.carlos.httpservlet-path-traversal -- the service returns only a file that this server has prepared, never a path of the request
        Files.copy(pdf, response.getOutputStream());
    }
}
