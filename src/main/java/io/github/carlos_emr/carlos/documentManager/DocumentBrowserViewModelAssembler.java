/**
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from documentBrowser.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;
import java.util.ResourceBundle;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.QueueDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModel.DocTypeOption;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModel.DocumentRow;
import io.github.carlos_emr.carlos.documentManager.DocumentBrowserViewModel.QueueOption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the immutable {@link DocumentBrowserViewModel} for {@code documentManager/documentBrowser.jsp}.
 * Callers must enforce role and owner access checks before invoking {@link #assemble}.
 *
 * @since 2026-12-31
 */
@Service
public class DocumentBrowserViewModelAssembler {

    /** Stable scope token for private documents. */
    public static final String SCOPE_PRIVATE = "private";
    /** Stable scope token for public documents. */
    public static final String SCOPE_PUBLIC = "public";
    private static final int DEFAULT_QUEUE_ID = 1;

    private final QueueDao queueDao;

    /**
     * Creates a new assembler.
     *
     * @param queueDao QueueDao providing available refile queues
     */
    public DocumentBrowserViewModelAssembler(QueueDao queueDao) {
        this.queueDao = queueDao;
    }

    /**
     * Input parameters gathered from the request and forward attributes.
     *
     * @param demographicId patient identifier parameter
     * @param categoryKey   scope token or legacy heading
     * @param errorMessage  optional refile failure message
     * @param viewStatus    document status filter ({@code active}, {@code deleted}, {@code all})
     * @param view          document type filter
     * @param module        module name ({@code demographic}, {@code provider}, {@code providers})
     * @param moduleId      owner identifier within {@code module}
     * @param winWidth      requested popup width
     * @param winHeight     requested popup height
     * @param sortOrder     requested sort order ({@code Content}, {@code Observation}, {@code Update})
     */
    public record Criteria(
            String demographicId,
            String categoryKey,
            String errorMessage,
            String viewStatus,
            String view,
            String module,
            String moduleId,
            String winWidth,
            String winHeight,
            String sortOrder) {
    }

    /**
     * Resolves a {@code categorykey} token or legacy localized heading to {@code private}, {@code public},
     * or {@code null} when unsupported.
     *
     * @param categoryKey        String raw category key parameter
     * @param legacyPrivateLabel String localized private documents heading from {@code oscarResources}
     * @param legacyPublicLabel  String localized public documents heading from {@code oscarResources}
     * @return String {@code "private"}, {@code "public"}, or {@code null}
     */
    public static String resolveCategoryScope(String categoryKey, String legacyPrivateLabel, String legacyPublicLabel) {
        if (categoryKey == null || categoryKey.isEmpty()) {
            return null;
        }
        if (SCOPE_PRIVATE.equals(categoryKey) || categoryKey.contains("Private")
                || (legacyPrivateLabel != null && !legacyPrivateLabel.isEmpty()
                        && categoryKey.endsWith(legacyPrivateLabel))) {
            return SCOPE_PRIVATE;
        }
        if (SCOPE_PUBLIC.equals(categoryKey) || categoryKey.contains("Public")
                || (legacyPublicLabel != null && !legacyPublicLabel.isEmpty()
                        && categoryKey.endsWith(legacyPublicLabel))) {
            return SCOPE_PUBLIC;
        }
        return null;
    }

    /**
     * Resolves {@code categoryScope} using the localized labels from the given bundle.
     *
     * @param categoryKey String raw category key parameter
     * @param bundle      ResourceBundle for the current request locale
     * @return String {@code "private"}, {@code "public"}, or {@code null}
     */
    public static String resolveCategoryScope(String categoryKey, ResourceBundle bundle) {
        String privateLabel = bundle == null ? "" : bundle.getString("dms.documentReport.msgPrivateDocuments");
        String publicLabel = bundle == null ? "" : bundle.getString("dms.documentReport.msgPublicDocuments");
        return resolveCategoryScope(categoryKey, privateLabel, publicLabel);
    }

    /**
     * Builds the view model for one document browser render.
     *
     * @param user          LoggedInInfo current signed-in user
     * @param criteria      Criteria normalized request parameters
     * @param categoryScope String pre-resolved scope ({@code private}, {@code public}, or {@code null})
     * @return DocumentBrowserViewModel immutable model for the JSP
     */
    public DocumentBrowserViewModel assemble(LoggedInInfo user, Criteria criteria, String categoryScope) {
        String rawCategoryKey = criteria.categoryKey() == null ? "" : criteria.categoryKey();
        String categoryKey = categoryScope != null ? categoryScope : rawCategoryKey;
        String errorMessage = criteria.errorMessage() == null ? "" : criteria.errorMessage();
        String viewStatus = criteria.viewStatus() == null || criteria.viewStatus().isEmpty()
                ? "active" : criteria.viewStatus();
        String decodedView = decodeView(criteria.view());
        String module = criteria.module() == null ? "" : criteria.module();
        String moduleId = criteria.moduleId() == null ? "" : criteria.moduleId();
        String winWidth = integerDigitsOrEmpty(criteria.winWidth());
        String winHeight = integerDigitsOrEmpty(criteria.winHeight());

        String demographicId = criteria.demographicId();
        if (!moduleId.isEmpty() && (demographicId == null || demographicId.equalsIgnoreCase("null"))) {
            demographicId = moduleId;
        }
        if (demographicId == null) {
            demographicId = "";
        }

        String sortOrder;
        EDocUtil.EDocSort sort;
        if ("Observation".equals(criteria.sortOrder())) {
            sort = EDocUtil.EDocSort.OBSERVATIONDATE;
            sortOrder = "Observation";
        } else if ("Update".equals(criteria.sortOrder())) {
            sort = EDocUtil.EDocSort.DATE;
            sortOrder = "Update";
        } else {
            sort = EDocUtil.EDocSort.CONTENTDATE;
            sortOrder = "Content";
        }

        List<DocTypeOption> docTypes = loadDocTypes(module);
        List<DocumentRow> docRows = loadDocuments(user, module, moduleId, decodedView, categoryScope, sort, viewStatus,
                sortOrder);
        List<QueueOption> queues = loadQueues();
        boolean demographicModule = "demographic".equalsIgnoreCase(module);
        String nameAge = demographicModule ? loadNameAge(user, moduleId) : "";

        return new DocumentBrowserViewModel(
                demographicId,
                categoryKey,
                categoryScope,
                errorMessage,
                queues,
                DEFAULT_QUEUE_ID,
                viewStatus,
                decodedView,
                module,
                moduleId,
                nameAge,
                winWidth,
                winHeight,
                sortOrder,
                docTypes,
                docRows,
                categoryScope == null,
                demographicModule,
                "active".equalsIgnoreCase(viewStatus),
                "deleted".equalsIgnoreCase(viewStatus),
                "Content".equals(sortOrder));
    }

    private List<DocTypeOption> loadDocTypes(String module) {
        if (module.isEmpty()) {
            return List.of();
        }
        List<String> rawTypes = EDocUtil.getDoctypes(module);
        if (rawTypes == null) {
            return List.of();
        }
        List<DocTypeOption> options = new ArrayList<>(rawTypes.size());
        for (String docType : rawTypes) {
            if (docType != null) {
                options.add(new DocTypeOption(docType, URLEncoder.encode(docType, StandardCharsets.UTF_8)));
            }
        }
        return options;
    }

    private List<DocumentRow> loadDocuments(LoggedInInfo user, String module, String moduleId, String view,
            String categoryScope, EDocUtil.EDocSort sort, String viewStatus, String sortOrder) {
        if (categoryScope == null || module.isEmpty() || !isPositiveInteger(moduleId)) {
            return List.of();
        }
        String visibility = SCOPE_PRIVATE.equals(categoryScope) ? EDocUtil.PRIVATE : EDocUtil.PUBLIC;
        ArrayList<EDoc> docs = EDocUtil.listDocs(user, module, moduleId.trim(), view, visibility, sort, viewStatus);
        if (docs == null) {
            return List.of();
        }
        List<DocumentRow> rows = new ArrayList<>(docs.size());
        boolean contentSort = "Content".equals(sortOrder);
        for (EDoc doc : docs) {
            String dateDisplay = contentSort ? doc.getContentDateTimeDisplay("yyyy-MM-dd") : doc.getDateTimeStamp();
            rows.add(new DocumentRow(
                    doc.getDocId() + "-" + doc.getContentType(),
                    dateDisplay,
                    doc.getObservationDate(),
                    doc.getType(),
                    doc.getDescription()));
        }
        return rows;
    }

    private List<QueueOption> loadQueues() {
        List<Hashtable> rawQueues = queueDao.getQueues();
        if (rawQueues == null) {
            return List.of();
        }
        List<QueueOption> options = new ArrayList<>(rawQueues.size());
        for (Hashtable<?, ?> entry : rawQueues) {
            Object id = entry.get("id");
            if (id instanceof Integer queueId) {
                Object name = entry.get("queue");
                options.add(new QueueOption(queueId, name == null ? "" : String.valueOf(name)));
            }
        }
        return options;
    }

    private static String loadNameAge(LoggedInInfo user, String moduleId) {
        if (!isPositiveInteger(moduleId)) {
            return "";
        }
        String label = DemographicNameAgeString.getInstance().getNameAgeString(user, Integer.valueOf(moduleId.trim()));
        return label == null ? "" : label;
    }

    private static String decodeView(String rawView) {
        String view = rawView == null || rawView.isEmpty() ? "all" : rawView;
        try {
            return URLDecoder.decode(view, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException invalidEncoding) {
            return view;
        }
    }

    private static String integerDigitsOrEmpty(String value) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        try {
            return String.valueOf(Integer.parseInt(value));
        } catch (NumberFormatException invalid) {
            return "";
        }
    }

    private static boolean isPositiveInteger(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        if (!trimmed.matches("[0-9]{1,10}")) {
            return false;
        }
        long parsed = Long.parseLong(trimmed);
        return parsed > 0 && parsed <= Integer.MAX_VALUE;
    }
}
