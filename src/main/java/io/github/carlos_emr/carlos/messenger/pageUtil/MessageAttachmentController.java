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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.commons.codec.binary.Base64;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.MessageTbl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.Doc2PDF;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;

/**
 * What came with a message: items of a chart as text, and PDFs. Each request names the message, and only somebody who
 * may open this message sees what is attached to it ({@link MsgAttachmentAccess}); for everybody else it does not
 * exist. The session is not asked: with two windows open it could hold what belongs to another patient.
 */
@Controller
public class MessageAttachmentController {

    private final MsgAttachmentAccess attachmentAccess;

    public MessageAttachmentController(MsgAttachmentAccess attachmentAccess) {
        this.attachmentAccess = attachmentAccess;
    }

    @GetOrPostMapping("/messenger/ViewAttach")
    @RequiresPrivilege("_msg")
    public String showChartItems(@RequestParam(defaultValue = "0") int attachId,
            @RequestParam(required = false) String chartPatientNo,
            @RequestParam(name = MsgAttachmentStaging.KEY_PARAMETER, required = false) String forwardKey,
            LoggedInInfo user, Model model) {
        String attachment = find(user, attachId, chartPatientNo).getAttachment();
        if (attachment == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        model.addAttribute("Attachment", attachment);
        model.addAttribute("attId", Integer.toString(attachId));
        // "Save Attachments" stages the ticked items under the key of the message view that opened this window, for
        // the compose page that the view opens.
        if (MsgAttachmentStaging.isKey(forwardKey)) {
            model.addAttribute(MsgAttachmentStaging.KEY_ATTRIBUTE, forwardKey);
        }
        return "messenger/ViewAttachment";
    }

    /**
     * Saves the ticked items for the answers to the message whose window shows them, and goes on to the search for the
     * patient. Each compose window that is opened from this message starts with a copy of them.
     *
     * @param forwardKey see {@link MsgAttachmentStaging#forwardKey}
     */
    @PostMapping("/messenger/AdjustAttachments")
    @RequiresPrivilege(value = "_msg", level = SecurityInfoManager.WRITE)
    public String saveChartItems(@RequestParam(name = MsgAttachmentStaging.KEY_PARAMETER, required = false) String forwardKey,
            HttpServletRequest request) {
        if (!MsgAttachmentStaging.isKey(forwardKey)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No message view to forward from");
        }
        MsgAttachmentStaging.stageItems(request.getSession(), forwardKey, ChartItemSelection.of(request).toXml());
        return "redirect:/demographic/DemographicLinkMsg";
    }

    @GetOrPostMapping("/messenger/ViewPDFAttach")
    @RequiresPrivilege("_msg")
    public String showPdfList(@RequestParam(defaultValue = "0") int attachId,
            @RequestParam(required = false) String chartPatientNo, LoggedInInfo user, Model model) {
        model.addAttribute("PDFAttachment", pdfList(find(user, attachId, chartPatientNo)));
        model.addAttribute("attId", Integer.toString(attachId));
        return "messenger/ViewPDFAttachment";
    }

    /** The window in which documents of a chart are chosen as PDFs for a message. It shows the list in a frame. */
    @GetMapping("/messenger/attachmentFrameset")
    @RequiresPrivilege("_msg")
    public String showChooser() {
        return "messenger/attachmentFrameset";
    }

    @GetOrPostMapping("/messenger/PreviewPDF")
    @RequiresPrivilege("_msg")
    public String showChoices() {
        return "messenger/generatePreviewPDF";
    }

    /**
     * Sends one PDF of a message.
     *
     * @param fileId its place in the list, which starts with 0
     */
    @GetOrPostMapping("/messenger/ViewPDFFile")
    @RequiresPrivilege("_msg")
    public void sendPdf(@RequestParam("file_id") int fileId, @RequestParam(name = "attId", defaultValue = "0") int messageId,
            @RequestParam(required = false) String chartPatientNo, HttpServletRequest request,
            HttpServletResponse response, LoggedInInfo user) throws IOException {
        List<?> contents = contents(pdfList(find(user, messageId, chartPatientNo)));
        if (fileId < 0 || fileId >= contents.size()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        byte[] pdf = Base64.decodeBase64((String) contents.get(fileId));
        if (!isPdf(pdf)) {
            // A chart item that could not be printed is stored without a document (MsgAttachPDFController).
            RefusalNotice.send(request, response, HttpServletResponse.SC_UNPROCESSABLE_CONTENT,
                    "error.refusal.messageAttachmentNotPdf", "The stored attachment is not a PDF");
            return;
        }
        Doc2PDF.PrintPDFFromBytes(response, pdf);
    }

    private MessageTbl find(LoggedInInfo user, int messageId, String chartPatientNo) {
        MessageTbl message = attachmentAccess.find(user, messageId, chartPatientNo);
        if (message == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return message;
    }

    private static String pdfList(MessageTbl message) {
        if (message.getPdfAttachment() == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return new String(message.getPdfAttachment(), StandardCharsets.UTF_8);
    }

    /** The documents of the list in their order, in Base64. */
    private static List<?> contents(String pdfList) {
        try {
            return Doc2PDF.getXMLTagValue(pdfList, "CONTENT");
        } catch (Exception unreadable) {
            MiscUtils.getLogger().error("The PDFs of a message could not be read: {}", LogSafe.exceptionTrace(unreadable));
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
    }

    /** Whether the bytes hold a PDF header where PDF readers look for one: in the first 1024 bytes. */
    private static boolean isPdf(byte[] bytes) {
        return new String(bytes, 0, Math.min(bytes.length, 1024), StandardCharsets.ISO_8859_1).contains("%PDF-");
    }
}
