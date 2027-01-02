/**
 * Copyright (c) 2014-2015. KAI Innovations Inc. All Rights Reserved.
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
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.mailbox.AutomaticUpload.State;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Sends every file of the outbox to the Ministry. The page shows the progress: it asks for one step after the other,
 * the upload or the submission of one file.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_admin.billing")
public class AutomaticUploadController {

    private static final String SESSION_KEY = "mcedtAutomaticUpload";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public AutomaticUploadController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    @PostMapping(value = "/mcedt/autoUpload", params = "!method")
    public String start(HttpServletRequest request, Model model, PageMessages messages) {
        boolean complete = ActionUtils.stageGeneratedClaimFiles();
        AutomaticUpload upload = new AutomaticUpload(ActionUtils.getUploadList(), complete);
        request.getSession().setAttribute(SESSION_KEY, upload);
        return page(upload, model, messages);
    }

    @GetMapping("/mcedt/openAutoUpload")
    public String show(HttpServletRequest request, Model model, PageMessages messages) {
        return page(shown(request), model, messages);
    }

    @PostMapping("/mcedt/autoUploadToMcedt")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String uploadNext(HttpServletRequest request, Model model, PageMessages messages) {
        AutomaticUpload upload = shown(request);
        // A page that is reloaded while its step runs asks for the step again, and a file must not be sent twice.
        synchronized (upload) {
            upload.due(State.WAITING).ifPresent(file -> uploadFile(file, upload, messages));
        }
        return page(upload, model, messages);
    }

    private void uploadFile(AutomaticUpload.Entry file, AutomaticUpload upload, PageMessages messages) {
        try {
            file.uploaded(new OutboxFile(file.getName()).upload(resourceType(file.getName()), delegateFactory));
        } catch (Exception e) {
            upload.stop();
            McedtMessageCreator.addFailure(messages, "uploadAction.upload.failure", e);
        }
    }

    @PostMapping("/mcedt/autoUploadSubmitToMcedt")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String submitUploaded(HttpServletRequest request, Model model, PageMessages messages) {
        AutomaticUpload upload = shown(request);
        synchronized (upload) {
            upload.due(State.UPLOADED).ifPresent(file -> submitFile(file, upload, messages));
        }
        return page(upload, model, messages);
    }

    private void submitFile(AutomaticUpload.Entry file, AutomaticUpload upload, PageMessages messages) {
        try {
            OutboxFile outboxFile = new OutboxFile(file.getName());
            file.submitted(outboxFile.submit(file.uploadId(), delegateFactory));
            if (file.getState() == State.SUBMITTED && !outboxFile.archive(messages)) {
                upload.stop();
            }
        } catch (Exception e) {
            upload.stop();
            McedtMessageCreator.addFailure(messages, "uploadAction.submit.failure", e);
        }
    }

    private static AutomaticUpload shown(HttpServletRequest request) {
        AutomaticUpload upload = (AutomaticUpload) request.getSession().getAttribute(SESSION_KEY);
        return upload == null ? new AutomaticUpload(List.of(), true) : upload;
    }

    /** The warning comes with every page, because each page but the last is replaced at once. */
    private static String page(AutomaticUpload upload, Model model, PageMessages messages) {
        if (!upload.isComplete()) {
            messages.addError("uploadAction.stage.failure");
        }
        model.addAttribute("page", AutomaticUploadViewModel.of(upload));
        return "mcedt/mailbox/autoUpload";
    }

    private static String resourceType(String fileName) {
        if (fileName.startsWith("OBEC")) {
            return "OB";
        }
        return fileName.startsWith("H") ? "CL" : "";
    }
}
