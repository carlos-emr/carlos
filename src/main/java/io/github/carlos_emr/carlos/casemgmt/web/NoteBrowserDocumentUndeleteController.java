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
 * Restores a deleted note-browser document through the POST-only mutation action flow.
 *
 * <p>The shared {@link AbstractNoteBrowserDocumentMutationController} contract rejects
 * non-POST requests, requires an authenticated user with {@code _eChart w}, and
 * validates the document number and chart association, and requires the stored document's
 * patient, program and queue write permissions before this action calls {@link EDocUtil}.</p>
 *
 * @since 2026-06-01
 */
@PageController
public class NoteBrowserDocumentUndeleteController extends AbstractNoteBrowserDocumentMutationController<NoteBrowserDocumentUndeleteForm> {

    public NoteBrowserDocumentUndeleteController(SecurityInfoManager securityInfoManager,
            CtlDocumentDao ctlDocumentDao) {
        super(securityInfoManager, ctlDocumentDao);
    }

    @Override
    protected boolean hasMutationParameter(NoteBrowserDocumentUndeleteForm form) {
        return form.getUndelDocumentNo() != null && !form.getUndelDocumentNo().isEmpty();
    }

    @Override
    protected boolean hasValidMutationParameters(NoteBrowserDocumentUndeleteForm form) {
        return isPositiveInteger(form.getUndelDocumentNo());
    }

    @Override
    protected String invalidParameterMessage() {
        return "invalid undelDocumentNo";
    }

    @Override
    protected String selectedDocumentNo(NoteBrowserDocumentUndeleteForm form) { return form.getUndelDocumentNo(); }

    @Override
    protected void mutateDocument(NoteBrowserDocumentUndeleteForm form) throws DocumentMutationException {
        undeleteDocument(form.getUndelDocumentNo());
    }

    @Override
    protected boolean handlesMutationException() {
        return true;
    }

    @Override
    protected String logMessage(NoteBrowserDocumentUndeleteForm form) {
        return "noteBrowser undeleteDocument failed docNo=" + LogSafe.sanitize(form.getUndelDocumentNo());
    }

    protected void undeleteDocument(String docNo) throws DocumentMutationException {
        try {
            EDocUtil.undeleteDocument(docNo);
        } catch (Exception e) {
            throw new DocumentMutationException(e);
        }
    }

    @RequestMapping(path = "/casemgmt/NoteBrowserDocumentUndelete", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "methodNotAllowed", status = 405)
    public String noteBrowserDocumentUndelete(HttpServletRequest request, HttpServletResponse response, @ModelAttribute NoteBrowserDocumentUndeleteForm form)
            throws Exception {
        return execute(request, response, form);
    }
}
