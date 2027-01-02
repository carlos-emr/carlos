/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from DmsInboxManage2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.documentManager.ConfirmedTransaction.UnconfirmedException;
import io.github.carlos_emr.carlos.documentManager.DocumentQueueService;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.inbox.QueuedDocumentsLoader;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Pending Docs: the documents that lie in the queues of the inbox.
 *
 * @since 2026-12-31
 */
@Controller
public class QueuedDocumentsController {
    private static final Logger logger = MiscUtils.getLogger();

    private final QueuedDocumentsLoader documents;
    private final DocumentQueueService queues;

    public QueuedDocumentsController(QueuedDocumentsLoader documents, DocumentQueueService queues) {
        this.documents = documents;
        this.queues = queues;
    }

    /** @param searchProviderNo whose inbox the window was opened from; not there: the one of the user */
    @GetMapping(value = "/documentManager/InboxManageDocumentsInQueues", params = "!method")
    @RequiresPrivilege("_edoc")
    public String showDocuments(@RequestParam(required = false) String searchProviderNo, LoggedInInfo user,
            Model model) {
        String userNo = user != null && user.getLoggedInProviderNo() != null ? user.getLoggedInProviderNo() : "";
        String inboxOf = searchProviderNo == null ? userNo : searchProviderNo;
        if (!inboxOf.equals(userNo) && !"-1".equals(inboxOf)) {
            try {
                LogAction.addLog(user, LogConst.READ, LogConst.CON_PROVIDER_INBOX, inboxOf, null,
                        "Provider " + userNo + " accessed document queues for provider: " + inboxOf);
            } catch (Exception e) {
                logger.error("Failed to audit cross-provider inbox access: {}", LogSafe.exceptionTrace(e));
            }
        }
        model.addAttribute("page", documents.load(user));
        model.addAttribute("providerNo", userNo);
        model.addAttribute("searchProviderNo", inboxOf);
        return "oscarMDS/documentsInQueues";
    }

    /** Takes a document that has been dealt with out of every queue. */
    @PostMapping("/documentManager/InboxManageRemoveDocumentFromQueues")
    @RequiresSignIn("checks _edoc for the document and for its patients, and answers a refusal in the form the script reads")
    public void removeFromQueues(HttpServletRequest request, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        if (request.getParameter("method") != null) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, Answer.refused(null));
            return;
        }
        String[] selections = request.getParameterValues("docid");
        if (selections == null || selections.length != 1
                || !IncomingDocumentCapacityResponse.positiveId(selections[0])) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST, Answer.refused(null));
            return;
        }
        int documentNo = Integer.parseInt(selections[0]);
        try {
            queues.removeFromQueues(user, documentNo);
        } catch (UnconfirmedException failure) {
            logger.warn("Document queue completion was not confirmed: {}", LogSafe.exceptionTrace(failure));
            JsonResponseWriter.write(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, new Answer(false, true, false,
                    documentNo, "Queue completion outcome is unconfirmed; do not submit again"));
            return;
        } catch (RuntimeException failure) {
            logger.warn("A document was not taken out of its queues: {}", LogSafe.exceptionTrace(failure));
            JsonResponseWriter.write(response, failure instanceof SecurityException ? HttpServletResponse.SC_FORBIDDEN
                    : HttpServletResponse.SC_INTERNAL_SERVER_ERROR, Answer.refused(documentNo));
            return;
        }
        JsonResponseWriter.write(response, new Answer(true, true, false, documentNo, null));
    }

    /**
     * What the script reads.
     *
     * @param accepted whether the document may be out of its queues, although the change failed
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    private record Answer(boolean success, boolean accepted, boolean retryable, Integer document, String error) {
        static Answer refused(Integer documentNo) {
            return new Answer(false, false, false, documentNo, "Queue completion was refused");
        }
    }
}
