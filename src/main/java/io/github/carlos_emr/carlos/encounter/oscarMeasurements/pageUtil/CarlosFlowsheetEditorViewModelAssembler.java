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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;

/**
 * Builds view models and client settings for the flowsheet editor JSP pages.
 *
 * @since 2027-01-02
 */
@Component
public class CarlosFlowsheetEditorViewModelAssembler {

    private static final String VIEW_BASE = "/encounter/oscarMeasurements/adminFlowsheet/";

    /**
     * Assembles the view model for {@code FlowsheetManager.jsp}.
     *
     * @param contextPath String servlet context path
     * @return CarlosFlowsheetEditorManagerViewModel manager page model
     */
    public CarlosFlowsheetEditorManagerViewModel assembleManager(String contextPath) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("listSystemUrl", ctx + "/admin/FlowsheetListSystem");
        settings.put("listUrl", ctx + "/admin/FlowsheetList");
        settings.put("addUrl", ctx + VIEW_BASE + "ViewFlowsheetAdd");
        settings.put("editorUrl", ctx + VIEW_BASE + "ViewFlowsheetEditor");
        settings.put("deleteUrl", ctx + "/admin/FlowsheetDelete");
        return new CarlosFlowsheetEditorManagerViewModel(Collections.unmodifiableMap(settings));
    }

    /**
     * Assembles the view model for {@code FlowsheetEditor.jsp}.
     *
     * @param contextPath String servlet context path
     * @param flowsheetId String flowsheet identifier from the request
     * @return CarlosFlowsheetEditorViewModel editor page model
     */
    public CarlosFlowsheetEditorViewModel assembleEditor(String contextPath, String flowsheetId) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("flowsheetId", safe(flowsheetId));
        settings.put("detailsUrl", localUrl(ctx, LocalAddress.of("/admin/FlowsheetDetails").with("id", flowsheetId)));
        settings.put("measurementTypesUrl", ctx + "/admin/FlowsheetMeasurementTypes");
        settings.put("preventionTypesUrl", ctx + "/admin/FlowsheetPreventionTypes");
        settings.put("addMeasurementUrl", ctx + "/admin/FlowsheetAddMeasurement");
        settings.put("addPreventionUrl", ctx + "/admin/FlowsheetAddPrevention");
        settings.put("removeItemUrl", ctx + "/admin/FlowsheetItemRemove");
        settings.put("itemEditorUrl", ctx + VIEW_BASE + "ViewFlowsheetItemEditor");
        settings.put("editIconUrl", ctx + "/images/edit.png");
        settings.put("upArrowUrl", ctx + "/images/icon_up_sort_arrow.png");
        settings.put("downArrowUrl", ctx + "/images/icon_down_sort_arrow.png");
        return new CarlosFlowsheetEditorViewModel(Collections.unmodifiableMap(settings));
    }

    /**
     * Assembles the view model for {@code FlowsheetItemEditor.jsp}.
     *
     * @param contextPath String servlet context path
     * @param flowsheetId String flowsheet identifier from the request
     * @param kind String item kind from the request
     * @param measurementType String item type identifier from the request
     * @return CarlosFlowsheetEditorItemViewModel item editor page model
     */
    public CarlosFlowsheetEditorItemViewModel assembleItemEditor(String contextPath,
                                                                 String flowsheetId,
                                                                 String kind,
                                                                 String measurementType) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("flowsheetId", safe(flowsheetId));
        settings.put("kind", safe(kind));
        settings.put("measurementType", safe(measurementType));
        settings.put("itemDetailsUrl", localUrl(ctx, itemAddress("/admin/FlowsheetItemDetails",
                flowsheetId, kind, measurementType)));
        settings.put("validationsUrl", ctx + "/admin/FlowsheetValidations");
        settings.put("warningsUrl", localUrl(ctx, itemAddress("/admin/FlowsheetItemWarnings",
                flowsheetId, kind, measurementType)));
        settings.put("targetsUrl", localUrl(ctx, itemAddress("/admin/FlowsheetItemTargets",
                flowsheetId, kind, measurementType)));
        settings.put("saveItemUrl", ctx + "/admin/FlowsheetItemSave");
        settings.put("flowsheetEditorUrl", localUrl(ctx, LocalAddress.of(VIEW_BASE + "ViewFlowsheetEditor")
                .with("id", flowsheetId)));
        settings.put("addWarningUrl", localUrl(ctx, itemAddress(VIEW_BASE + "ViewFlowsheetAddWarning",
                flowsheetId, kind, measurementType)));
        settings.put("addTargetUrl", localUrl(ctx, itemAddress(VIEW_BASE + "ViewFlowsheetAddTarget",
                flowsheetId, kind, measurementType)));
        settings.put("removeWarningUrl", ctx + "/admin/FlowsheetItemWarningRemove");
        settings.put("removeTargetUrl", ctx + "/admin/FlowsheetItemTargetRemove");
        return new CarlosFlowsheetEditorItemViewModel(
                safe(flowsheetId), safe(kind), safe(measurementType), Collections.unmodifiableMap(settings));
    }

    /**
     * Assembles the view model for {@code FlowsheetAdd.jsp}.
     *
     * @param contextPath String servlet context path
     * @param scope String optional preselected scope from the request
     * @return CarlosFlowsheetEditorAddViewModel add-flowsheet page model
     */
    public CarlosFlowsheetEditorAddViewModel assembleAdd(String contextPath, String scope) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("contextPath", ctx);
        settings.put("listSystemUrl", ctx + "/admin/FlowsheetListSystem");
        settings.put("saveUrl", ctx + "/admin/FlowsheetAdd");
        settings.put("managerUrl", ctx + VIEW_BASE + "ViewFlowsheetManager");
        settings.put("templateDetailsUrl", ctx + "/admin/FlowsheetTemplateDetails");
        return new CarlosFlowsheetEditorAddViewModel(
                FlowSheetUserCreated.SCOPE_CLINIC,
                FlowSheetUserCreated.SCOPE_PROVIDER,
                FlowSheetUserCreated.SCOPE_PATIENT,
                FlowSheetUserCreated.SCOPE_CLINIC.equals(scope),
                FlowSheetUserCreated.isProviderScope(scope),
                FlowSheetUserCreated.SCOPE_PATIENT.equals(scope),
                Collections.unmodifiableMap(settings));
    }

    /**
     * Assembles the view model for {@code FlowsheetAddTarget.jsp}.
     *
     * @param contextPath String servlet context path
     * @param flowsheetId String flowsheet identifier from the request
     * @param kind String item kind from the request
     * @param measurementType String item type identifier from the request
     * @return CarlosFlowsheetEditorAddTargetViewModel add-target page model
     */
    public CarlosFlowsheetEditorAddTargetViewModel assembleAddTarget(String contextPath,
                                                                     String flowsheetId,
                                                                     String kind,
                                                                     String measurementType) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("indicatorsUrl", localUrl(ctx, LocalAddress.of("/admin/FlowsheetIndicators")
                .with("flowsheetId", flowsheetId)));
        settings.put("saveTargetUrl", ctx + "/admin/FlowsheetItemTargetSave");
        settings.put("itemEditorUrl", localUrl(ctx, itemAddress(VIEW_BASE + "ViewFlowsheetItemEditor",
                flowsheetId, kind, measurementType)));
        return new CarlosFlowsheetEditorAddTargetViewModel(
                safe(flowsheetId), safe(kind), safe(measurementType), Collections.unmodifiableMap(settings));
    }

    /**
     * Assembles the view model for {@code FlowsheetAddWarning.jsp}.
     *
     * @param contextPath String servlet context path
     * @param flowsheetId String flowsheet identifier from the request
     * @param kind String item kind from the request
     * @param measurementType String item type identifier from the request
     * @return CarlosFlowsheetEditorAddWarningViewModel add-warning page model
     */
    public CarlosFlowsheetEditorAddWarningViewModel assembleAddWarning(String contextPath,
                                                                       String flowsheetId,
                                                                       String kind,
                                                                       String measurementType) {
        String ctx = safe(contextPath);
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("saveWarningUrl", ctx + "/admin/FlowsheetItemWarningSave");
        settings.put("itemEditorUrl", localUrl(ctx, itemAddress(VIEW_BASE + "ViewFlowsheetItemEditor",
                flowsheetId, kind, measurementType)));
        return new CarlosFlowsheetEditorAddWarningViewModel(
                safe(flowsheetId), safe(kind), safe(measurementType), Collections.unmodifiableMap(settings));
    }

    private static LocalAddress itemAddress(String path, String flowsheetId, String kind, String measurementType) {
        return LocalAddress.of(path)
                .with("flowsheetId", flowsheetId)
                .with("kind", kind)
                .with("measurementType", measurementType);
    }

    private static String localUrl(String contextPath, LocalAddress address) {
        return contextPath + address.toString();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
