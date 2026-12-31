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
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.List;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.MessageList;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The lists of messages: the mailboxes of the user, and the messages that belong to a patient. */
@Controller
public class MessageListController {

    private static final String MAILBOX_PAGE = "messenger/DisplayMessages";
    private static final String PATIENT_PAGE = "messenger/DisplayDemographicMessages";
    /** The box of the mailbox page that shows the messages of one patient. */
    private static final String PATIENT_BOX = "3";
    private static final Pattern PATIENT_NUMBER = Pattern.compile("[1-9][0-9]{0,9}");

    private final MessagingManager messages;
    private final MessengerDemographicManager patientLinks;
    private final MsgSessionBeanResolver sessionBeans;
    private final SecurityInfoManager rights;

    public MessageListController(MessagingManager messages, MessengerDemographicManager patientLinks,
            MsgSessionBeanResolver sessionBeans, SecurityInfoManager rights) {
        this.messages = messages;
        this.patientLinks = patientLinks;
        this.sessionBeans = sessionBeans;
        this.rights = rights;
    }

    @GetOrPostMapping(value = "/messenger/DisplayMessages", params = {"!btnDelete", "!btnRead", "!btnUnread"})
    @RequiresPrivilege("_msg")
    public String showMailbox(HttpServletRequest request, LoggedInInfo user, Model model) {
        requireListedChart(request, user);
        prepareMailbox(request, user, model);
        return MAILBOX_PAGE;
    }

    @PostMapping("/messenger/ArchiveMessages")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String archive(@RequestParam(required = false) List<Long> messageNo, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        requireListedChart(request, user);
        return changeTicked(messageNo, MessageList.STATUS_DELETED, request, user, model);
    }

    @PostMapping("/messenger/MarkMessagesRead")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String markRead(@RequestParam(required = false) List<Long> messageNo, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        requireListedChart(request, user);
        return changeTicked(messageNo, MessageList.STATUS_READ, request, user, model);
    }

    @PostMapping("/messenger/MarkMessagesUnread")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String markUnread(@RequestParam(required = false) List<Long> messageNo, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        requireListedChart(request, user);
        return changeTicked(messageNo, MessageList.STATUS_NEW, request, user, model);
    }

    /** Takes messages out of the archive. They come back as read ones. */
    @PostMapping("/messenger/ReDisplayMessages")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String restore(@RequestParam(required = false) List<Long> messageNo, HttpServletRequest request,
            LoggedInInfo user, Model model) {
        requireRightToListPatient(request, user);
        return changeTicked(messageNo, MessageList.STATUS_READ, request, user, model);
    }

    /** Archives the message that the user has open. */
    @PostMapping("/messenger/DeleteMessage")
    @RequiresPrivilege("_msg")
    public String archiveOpened(@RequestParam int messageNo, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        requireOwnMessage(user, messageNo);
        requireRightToListPatient(request, user);
        prepareMailbox(request, user, model);
        messages.deleteMessage(user, messageNo);
        return MAILBOX_PAGE;
    }

    @GetMapping(value = "/messenger/DisplayDemographicMessages", params = "!messageNo")
    @RequiresPrivilege("_msg")
    public String showForPatient(@RequestParam(name = "demographic_no", required = false) String demographicNo,
            HttpServletRequest request, LoggedInInfo user) {
        requireChart(user, demographicNo);
        sessionBeans.resolve(request.getSession(), user);
        return PATIENT_PAGE;
    }

    /** Unlinks all ticked messages from the patient, or none: each has to be the user's own. */
    @PostMapping("/messenger/UnlinkDemographicMessages")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String unlinkFromPatient(@RequestParam(name = "demographic_no", required = false) String demographicNo,
            @RequestParam(required = false) List<Integer> messageNo, HttpServletRequest request, LoggedInInfo user) {
        requireChart(user, demographicNo);
        sessionBeans.resolve(request.getSession(), user);
        if (messageNo != null) {
            messageNo.forEach(message -> requireOwnMessage(user, message));
            patientLinks.detachDemographicFromMessages(user, messageNo, Integer.parseInt(demographicNo));
        }
        return PATIENT_PAGE;
    }

    private String changeTicked(List<Long> ticked, String status, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        prepareMailbox(request, user, model);
        if (ticked != null) {
            int unchanged = messages.setStatusOfMessages(user, ticked, status);
            if (unchanged > 0) {
                model.addAttribute("updateFailureCount", unchanged);
            }
        }
        return MAILBOX_PAGE;
    }

    /**
     * Makes the list that the page shows, before anything is changed. The request is read as the page reads it, which
     * takes the first of several values of one name.
     */
    private void prepareMailbox(HttpServletRequest request, LoggedInInfo user, Model model) {
        sessionBeans.resolve(request.getSession(), user);
        MsgDisplayMessagesBean list = new MsgDisplayMessagesBean();
        list.setProviderNo(user.getLoggedInProviderNo());
        if (request.getParameter("btnClearSearch") == null) {
            list.setFilter(request.getParameter("searchString"));
        }
        model.addAttribute("DisplayMessagesBeanId", list);
    }

    /** The patient who is checked here is the one whose messages the page lists. */
    private static void requireListedChart(HttpServletRequest request, LoggedInInfo user) {
        if (PATIENT_BOX.equals(request.getParameter("boxType"))) {
            requireChart(user, request.getParameter("demographic_no"));
        }
    }

    /** The page lists the messages of a patient only for roles that may read patients. */
    private void requireRightToListPatient(HttpServletRequest request, LoggedInInfo user) {
        if (PATIENT_BOX.equals(request.getParameter("boxType"))
                && !rights.hasPrivilege(user, "_demographic", SecurityInfoManager.READ, null)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static void requireOwnMessage(LoggedInInfo user, Integer messageNo) {
        if (messageNo == null || MsgAttachmentAccess.find(user, messageNo) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    private static void requireChart(LoggedInInfo user, String demographicNo) {
        if (demographicNo == null || !PATIENT_NUMBER.matcher(demographicNo).matches()
                || !MsgAttachmentAccess.canReadChart(user, demographicNo)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
