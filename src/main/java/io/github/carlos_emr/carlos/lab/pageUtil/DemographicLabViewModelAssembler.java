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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsSourceFieldPresenceResolver;
import io.github.carlos_emr.carlos.encounter.pageUtil.LabServiceDateCache;
import io.github.carlos_emr.carlos.encounter.pageUtil.LabServiceDateLoader;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.lab.service.LabPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.mds.data.ProviderData;
import io.github.carlos_emr.carlos.util.DateUtils;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link DemographicLabViewModel} for {@code lab/DemographicLab.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicLabViewModelAssembler {

    private final SecurityInfoManager rights;
    private final PatientLabRoutingDao patientLabRoutingDao;
    private final CdsSourceFieldPresenceResolver cdsSourceFields;
    private final LabServiceDateCache labServiceDateCache;

    /**
     * Creates the assembler.
     *
     * @param rights SecurityInfoManager privilege service
     * @param patientLabRoutingDao PatientLabRoutingDao routing lookup repository
     * @param cdsSourceFields CdsSourceFieldPresenceResolver CDS import link resolver
     * @param labServiceDateCache LabServiceDateCache bounded HL7 service date cache
     */
    public DemographicLabViewModelAssembler(
            SecurityInfoManager rights,
            PatientLabRoutingDao patientLabRoutingDao,
            CdsSourceFieldPresenceResolver cdsSourceFields,
            LabServiceDateCache labServiceDateCache) {
        this.rights = rights;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.cdsSourceFields = cdsSourceFields;
        this.labServiceDateCache = labServiceDateCache;
    }

    /**
     * Assembles the patient lab reports list view model.
     *
     * @param user LoggedInInfo signed-in provider
     * @param request HttpServletRequest current request
     * @param rawSearchProviderNo String optional provider filter
     * @param rawStatus String optional acknowledgement status filter
     * @param demographicNo String optional patient identifier
     * @return DemographicLabViewModel immutable page model
     */
    public DemographicLabViewModel assemble(
            LoggedInInfo user,
            HttpServletRequest request,
            String rawSearchProviderNo,
            String rawStatus,
            String demographicNo) {
        String providerNo = user == null ? "" : Objects.toString(user.getLoggedInProviderNo(), "");
        String searchProviderNo = rawSearchProviderNo == null ? providerNo : rawSearchProviderNo;
        String ackStatus = rawStatus == null ? "N" : rawStatus;

        CommonLabResultData comLab = new CommonLabResultData();
        ArrayList<LabResultData> labs = comLab.populateLabResultsData(user, "", demographicNo, "", "", "", "U");
        labs = LabPatientAccess.visibleResults(labs, rights, patientLabRoutingDao, user);
        labs = CommonLabResultData.latestVisibleVersions(labs);
        Collections.sort(labs);

        Function<LabResultData, Date> serviceDates = LabServiceDateCache.forDisplay(
                labServiceDateCache, labs, lab -> resolveServiceDate(user, lab));

        String ctx = request.getContextPath() == null ? "" : request.getContextPath();
        List<DemographicLabViewModel.Row> rows = new ArrayList<>(labs.size());
        for (LabResultData result : labs) {
            String segmentId = Objects.toString(result.segmentID, "");
            String status = Objects.toString(result.acknowledgedStatus, "");
            boolean abnormal = result.isAbnormal();
            String rowClass = result.isMatchedToPatient() ? "" : "table-warning";
            if (abnormal) {
                rowClass = rowClass + " table-danger";
            }
            Date serviceDate = serviceDates.apply(result);
            String formattedDate = serviceDate == null ? "" : DateUtils.getDate(serviceDate);
            String dateOrder = serviceDate == null ? "0" : String.valueOf(serviceDate.getTime());

            String path;
            String labLabel;
            if (result.isMDS()) {
                path = "/oscarMDS/ViewSegmentDisplay";
                labLabel = StringUtils.trimToEmpty(result.getDiscipline());
            } else if (result.isCML()) {
                path = "/lab/CA/ON/ViewCMLDisplay";
                labLabel = StringUtils.trimToEmpty(result.getDiscipline());
            } else if (result.isHL7TEXT()) {
                path = "/lab/CA/ALL/ViewLabDisplay";
                labLabel = StringUtils.trimToEmpty(result.getLabel());
            } else {
                path = "/lab/CA/BC/ViewLabDisplay";
                labLabel = StringUtils.trimToEmpty(result.getLabel());
            }
            if (labLabel.isEmpty()) {
                labLabel = StringUtils.trimToEmpty(result.getDiscipline());
            }
            String labUrl = LocalAddress.of(ctx + path)
                    .with("demographicId", demographicNo)
                    .with("segmentID", segmentId)
                    .with("providerNo", providerNo)
                    .with("searchProviderNo", searchProviderNo)
                    .with("status", status)
                    .toString();

            rows.add(new DemographicLabViewModel.Row(
                    segmentId,
                    Objects.toString(result.labType, ""),
                    rowClass.trim(),
                    dateOrder,
                    formattedDate,
                    labUrl,
                    labLabel,
                    result.isAttachmentUnavailable(),
                    StringUtils.trimToEmpty(result.getRequestingClient()),
                    abnormal,
                    result.isFinal(),
                    StringUtils.trimToEmpty(result.getDiscipline())));
        }

        boolean hasDemographicNo = demographicNo != null;
        boolean hasLabsAndNoDemographicNo = !hasDemographicNo && !rows.isEmpty();
        String searchProviderName = (!hasDemographicNo && !searchProviderNo.isEmpty() && !"0".equals(searchProviderNo))
                ? Objects.toString(ProviderData.getProviderName(searchProviderNo), "")
                : "";
        boolean showCdsSourceFields = demographicNo != null
                && cdsSourceFields.hasSourceFields(request, demographicNo, "LaboratoryResults");
        String cdsSourceFieldsUrl = showCdsSourceFields
                ? LocalAddress.of(ctx + "/demographic/cdsSourceFields")
                        .with("demographicNo", demographicNo)
                        .with("category", "LaboratoryResults")
                        .toString()
                : "";
        String searchUrl = LocalAddress.of(ctx + "/oscarMDS/ViewSearch")
                .with("providerNo", providerNo)
                .toString();
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        DemographicLabViewModel.DataTablesLanguage dataTablesLanguage =
                new DemographicLabViewModel.DataTablesLanguage(
                        LocaleUtils.getMessage(locale, "oscarMDS.index.msgNoReports"),
                        ctx + "/library/DataTables/i18n/"
                                + LocaleUtils.getMessage(locale, "global.i18n.datatablescode") + ".json");
        DemographicLabViewModel.Settings settings = new DemographicLabViewModel.Settings(
                ctx + "/oscarMDS/FileLabs",
                ctx + "/oscarMDS/ViewSelectProvider",
                LocaleUtils.getMessage(locale, "oscarMDS.index.msgSelectOneLab"),
                LocaleUtils.getMessage(locale, "error.refusal.loginRequired"),
                "The selected items were not filed. Refresh the inbox and try again, or verify your access to each item.",
                "The selected items were not filed. Please try again.",
                "It could not be confirmed whether the selected items were filed. Refresh the inbox before trying again.");

        return new DemographicLabViewModel(
                providerNo,
                searchProviderNo,
                ackStatus,
                Objects.toString(demographicNo, ""),
                hasDemographicNo,
                hasLabsAndNoDemographicNo,
                searchProviderName,
                searchUrl,
                showCdsSourceFields,
                cdsSourceFieldsUrl,
                rows,
                dataTablesLanguage,
                settings);
    }

    private static Date resolveServiceDate(LoggedInInfo loggedInInfo, LabResultData labData) {
        LabServiceDateLoader loader = new LabServiceDateLoader(labData);
        Date resultDate = loader.determineResultDate(loggedInInfo);
        return resultDate != null ? resultDate : labData.getDateObj();
    }
}
