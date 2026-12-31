/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oceanEReferal.pageUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.io.IOException;

/**
 * Takes the attachments of a consultation request that Ocean manages. Scripts call it, and they show the text of a
 * refusal to the user; other refusals are a status without content.
 *
 * @since 2026-12-19
 */
@Controller
@RequiresPrivilege(value = "_con", level = SecurityInfoManager.WRITE)
public class OceanEReferralAttachmentController {
    private static final Logger LOGGER = MiscUtils.getLogger();

    /** What a new referral does about batches that Ocean has not fetched: answer 409 for them, or remove them. */
    private static final String WAITING_ASK = "ask";
    private static final String WAITING_REMOVE = "remove";

    /** Why Ocean cannot take the kind of attachment; the consultation form shows the same text. */
    private static final String KIND_REFUSED =
            "encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsFailed";

    /** Why a selected record cannot be used: not this patient's, not readable, or an ambiguous lab number. */
    private static final String RECORD_REFUSED =
            "encounter.oscarConsultationRequest.ConsultationFormRequest.msgOceanAttachmentsRefused";

    private final SecurityInfoManager securityInfoManager;
    private final AttachmentOwnershipService attachmentOwnershipService;
    private final OceanEReferralAttachmentService attachments;

    public OceanEReferralAttachmentController(SecurityInfoManager securityInfoManager,
            AttachmentOwnershipService attachmentOwnershipService, OceanEReferralAttachmentService attachments) {
        this.securityInfoManager = securityInfoManager;
        this.attachmentOwnershipService = attachmentOwnershipService;
        this.attachments = attachments;
    }

    /**
     * Queues the attachments of a new referral, which Ocean fetches when it opens.
     *
     * <p>Ocean names only the patient when it fetches them, so a batch of a referral that was never finished would go
     * along with this one. Only the user knows which it is; {@code waitingBatches} is the answer.</p>
     */
    @PostMapping("/encounter/eReferAttach")
    public void attach(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String documents, @RequestParam(required = false) String waitingBatches,
            LoggedInInfo user, PageMessages messages, HttpServletResponse response) throws IOException {
        if (StringUtils.isAnyBlank(demographicNo, documents)) {
            return;
        }
        Integer patient = OceanAttachmentSelection.number(demographicNo);
        OceanAttachmentSelection selection = OceanAttachmentSelection.read(documents);
        if (patient == null || selection == null) {
            answer(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        requirePatient(user, patient);

        if (selection.namesLabOfAnotherSource()) {
            refuse(response, messages.text(KIND_REFUSED));
        } else if (WAITING_ASK.equals(waitingBatches) && attachments.isBatchWaiting(patient)) {
            answer(response, HttpServletResponse.SC_CONFLICT);
        } else if (!selection.isEmpty()
                && !attachmentOwnershipService.allBelongToDemographic(selection.numbersByType(), patient)) {
            answer(response, HttpServletResponse.SC_FORBIDDEN);
        } else {
            Integer batch = attachments.queue(user, patient, selection, WAITING_REMOVE.equals(waitingBatches));
            if (!selection.isEmpty()) {
                write(response, batch == null ? "" : batch.toString());
            }
        }
    }

    /** Replaces the attachments of a referral that is stored and that Ocean knows already. */
    @PostMapping("/encounter/eReferEdit")
    public void edit(@RequestParam(required = false) String demographicNo,
            @RequestParam(required = false) String requestId, @RequestParam(required = false) String documents,
            LoggedInInfo user, PageMessages messages, HttpServletResponse response) throws IOException {
        if (StringUtils.isAnyBlank(demographicNo, requestId, documents)) {
            return;
        }
        Integer patient = OceanAttachmentSelection.number(demographicNo);
        Integer referral = OceanAttachmentSelection.number(requestId);
        OceanAttachmentSelection selection = OceanAttachmentSelection.read(documents);
        if (patient == null || referral == null || selection == null) {
            answer(response, HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        requirePatient(user, patient);

        if (selection.namesLabOfAnotherSource()) {
            refuse(response, messages.text(KIND_REFUSED));
            return;
        }
        if (!attachmentOwnershipService.consultationRequestBelongsToDemographic(referral, patient)) {
            answer(response, HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        try {
            attachments.replace(user, referral, patient, selection);
        } catch (DocumentAttachmentManager.OceanLabSourceException _) {
            refuse(response, messages.text(KIND_REFUSED));
        } catch (SecurityException | IllegalArgumentException refusal) {
            LOGGER.warn("Refused a change of an Ocean referral's attachments: {}", LogSafe.exceptionTrace(refusal));
            refuse(response, messages.text(RECORD_REFUSED));
        }
    }

    private void requirePatient(LoggedInInfo user, Integer patient) {
        if (!securityInfoManager.hasPrivilege(user, "_con", SecurityInfoManager.WRITE, patient)) {
            throw new SecurityException("missing required sec object (_con)");
        }
        if (!securityInfoManager.isAllowedAccessToPatientRecord(user, patient)) {
            throw new SecurityException("missing required patient record access");
        }
    }

    private static void answer(HttpServletResponse response, int status) {
        response.setStatus(status);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(0);
    }

    /** Turns the whole selection down with a text for the user. */
    private static void refuse(HttpServletResponse response, String text) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        write(response, text);
    }

    // FindSecBugs XSS_SERVLET: text/plain with nosniff; the text is a number or one of the application's own messages.
    @SuppressFBWarnings(value = "XSS_SERVLET",
            justification = "text/plain with nosniff; the text is a number or one of the application's own messages")
    private static void write(HttpServletResponse response, String text) throws IOException {
        response.setContentType("text/plain; charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.getWriter().write(text);
    }
}
