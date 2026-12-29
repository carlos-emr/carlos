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
package io.github.carlos_emr.carlos.documentManager.actions;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploadService;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentUploaderViewModel;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Dedicated CARLOS MVC view action for {@code documentManager/ViewDocumentUploader},
 * enforcing {@code _edoc w} and assembling an immutable {@link DocumentUploaderViewModel}
 * so {@code documentUploader.jsp} renders without raw JSP scriptlets.
 *
 * @since 2026-12-19
 */
@PageController
public class ViewDocumentUploaderController extends PageSupport {

    /** Request attribute key exposing the immutable uploader ViewModel to JSPs. */
    public static final String VIEW_MODEL_ATTRIBUTE = "uploaderViewModel";

    private static final int DEFAULT_QUEUE_ID = 1;
    private static final String DEFAULT_INCOMING_FOLDER = "Mail";
    private static final String PREFERRED_QUEUE_ATTR = "preferredQueue";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ProviderDao providerDao;
    private final transient QueueDao queueDao;
    private final transient UserPropertyDAO userPropertyDao;

    /**
     * Constructs the view action with Spring-managed collaborators.
     *
     * @param securityInfoManager security privilege evaluator
     * @param providerDao active provider repository
     * @param queueDao intake queue repository
     * @param userPropertyDao user preference repository
     */
    @Autowired
    public ViewDocumentUploaderController(
            SecurityInfoManager securityInfoManager,
            ProviderDao providerDao,
            QueueDao queueDao,
            UserPropertyDAO userPropertyDao) {
        this.securityInfoManager = securityInfoManager;
        this.providerDao = providerDao;
        this.queueDao = queueDao;
        this.userPropertyDao = userPropertyDao;
    }

    /**
     * Public no-argument fallback constructor resolving collaborators lazily via {@link SpringUtils}.
     */
    public ViewDocumentUploaderController() {
        this(null, null, null, null);
    }

    @RequestMapping(path = "/documentManager/ViewDocumentUploader", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/documentManager/documentUploader.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        SecurityInfoManager security = resolveSecurityInfoManager();
        if (loggedInInfo == null || !security.hasPrivilege(loggedInInfo, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc w)");
        }

        List<DocumentUploaderViewModel.ProviderOption> providers = loadActiveProviders();
        List<DocumentUploaderViewModel.QueueOption> queues = loadQueues(security, loggedInInfo);
        int preferredQueueId = resolvePreferredQueueId(request.getSession(false));
        int selectedQueueId = queues.stream().anyMatch(queue -> queue.queueId() == preferredQueueId)
                ? preferredQueueId : DEFAULT_QUEUE_ID;

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        String uploadDestination = resolveSavedDestination(providerNo);
        String incomingFolder = resolveSavedIncomingFolder(providerNo);

        DocumentUploaderViewModel viewModel = new DocumentUploaderViewModel(
                providers,
                CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO,
                queues,
                selectedQueueId,
                uploadDestination,
                incomingFolder);
        request.setAttribute(VIEW_MODEL_ATTRIBUTE, viewModel);
        return SUCCESS;
    }

    private List<DocumentUploaderViewModel.ProviderOption> loadActiveProviders() {
        ProviderDao dao = resolveProviderDao();
        if (dao == null) {
            return List.of();
        }
        List<Provider> activeProviders = dao.getActiveProviders();
        if (activeProviders == null || activeProviders.isEmpty()) {
            return List.of();
        }
        List<DocumentUploaderViewModel.ProviderOption> options = new ArrayList<>(activeProviders.size());
        for (Provider provider : activeProviders) {
            if (provider == null || provider.getProviderNo() == null) {
                continue;
            }
            String displayName = formatProviderDisplayName(provider);
            options.add(new DocumentUploaderViewModel.ProviderOption(provider.getProviderNo(), displayName));
        }
        return options;
    }

    private String formatProviderDisplayName(Provider provider) {
        String formatted = provider.getFormattedName();
        if (formatted != null && !formatted.isBlank()) {
            return formatted;
        }
        String last = provider.getLastName() == null ? "" : provider.getLastName().trim();
        String first = provider.getFirstName() == null ? "" : provider.getFirstName().trim();
        if (!last.isEmpty() && !first.isEmpty()) {
            return last + ", " + first;
        }
        return !last.isEmpty() ? last : first;
    }

    /** The queues whose uploads the upload service accepts from this user; it refuses all others. */
    private List<DocumentUploaderViewModel.QueueOption> loadQueues(SecurityInfoManager security, LoggedInInfo info) {
        QueueDao dao = resolveQueueDao();
        if (dao == null) {
            return List.of();
        }
        Map<?, ?> rawQueues = dao.getHashMapOfQueues();
        if (rawQueues == null || rawQueues.isEmpty()) {
            return List.of();
        }
        List<DocumentUploaderViewModel.QueueOption> options = new ArrayList<>(rawQueues.size());
        for (Map.Entry<?, ?> entry : rawQueues.entrySet()) {
            Integer parsedId = parseQueueId(entry.getKey());
            if (parsedId == null
                    || !IncomingDocumentCapacityResponse.mayUseQueue(security, info, String.valueOf(parsedId))) {
                continue;
            }
            String queueName = entry.getValue() == null ? "" : String.valueOf(entry.getValue());
            options.add(new DocumentUploaderViewModel.QueueOption(parsedId, queueName));
        }
        options.sort(Comparator.comparingInt(DocumentUploaderViewModel.QueueOption::queueId));
        return options;
    }

    private Integer parseQueueId(Object key) {
        if (key instanceof Number number) {
            return number.intValue();
        }
        if (key == null) {
            return null;
        }
        try {
            return Integer.valueOf(String.valueOf(key).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private int resolvePreferredQueueId(HttpSession session) {
        if (session == null) {
            return DEFAULT_QUEUE_ID;
        }
        Object raw = session.getAttribute(PREFERRED_QUEUE_ATTR);
        if (raw == null) {
            return DEFAULT_QUEUE_ID;
        }
        try {
            return Integer.parseInt(String.valueOf(raw).trim());
        } catch (NumberFormatException ignored) {
            return DEFAULT_QUEUE_ID;
        }
    }

    private String resolveSavedDestination(String providerNo) {
        UserPropertyDAO dao = resolveUserPropertyDao();
        if (dao == null || providerNo == null || providerNo.isBlank()) {
            return UserProperty.PENDINGDOCS;
        }
        UserProperty prop = dao.getProp(providerNo, UserProperty.UPLOAD_DOCUMENT_DESTINATION);
        if (prop != null && UserProperty.INCOMINGDOCS.equals(prop.getValue())) {
            return UserProperty.INCOMINGDOCS;
        }
        return UserProperty.PENDINGDOCS;
    }

    private String resolveSavedIncomingFolder(String providerNo) {
        UserPropertyDAO dao = resolveUserPropertyDao();
        if (dao == null || providerNo == null || providerNo.isBlank()) {
            return DEFAULT_INCOMING_FOLDER;
        }
        UserProperty prop = dao.getProp(providerNo, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
        if (prop != null && prop.getValue() != null && DocumentUploadService.ALLOWED_INCOMING_FOLDERS.contains(prop.getValue())) {
            return prop.getValue();
        }
        return DEFAULT_INCOMING_FOLDER;
    }

    private SecurityInfoManager resolveSecurityInfoManager() {
        return securityInfoManager != null ? securityInfoManager : SpringUtils.getBean(SecurityInfoManager.class);
    }

    private ProviderDao resolveProviderDao() {
        return providerDao != null ? providerDao : SpringUtils.getBean(ProviderDao.class);
    }

    private QueueDao resolveQueueDao() {
        return queueDao != null ? queueDao : SpringUtils.getBean(QueueDao.class);
    }

    private UserPropertyDAO resolveUserPropertyDao() {
        return userPropertyDao != null ? userPropertyDao : SpringUtils.getBean(UserPropertyDAO.class);
    }
}
