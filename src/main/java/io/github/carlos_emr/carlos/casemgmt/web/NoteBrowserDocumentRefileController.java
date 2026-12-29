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
 */
package io.github.carlos_emr.carlos.casemgmt.web;


import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;

import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Refiles a note-browser document to a validated destination queue.
 *
 * <p>The shared {@link AbstractNoteBrowserDocumentMutationController} contract rejects
 * non-POST requests, requires an authenticated user with {@code _eChart w}, and
 * validates both identities and the chart association, and requires the stored document's
 * write permissions and destination queue access before this action calls {@link EDocUtil}.
 * Refile failures are logged with safe values and returned to
 * the Struts result as a generic mutation error.</p>
 *
 * @since 2026-06-01
 */
@PageController
public class NoteBrowserDocumentRefileController extends AbstractNoteBrowserDocumentMutationController<NoteBrowserDocumentRefileForm> {

    public NoteBrowserDocumentRefileController(SecurityInfoManager securityInfoManager, CtlDocumentDao ctlDocumentDao) {
        super(securityInfoManager, ctlDocumentDao);
    }

    @Override
    protected boolean hasMutationParameter(NoteBrowserDocumentRefileForm form) {
        return form.getRefileDocumentNo() != null && !form.getRefileDocumentNo().isEmpty();
    }

    @Override
    protected boolean hasValidMutationParameters(NoteBrowserDocumentRefileForm form) {
        return isPositiveInteger(form.getRefileDocumentNo()) && isPositiveInteger(form.getQueueId());
    }

    @Override
    protected String invalidParameterMessage() {
        return "invalid refileDocumentNo or queueId";
    }

    @Override
    protected String selectedDocumentNo(NoteBrowserDocumentRefileForm form) { return form.getRefileDocumentNo(); }

    @Override
    protected String targetQueueId(NoteBrowserDocumentRefileForm form) { return form.getQueueId(); }

    @Override
    protected void mutateDocument(NoteBrowserDocumentRefileForm form) throws DocumentMutationException {
        refileDocument(form.getRefileDocumentNo(), form.getQueueId());
    }

    @Override
    protected boolean handlesMutationException() {
        return true;
    }

    @Override
    protected String logMessage(NoteBrowserDocumentRefileForm form) {
        return "noteBrowser refileDocument failed docNo=" + LogSafe.sanitize(form.getRefileDocumentNo())
                + " queueId=" + LogSafe.sanitize(form.getQueueId());
    }

    protected void refileDocument(String docNo, String queue) throws DocumentMutationException {
        try {
            EDocUtil.refileDocument(docNo, queue);
        } catch (Exception e) {
            throw new DocumentMutationException(e);
        }
    }

    @RequestMapping(path = "/casemgmt/NoteBrowserDocumentRefile", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "methodNotAllowed", status = 405)
    public String noteBrowserDocumentRefile(HttpServletRequest request, HttpServletResponse response, @ModelAttribute NoteBrowserDocumentRefileForm form) throws Exception {
        return execute(request, response, form);
    }
}
