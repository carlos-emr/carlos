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

package io.github.carlos_emr.carlos.eform.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager.AmbiguousLabLinksException;
import io.github.carlos_emr.carlos.eform.service.EFormAttachmentService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stores what is attached to a saved letter. {@code attachEform.js} takes nothing but the text {@code ok} for a
 * success.
 *
 * @since 2001-01-01
 */
@Controller
public class EFormAttachmentController {

    private final EFormAttachmentService attachments;

    public EFormAttachmentController(EFormAttachmentService attachments) {
        this.attachments = attachments;
    }

    @PostMapping("/eform/attachDoc")
    @RequiresPrivilege(value = "_eform", level = SecurityInfoManager.UPDATE)
    public void attach(@Valid @ModelAttribute EFormAttachmentForm form, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        try {
            attachments.replace(user, form.requestId(), form.demoNo(), form.selection());
        } catch (OptimisticLockingFailureException _) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        } catch (AmbiguousLabLinksException _) {
            // The error page would leave out what the user has to do.
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setHeader("Cache-Control", "no-store");
            write(response, "Attachments were not changed. " + AmbiguousLabLinksException.REVIEW_MESSAGE);
            return;
        } catch (IllegalArgumentException _) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        write(response, "ok");
    }

    // FindSecBugs XSS_SERVLET: plain text without anything from the request.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "plain text without anything from the request")
    private static void write(HttpServletResponse response, String text) throws IOException {
        response.setContentType("text/plain;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().write(text);
    }
}
