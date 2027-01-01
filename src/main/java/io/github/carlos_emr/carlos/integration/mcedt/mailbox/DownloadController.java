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

import java.math.BigInteger;
import java.util.List;

import ca.ontario.health.edt.DownloadData;
import ca.ontario.health.edt.DownloadResult;
import ca.ontario.health.edt.ResourceStatus;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;

/** The Download tab of the mailbox: the files that the Ministry has for the clinic. */
@Controller
@RequiresPrivilege("_admin.billing")
public class DownloadController {

    private static final String SHOWN_PAGE = "mcedtDownloadPage";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public DownloadController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    @PostMapping("/mcedt/downloadList")
    public String list(HttpServletRequest request, @RequestParam(required = false) String serviceId,
            @RequestParam(required = false) Integer pageNo, Model model, PageMessages messages) {
        ResourceFilterForm chosen = new ResourceFilterForm(serviceId, null, ResourceStatus.DOWNLOADABLE, pageNo);
        ResourceFilterForm shown = MailboxPage.shown(request, SHOWN_PAGE).filter();
        return tab(model, MailboxPage.load(request, SHOWN_PAGE, chosen.chosenFrom(shown), messages, delegateFactory));
    }

    /** Saves the picked files in the inbox. */
    @PostMapping("/mcedt/downloadSelected")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String download(HttpServletRequest request, @RequestParam(required = false) String serviceId,
            Model model, PageMessages messages) {
        MailboxPage shown = MailboxPage.shown(request, SHOWN_PAGE);
        List<BigInteger> ids = getResourceIds(request).stream().sorted().toList();
        if (ids.isEmpty()) {
            messages.addError("resourceAction.download.fault", "No resource selected for download.");
            return tab(model, shown);
        }
        try {
            DownloadResult result = delegateFactory.getEDTDelegateInstance(serviceId).download(ids);
            for (DownloadData file : result.getData()) {
                if (file.getContent() != null) {
                    String notice = Inbox.save(file, messages);
                    if (notice != null) {
                        messages.addNoteText(notice);
                    }
                }
            }
            messages.addNote("resourceAction.submit.success", McedtMessageCreator.downloadResultToString(result));
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.download.fault", e);
        }
        return tab(model, shown);
    }

    private static String tab(Model model, MailboxPage page) {
        model.addAttribute("tab", "download");
        model.addAttribute("downloadPage", page);
        return "mcedt/mailbox/index";
    }
}
