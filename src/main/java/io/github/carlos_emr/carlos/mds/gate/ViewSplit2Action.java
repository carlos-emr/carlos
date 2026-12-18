/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.mds.gate;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * View gate for {@code oscarMDS/Split.jsp}. Enforces {@code _lab} read privilege and
 * per-patient stored-document read access, then populates an immutable
 * {@link SplitDocumentViewModel} so {@code Split.jsp} renders with zero raw scriptlets.
 *
 * @since 2026-04-13
 */
public final class ViewSplit2Action extends ActionSupport {

    public static final String VIEW_MODEL_ATTR = "splitViewModel";

    private static final long serialVersionUID = 1L;
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager =
            SpringUtils.getBean(SecurityInfoManager.class);
    private final transient DocumentDao documentDao =
            SpringUtils.getBean(DocumentDao.class);

    @Override
    public String execute() {
        HttpServletRequest request = ServletActionContext.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        HttpServletResponse response = ServletActionContext.getResponse();
        response.setHeader("Cache-Control", "no-store");
        int documentNo;
        try {
            documentNo = Integer.parseInt(request.getParameter("document"));
            if (documentNo <= 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        } catch (NumberFormatException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        try {
            IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(
                    securityInfoManager, loggedInInfo, documentNo);
        } catch (SecurityException e) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            throw e;
        }

        Document document = documentDao == null ? null : documentDao.find(documentNo);
        int pageCount = 0;
        String splitSourceRevision = "";
        if (document != null && document.getStatus() != 'D') {
            Integer pages = document.getNumberofpages();
            if (pages != null && pages > 0) {
                pageCount = pages;
            }
            String filename = document.getDocfilename();
            if (filename != null && !filename.isBlank()) {
                try {
                    splitSourceRevision = StoredDocumentRevision.forDocumentFile(filename);
                } catch (IOException | SecurityException ex) {
                    LOGGER.warn("Unable to compute stored document revision for split view ({})",
                            ex.getClass().getName());
                    splitSourceRevision = "";
                }
            }
        }

        SplitDocumentViewModel viewModel = new SplitDocumentViewModel(
                Integer.toString(documentNo),
                pageCount,
                splitSourceRevision,
                request.getParameter("queueID"),
                request.getParameter("demoName"));
        request.setAttribute(VIEW_MODEL_ATTR, viewModel);
        return SUCCESS;
    }
}
