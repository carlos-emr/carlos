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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.commn.model.MsgDemoMap;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.MessagingManager;
import io.github.carlos_emr.carlos.managers.MessengerDemographicManager;
import io.github.carlos_emr.carlos.messenger.data.MsgDisplayMessage;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * One message: reading it, answering it, passing it on, linking it to a patient. The sender and the recipients may open
 * it. Somebody who may read the chart of a linked patient sees it as part of that chart: with this patient only, and
 * it does not count as read.
 */
@Controller
public class MessageController {

    private static final String COMPOSE_PAGE = "messenger/CreateMessage";
    private static final String VIEW_ADDRESS = "/messenger/ViewMessage";

    private final MessagingManager messages;
    private final MessengerDemographicManager patientLinks;
    private final DemographicManager patients;
    private final MsgSessionBeanResolver sessionBeans;
    private final MsgAttachmentAccess attachmentAccess;

    public MessageController(MessagingManager messages, MessengerDemographicManager patientLinks,
            DemographicManager patients, MsgSessionBeanResolver sessionBeans, MsgAttachmentAccess attachmentAccess) {
        this.messages = messages;
        this.patientLinks = patientLinks;
        this.patients = patients;
        this.sessionBeans = sessionBeans;
        this.attachmentAccess = attachmentAccess;
    }

    @GetMapping(value = VIEW_ADDRESS, params = "!linkMsgDemo")
    @RequiresPrivilege("_msg")
    public String show(@ModelAttribute MessageViewForm form, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        if (form.messageID() == null || form.messageID() <= 0) {
            return "redirect:/messenger/DisplayMessages";
        }
        if (attachmentAccess.find(user, form.messageID()) != null) {
            showOwn(form, user, model);
        } else {
            showInChart(form, user, model);
        }
        model.addAttribute("providerNo", user.getLoggedInProviderNo());
        sessionBeans.resolve(request.getSession(), user);
        return "messenger/ViewMessage";
    }

    private void showOwn(MessageViewForm form, LoggedInInfo user, Model model) {
        int messageId = form.messageID();
        describe(messages.getInboxMessage(user, messageId), messageId, model);
        model.addAttribute("from", form.isFromChart() ? "encounter" : "messenger");
        // The page offers "Write to Encounter" for this patient among the linked ones.
        if (form.listedPatient() > 0) {
            model.addAttribute("demographic_no", Integer.toString(form.listedPatient()));
        }
        model.addAttribute("attachedDemographics", patientLinks.getAttachedDemographicNameMap(user, messageId));
        if (!form.isFromSentBox()) {
            messages.setMessageRead(user, (long) messageId, user.getLoggedInProviderNo());
        }
    }

    private void showInChart(MessageViewForm form, LoggedInInfo user, Model model) {
        MessageTbl message = attachmentAccess.find(user, form.messageID(), form.chartPatient());
        if (message == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        int patientNo = ConversionUtils.fromIntString(form.chartPatient());
        Demographic patient = patients.getDemographic(user, patientNo);
        describe(MsgDisplayMessage.of(message), form.messageID(), model);
        model.addAttribute("from", "encounter");
        model.addAttribute("chartPatientNo", Integer.toString(patientNo));
        model.addAttribute("demographic_no", Integer.toString(patientNo));
        model.addAttribute("attachedDemographics",
                patient == null ? Map.of() : Map.of(patientNo, patient.getFormattedName()));
    }

    private static void describe(MsgDisplayMessage message, int messageId, Model model) {
        model.addAttribute("viewMessageId", Integer.toString(messageId));
        model.addAttribute("viewMessageMessage", message.getMessageBody());
        model.addAttribute("viewMessageSubject", message.getThesubject());
        model.addAttribute("viewMessageSentby", message.getSentby());
        model.addAttribute("viewMessageSentto", message.getSentto());
        model.addAttribute("viewMessageDate", message.getThedate());
        model.addAttribute("viewMessageTime", message.getThetime());
        model.addAttribute("viewMessageAttach", message.getAttach());
        model.addAttribute("viewMessagePDFAttach", message.getPdfAttach());
    }

    @PostMapping("/messenger/LinkMessageToDemographic")
    @RequiresPrivilege("_msg")
    public String linkToPatient(@RequestParam Integer messageID, @RequestParam("demographic_no") int demographicNo,
            LoggedInInfo user) {
        if (demographicNo <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        if (attachmentAccess.find(user, messageID) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        patientLinks.attachDemographicToMessage(user, messageID, demographicNo);
        return "redirect:" + LocalAddress.of(VIEW_ADDRESS)
                .with("messageID", messageID)
                .with("demographic_no", demographicNo);
    }

    /**
     * Opens the chart of a patient with this message, to be taken over into a note.
     *
     * @param encounterType the kind of note, if one was chosen
     */
    @GetOrPostMapping("/messenger/WriteToEncounter")
    @RequiresPrivilege("_msg")
    public String writeToChart(@RequestParam(name = "demographic_no", defaultValue = "") String demographicNo,
            @RequestParam(defaultValue = "") String msgId, @RequestParam(name = "encType", required = false) String encounterType,
            HttpServletRequest request, LoggedInInfo user) {
        LogAction.addLogSynchronous(user, "MsgWriteToEncounter2Action", "demographicNo=" + demographicNo);
        HttpSession session = request.getSession();
        LocalDate today = LocalDate.now();
        LocalAddress chart = LocalAddress.of("/encounter/IncomingEncounter")
                .with("providerNo", user.getLoggedInProviderNo())
                .with("appointmentNo", null)
                .with("demographicNo", demographicNo)
                .with("curProviderNo", user.getLoggedInProviderNo())
                .with("reason", "messenger")
                .with("userName", Objects.toString(session.getAttribute("userfirstname"), "") + " "
                        + Objects.toString(session.getAttribute("userlastname"), ""))
                .with("curDate", today.getYear() + "-" + today.getMonthValue() + "-" + today.getDayOfMonth())
                .with("appointmentDate", null)
                .with("startTime", null)
                .with("status", null)
                .with("msgId", msgId);
        return "redirect:" + (encounterType == null ? chart : chart.with("encType", encounterType));
    }

    @GetOrPostMapping("/messenger/ReplyToSender")
    @RequiresPrivilege("_msg")
    public String replyToSender(@ModelAttribute MessageAnswerForm form, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        MessageTbl message = prepareAnswer(form, request, user, model);
        model.addAttribute("replyList", messages.getReplyToSender(user, message));
        return reply(message, model);
    }

    @GetOrPostMapping("/messenger/ReplyToAll")
    @RequiresPrivilege("_msg")
    public String replyToAll(@ModelAttribute MessageAnswerForm form, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        MessageTbl message = prepareAnswer(form, request, user, model);
        model.addAttribute("replyList", messages.getAllMessageReplyRecipients(user, message));
        return reply(message, model);
    }

    @GetOrPostMapping("/messenger/ForwardMessage")
    @RequiresPrivilege("_msg")
    public String forward(@ModelAttribute MessageAnswerForm form, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        MessageTbl message = prepareAnswer(form, request, user, model);
        model.addAttribute("ReText", "\n\n\n" + quote(message));
        model.addAttribute("ReSubject", MessageTbl.fitSubject("Fwd:" + message.getSubject()));
        return COMPOSE_PAGE;
    }

    /** The message that is answered or passed on, with what the compose page takes over from it in every case. */
    private MessageTbl prepareAnswer(MessageAnswerForm form, HttpServletRequest request, LoggedInInfo user,
            Model model) {
        int messageId = form.messageNo() == null ? 0 : form.messageNo();
        MessageTbl message = attachmentAccess.find(user, messageId);
        String patientNo = form.demographic_no();
        if (message == null) {
            message = attachmentAccess.find(user, messageId, form.chartPatientNo());
            if (message == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            }
            patientNo = Integer.toString(ConversionUtils.fromIntString(form.chartPatientNo()));
            model.addAttribute("chartPatientNo", patientNo);
        } else {
            List<MsgDemoMap> linked = patientLinks.getAttachedDemographicList(user, messageId);
            if (!linked.isEmpty()) {
                patientNo = Objects.toString(linked.getFirst().getDemographic_no(), null);
            }
        }
        model.addAttribute("demographic_no", patientNo);
        model.addAttribute("archiveMessageId", messageId);
        // A compose window has attachments of its own. They start with those saved for this message; a window that is
        // loaded again keeps what it has.
        model.addAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE, MsgAttachmentStaging.isKey(form.attachmentKey())
                ? form.attachmentKey() : MsgAttachmentStaging.composeKey(request.getSession(), messageId));
        sessionBeans.resolve(request.getSession(), user);
        return message;
    }

    /** The subject can fill its column already, so it is cut here, where the user sees it, and not refused when sent. */
    private static String reply(MessageTbl message, Model model) {
        String heading = String.format("\n\n\n>On %1$td-%1$tm-%1$tY, at %2$s, %3$s wrote: \n",
                message.getDate(), message.getTime(), message.getSentBy());
        String subject = message.getSubject();
        model.addAttribute("ReText", heading + quote(message));
        model.addAttribute("ReSubject", MessageTbl.fitSubject(subject.startsWith("Re:") ? subject : "Re:" + subject));
        return COMPOSE_PAGE;
    }

    /** A line that ends with a carriage return keeps it, before the mark of the next line. */
    private static String quote(MessageTbl message) {
        return ">" + message.getMessage().replace("\n", "\n>");
    }

    /** A message by its place in the list of the patient's messages, which starts with 0. */
    @GetMapping("/messenger/ViewMessageByPosition")
    @RequiresPrivilege("_msg")
    public String showByPosition(@RequestParam(name = "demographic_no", required = false) String demographicNo,
            @RequestParam(defaultValue = "date") String orderBy, @RequestParam(defaultValue = "0") int messagePosition,
            LoggedInInfo user) {
        Integer messageId = attachmentAccess.canReadChart(user, demographicNo)
                ? new MsgDisplayMessagesBean().findInDemographicInbox(orderBy, demographicNo, Math.max(0, messagePosition))
                : null;
        if (messageId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "redirect:" + LocalAddress.of(VIEW_ADDRESS)
                .with("messageID", messageId)
                .with("from", "encounter")
                .with("demographic_no", demographicNo);
    }
}
