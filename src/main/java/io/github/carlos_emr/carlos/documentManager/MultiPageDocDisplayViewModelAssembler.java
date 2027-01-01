/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from MultiPageDocDisplay.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderInboxItem;
import io.github.carlos_emr.carlos.documentManager.MultiPageDocDisplayViewModel.AckRow;
import io.github.carlos_emr.carlos.documentManager.MultiPageDocDisplayViewModel.Settings;
import io.github.carlos_emr.carlos.lab.ca.all.AcknowledgementData;
import io.github.carlos_emr.carlos.managers.AppointmentManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.ReportStatus;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles the immutable {@link MultiPageDocDisplayViewModel} for {@code documentManager/MultiPageDocDisplay.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class MultiPageDocDisplayViewModelAssembler {

    private static final String ACTIVE_STATUS = "1";

    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final ProviderDao providerDao;
    private final DemographicDao demographicDao;
    private final SecurityInfoManager rights;
    private final AppointmentManager appointmentManager;

    /**
     * Constructs the assembler with its required collaborators.
     *
     * @param providerInboxRoutingDao ProviderInboxRoutingDao loading linked routing providers
     * @param providerDao             ProviderDao resolving provider names and active status
     * @param demographicDao          DemographicDao resolving patient name
     * @param rights                  SecurityInfoManager delete authorization checks
     * @param appointmentManager      AppointmentManager next appointment lookup
     */
    public MultiPageDocDisplayViewModelAssembler(ProviderInboxRoutingDao providerInboxRoutingDao,
            ProviderDao providerDao,
            DemographicDao demographicDao,
            SecurityInfoManager rights,
            AppointmentManager appointmentManager) {
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.providerDao = providerDao;
        this.demographicDao = demographicDao;
        this.rights = rights;
        this.appointmentManager = appointmentManager;
    }

    /**
     * Builds the view model for displaying all pages of a stored document.
     *
     * @param user             LoggedInInfo current signed-in user
     * @param locale           Locale current request locale
     * @param contextPath      servlet context path
     * @param documentNo       stored document number
     * @param demoNameParam    optional patient name hint
     * @param providerNo       provider number parameter
     * @param searchProviderNo search provider number parameter
     * @param status           status parameter
     * @return MultiPageDocDisplayViewModel immutable page model
     */
    public MultiPageDocDisplayViewModel assemble(LoggedInInfo user,
            Locale locale,
            String contextPath,
            String documentNo,
            String demoNameParam,
            String providerNo,
            String searchProviderNo,
            String status) {
        String safeCtx = nonNull(contextPath);
        String safeProviderNo = nonNull(providerNo);
        String safeSearchProviderNo = nonNull(searchProviderNo);
        String safeStatus = nonNull(status);

        EDoc curdoc = EDocUtil.getDoc(documentNo);
        if (curdoc == null) {
            curdoc = new EDoc();
        }
        String docId = nonNull(curdoc.getDocId());
        String demographicId = nonNull(curdoc.getModuleId());
        String demoName = nonNull(demoNameParam);
        if (demoName.isEmpty() && !demographicId.isEmpty() && !"-1".equals(demographicId)) {
            Demographic demographic = demographicDao == null ? null : demographicDao.getDemographic(demographicId);
            if (demographic != null) {
                demoName = nonNull(demographic.getFormattedName());
            }
        }

        List<String> docTypes = new ArrayList<>();
        List<String> activeTypes = EDocUtil.getActiveDocTypes("demographic");
        if (activeTypes != null) {
            docTypes.addAll(activeTypes);
        }
        if (StringUtils.isNotBlank(curdoc.getType()) && !docTypes.contains(curdoc.getType())) {
            docTypes.add(curdoc.getType());
        }

        String fullContentType = nonNull(curdoc.getContentType());
        int slash = fullContentType.indexOf('/');
        String contentType = slash >= 0 ? fullContentType.substring(slash + 1) : "";
        int numOfPage = curdoc.getNumberOfPages();
        String numOfPageStr = numOfPage == 0 ? "unknown" : Integer.toString(numOfPage);

        String imageUrl = safeCtx + LocalAddress.of("/documentManager/ManageDocumentViewPage")
                .with("doc_no", docId)
                .with("curPage", 1);
        String downloadUrl = safeCtx + LocalAddress.of("/documentManager/ManageDocumentDisplay")
                .with("doc_no", docId);

        String inactiveWord = LocaleUtils.getMessage(locale, "admin.provider.formStatusInactive");
        List<String> linkedProviders = loadLinkedProviders(docId, inactiveWord);

        List<AckRow> ackRows = new ArrayList<>();
        String curAckStatus = "N";
        ArrayList<?> ackList = AcknowledgementData.getAcknowledgements("DOC", docId);
        if (ackList != null) {
            for (Object entry : ackList) {
                ReportStatus report = (ReportStatus) entry;
                String ackStatus = nonNull(report.getStatus());
                if (safeProviderNo.equals(report.getOscarProviderNo())) {
                    curAckStatus = ackStatus;
                }
                String label;
                if ("A".equals(ackStatus)) {
                    label = "Acknowledged";
                } else if ("F".equals(ackStatus)) {
                    label = "Filed but not Acknowledged";
                } else {
                    label = "Not Acknowledged";
                }
                String comment = StringUtils.isEmpty(report.getComment()) ? "no comment" : report.getComment();
                ackRows.add(new AckRow(
                        nonNull(report.getProviderName()),
                        label,
                        report.getTimestamp() == null ? "" : String.valueOf(report.getTimestamp()),
                        comment));
            }
        }

        boolean hasPatient = !demographicId.isEmpty() && !"null".equalsIgnoreCase(demographicId)
                && !"-1".equals(demographicId);
        String nextApptText = "";
        if (hasPatient && appointmentManager != null) {
            try {
                nextApptText = nonNull(appointmentManager.getNextAppointmentDate(Integer.parseInt(demographicId)));
            } catch (RuntimeException ignored) {
                nextApptText = "";
            }
        }

        String msgUrl = "";
        String ticklerUrl = "";
        String eChartUrl = "";
        boolean showDelete = false;
        if (hasPatient) {
            Provider provider = providerDao == null ? null : providerDao.getProvider(safeProviderNo);
            String providerFullName = provider == null ? "" : nonNull(provider.getFullName());
            msgUrl = safeCtx + LocalAddress.of("/messenger/SendDemoMessage")
                    .with("demographic_no", demographicId);
            ticklerUrl = safeCtx + LocalAddress.of("/tickler/ForwardDemographicTickler")
                    .with("docType", "DOC")
                    .with("docId", docId)
                    .with("demographic_no", demographicId)
                    .with("providerNo", safeProviderNo);
            eChartUrl = safeCtx + LocalAddress.of("/encounter/IncomingEncounter")
                    .with("providerNo", safeProviderNo)
                    .with("appointmentNo", "")
                    .with("demographicNo", demographicId)
                    .with("curProviderNo", "")
                    .with("reason", "Document Notes")
                    .with("encType", "encounter without client")
                    .with("userName", providerFullName)
                    .with("curDate", UtilDateUtilities.getToday("yyyy-MM-dd"))
                    .with("appointmentDate", "")
                    .with("startTime", "")
                    .with("status", "");

            showDelete = (user != null && Objects.equals(curdoc.getCreatorId(), user.getLoggedInProviderNo()))
                    || rights.hasPrivilege(user, "_admin", SecurityInfoManager.READ, null)
                    || rights.hasPrivilege(user, "_admin.edocdelete", SecurityInfoManager.READ, null);
            if (showDelete) {
                try {
                    IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(rights, user, docId);
                } catch (SecurityException denied) {
                    showDelete = false;
                }
            }
        }

        return new MultiPageDocDisplayViewModel(
                docId,
                demographicId,
                demoName,
                safeProviderNo,
                safeSearchProviderNo,
                safeStatus,
                nonNull(curdoc.getDateTimeStamp()),
                contentType,
                numOfPage,
                numOfPageStr,
                numOfPage > 1,
                nonNull(curdoc.getType()),
                nonNull(curdoc.getDescription()),
                nonNull(curdoc.getObservationDate()),
                nonNull(curdoc.getCreatorName()),
                imageUrl,
                downloadUrl,
                curAckStatus,
                nextApptText,
                hasPatient,
                showDelete,
                msgUrl,
                ticklerUrl,
                eChartUrl,
                docTypes,
                linkedProviders,
                ackRows,
                new Settings(safeCtx, docId, numOfPage, safeProviderNo, curAckStatus));
    }

    private List<String> loadLinkedProviders(String docId, String inactiveWord) {
        if (!IncomingDocumentCapacityResponse.positiveId(docId) || providerInboxRoutingDao == null) {
            return List.of();
        }
        List<ProviderInboxItem> routeList =
                providerInboxRoutingDao.getProvidersWithRoutingForDocument("DOC", Integer.parseInt(docId));
        if (routeList == null) {
            return List.of();
        }
        Map<String, String> cache = new HashMap<>();
        List<String> labels = new ArrayList<>();
        for (ProviderInboxItem item : routeList) {
            String provNo = item.getProviderNo();
            if (StringUtils.isBlank(provNo)) {
                continue;
            }
            String label = cache.computeIfAbsent(provNo, key -> resolveProviderLabel(key, inactiveWord));
            if (!"0".equals(label)) {
                labels.add(label);
            }
        }
        return labels;
    }

    private String resolveProviderLabel(String providerNo, String inactiveWord) {
        Provider provider = providerDao == null ? null : providerDao.getProvider(providerNo);
        if (provider == null) {
            return providerNo;
        }
        String formatted = nonNull(provider.getFormattedName());
        return ACTIVE_STATUS.equals(provider.getStatus()) ? formatted : formatted + " (" + inactiveWord + ")";
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
