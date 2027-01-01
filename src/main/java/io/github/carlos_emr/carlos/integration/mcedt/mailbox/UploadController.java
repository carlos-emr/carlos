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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import ca.ontario.health.edt.Faultexception;
import ca.ontario.health.edt.ResponseResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.McedtNoticeException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.isAccepted;

/** The Upload tab of the mailbox: the files of the outbox, of which the user picks those to send or to delete. */
@Controller
@RequiresPrivilege("_admin.billing")
public class UploadController {

    private static final String ADD_PAGE = "mcedt/mailbox/addUpload";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public UploadController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    @GetMapping(value = "/mcedt/upload", params = "!method")
    public String show(Model model, PageMessages messages) {
        // Copies the claim files generated since the last open into the outbox; a file that
        // fails to copy is retried on the next open. The failure itself is only in the server
        // log, so the tab says when the list may be missing a file.
        if (!ActionUtils.stageGeneratedClaimFiles()) {
            messages.addError("uploadAction.stage.failure");
        }
        return tab(model);
    }

    @GetMapping("/mcedt/openAddUploadMailbox")
    public String showAddPage() {
        return ADD_PAGE;
    }

    @PostMapping("/mcedt/addUploadFile")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String add(@RequestParam(required = false) MultipartFile addUploadFile, Model model, PageMessages messages) {
        if (addUploadFile == null) {
            messages.addErrorText(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            return ADD_PAGE;
        }
        try {
            String name = OutboxFile.add(addUploadFile).name();
            messages.addNote("uploadAction.upload.add.success", name + " is succesfully added to the uploads list!");
            return tab(model);
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "uploadAction.upload.add.failure", e);
            return ADD_PAGE;
        }
    }

    @ExceptionHandler
    public String refused(UploadRefusedException refused, PageMessages messages) {
        messages.addErrors(refused);
        return ADD_PAGE;
    }

    /**
     * Sends the picked files one after the other. The first failure ends it, and the messages tell which files were
     * sent before.
     *
     * @param fileName     the names of the files, divided by commas
     * @param resourceType the type of each of the files, in the same order
     */
    @PostMapping("/mcedt/uploadAndSubmitToMcedt")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String send(@RequestParam(required = false) String fileName,
            @RequestParam(required = false) String resourceType, Model model, PageMessages messages) {
        try {
            send(OutboxFile.named(fileName), StringUtils.defaultString(resourceType).split(","), messages);
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "uploadAction.upload.submit.failure", e);
        }
        return tab(model);
    }

    private void send(List<OutboxFile> files, String[] resourceTypes, PageMessages messages)
            throws IOException, Faultexception {
        if (resourceTypes.length != files.size() || Arrays.stream(resourceTypes).anyMatch(String::isBlank)) {
            throw new McedtNoticeException("Every file needs a type");
        }
        for (int i = 0; i < resourceTypes.length; i++) {
            if (!send(files.get(i), resourceTypes[i], messages)) {
                return;
            }
        }
    }

    /** @return {@code false} if the file was sent but could not be moved out of the outbox */
    private boolean send(OutboxFile file, String resourceType, PageMessages messages)
            throws IOException, Faultexception {
        ResponseResult receipt = file.upload(resourceType, delegateFactory);
        if (!isAccepted(receipt)) {
            messages.addError("uploadAction.upload.failure", refusal(receipt));
            return true;
        }
        receipt = file.submit(receipt.getResourceID(), delegateFactory);
        if (!isAccepted(receipt)) {
            messages.addError("uploadAction.submit.failure", refusal(receipt));
            return true;
        }
        messages.addNote("uploadAction.submit.success", McedtMessageCreator.responseResultToString(receipt));
        return file.archive(messages);
    }

    private static String refusal(ResponseResult receipt) {
        return receipt.getDescription() + ": " + receipt.getResult().getMsg();
    }

    /** @param fileName the names of the files, divided by commas */
    @PostMapping("/mcedt/uploadDelete")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String delete(@RequestParam(required = false) String fileName, Model model, PageMessages messages) {
        List<String> notDeleted = new ArrayList<>();
        try {
            for (OutboxFile file : OutboxFile.named(fileName)) {
                if (!file.delete()) {
                    notDeleted.add(file.name());
                }
            }
        } catch (RuntimeException e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.delete.fault", e);
        }
        if (!notDeleted.isEmpty()) {
            messages.addError("resourceAction.delete.fault", String.join(", ", notDeleted));
        }
        return tab(model);
    }

    private static String tab(Model model) {
        model.addAttribute("tab", "upload");
        model.addAttribute("files", ActionUtils.getUploadList());
        return "mcedt/mailbox/index";
    }
}
