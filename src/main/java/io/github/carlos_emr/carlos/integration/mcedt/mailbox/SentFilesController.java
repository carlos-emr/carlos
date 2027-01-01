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

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.mcedt.DelegateFactory;
import io.github.carlos_emr.carlos.integration.mcedt.McedtConstants;
import io.github.carlos_emr.carlos.integration.mcedt.McedtMessageCreator;
import io.github.carlos_emr.carlos.integration.mcedt.ResourceFilterForm;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.getResourceIds;
import static io.github.carlos_emr.carlos.integration.mcedt.ActionUtils.isAccepted;

/**
 * The Sent tab of the mailbox: the files that the Ministry got from the clinic.
 *
 * @since 2026-12-29
 */
@Controller
@RequiresPrivilege("_admin.billing")
public class SentFilesController {

    private static final String SHOWN_PAGE = "mcedtSentPage";

    private final DelegateFactory delegateFactory;

    /**
     * Creates the controller with the MCEDT delegate factory.
     *
     * @param delegateFactory DelegateFactory factory supplying EDT delegates
     */
    public SentFilesController(DelegateFactory delegateFactory) {
        this.delegateFactory = delegateFactory;
    }

    @PostMapping("/mcedt/sentList")
    public String list(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        ResourceFilterForm shown = MailboxPage.shown(request, SHOWN_PAGE).filter();
        return tab(request, model, MailboxPage.load(request, SHOWN_PAGE, filter.chosenFrom(shown), messages, delegateFactory), null);
    }

    /** Shows the list again, with a dialog that has the details of one file. */
    @GetMapping(value = "/mcedt/resourceInfo", params = "!method")
    public String showDetails(HttpServletRequest request, @RequestParam(required = false) String serviceId,
            Model model, PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);
        Detail detail = null;
        try {
            detail = delegateFactory.getEDTDelegateInstance(serviceId).info(ids);
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "updateAction.unspecified.errorLoading", e);
        }
        return tab(request, model, MailboxPage.shown(request, SHOWN_PAGE), detail);
    }

    @PostMapping("/mcedt/sentDelete")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String delete(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);
        try {
            EDTDelegate service = delegateFactory.getEDTDelegateInstance(filter.serviceId());
            for (ResponseResult answer : service.delete(ids).getResponse()) {
                messages.addNote("resourceAction.delete.success", McedtMessageCreator.responseResultToString(answer));
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "resourceAction.delete.fault", e);
        }
        return tab(request, model, MailboxPage.load(request, SHOWN_PAGE, filter, messages, delegateFactory), null);
    }

    /** Hands in a file that was only uploaded. */
    @PostMapping("/mcedt/reSubmit")
    @RequiresPrivilege(value = "_admin.billing", level = SecurityInfoManager.WRITE)
    public String submit(HttpServletRequest request, @ModelAttribute ResourceFilterForm filter, Model model,
            PageMessages messages) {
        List<BigInteger> ids = getResourceIds(request);
        try {
            EDTDelegate service = delegateFactory.getEDTDelegateInstance(filter.serviceId());
            for (ResponseResult answer : service.submit(ids).getResponse()) {
                String text = McedtMessageCreator.responseResultToString(answer);
                if (isAccepted(answer)) {
                    messages.addNote("uploadAction.submit.success", text);
                } else {
                    messages.addError("uploadAction.submit.failure", text);
                }
            }
        } catch (Exception e) {
            McedtMessageCreator.addFailure(messages, "uploadAction.submit.failure", e);
        }
        return tab(request, model, MailboxPage.load(request, SHOWN_PAGE, filter, messages, delegateFactory), null);
    }

    private static String tab(HttpServletRequest request, Model model, MailboxPage page, Detail detail) {
        TypeListResult types = (TypeListResult) request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST);
        model.addAttribute("page", MailboxViewModel.sent(page, types, detail));
        return "mcedt/mailbox/index";
    }
}
