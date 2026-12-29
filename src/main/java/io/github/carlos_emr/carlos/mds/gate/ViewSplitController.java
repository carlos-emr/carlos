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
package io.github.carlos_emr.carlos.mds.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate and MVC ViewModel builder for {@code oscarMDS/Split.jsp}.
 * Enforces {@code _lab r} and stored-document read authorization before reading
 * metadata or computing the optimistic revision hash, exposing an immutable
 * {@link SplitViewerViewModel} so {@code Split.jsp} renders without raw scriptlets.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewSplitController extends PageSupport {

    /** Request attribute key carrying {@link SplitViewerViewModel}. */
    public static final String VIEW_MODEL_ATTRIBUTE = "splitViewModel";

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient DocumentDao documentDao;

    /**
     * Constructs the view action with Spring-managed collaborators.
     *
     * @param securityInfoManager security privilege evaluator
     * @param documentDao document repository
     */
    @Autowired
    public ViewSplitController(SecurityInfoManager securityInfoManager, DocumentDao documentDao) {
        this.securityInfoManager = securityInfoManager;
        this.documentDao = documentDao;
    }

    /**
     * Public no-argument fallback constructor resolving collaborators lazily via {@link SpringUtils}.
     */
    public ViewSplitController() {
        this(null, null);
    }

    @RequestMapping(path = "/oscarMDS/ViewSplit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/Split.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = resolveSecurityInfoManager();

        if (!security.hasPrivilege(loggedInInfo, "_lab", "r", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        HttpServletResponse response = CurrentRequest.getResponse();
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
            IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(security, loggedInInfo, documentNo);
        } catch (SecurityException e) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            throw e;
        }

        Document document = resolveDocumentDao().find(documentNo);
        int pageCount = 0;
        String sourceRevision = "";
        if (document != null && document.getStatus() != 'D') {
            Integer storedPages = document.getNumberofpages();
            if (storedPages != null && storedPages > 0) {
                pageCount = storedPages;
            }
            if (document.getDocfilename() != null && !document.getDocfilename().isBlank()) {
                try {
                    sourceRevision = StoredDocumentRevision.forDocumentFile(document.getDocfilename());
                } catch (IOException | SecurityException ex) {
                    logger.warn("Unable to compute stored document source revision for split viewer");
                    sourceRevision = "";
                }
            }
        }

        String queueId = request.getParameter("queueID");
        String demoName = request.getParameter("demoName");
        SplitViewerViewModel viewModel = new SplitViewerViewModel(
                String.valueOf(documentNo),
                pageCount,
                sourceRevision,
                queueId == null ? "" : queueId,
                demoName == null ? "" : demoName);
        request.setAttribute(VIEW_MODEL_ATTRIBUTE, viewModel);
        return SUCCESS;
    }

    private SecurityInfoManager resolveSecurityInfoManager() {
        return securityInfoManager != null ? securityInfoManager : SpringUtils.getBean(SecurityInfoManager.class);
    }

    private DocumentDao resolveDocumentDao() {
        return documentDao != null ? documentDao : SpringUtils.getBean(DocumentDao.class);
    }
}
