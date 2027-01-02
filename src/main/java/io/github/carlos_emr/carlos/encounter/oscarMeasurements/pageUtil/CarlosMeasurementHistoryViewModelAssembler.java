/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.demographic.data.DemographicNameAgeString;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBean;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementHistoryViewModel.DataTablesLanguage;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementHistoryViewModel.HistoryPage;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementHistoryViewModel.HistoryRow;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementHistoryViewModel.IndexPage;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementHistoryViewModel.IndexRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpSession;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementsDataBeanHandler.HISTORY_PAGE_SIZE;

/**
 * Assembles immutable view models for {@code DisplayHistory.jsp} and {@code HistoryIndex.jsp}.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosMeasurementHistoryViewModelAssembler {

    private static final String DEFAULT_DATATABLES_LANG = "en-GB";
    private static final Set<String> ALLOWED_DATATABLES_LANGS = Set.of("en-GB", "es-ES", "fr-FR", "pl", "pt-BR");

    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler with its privilege checker.
     *
     * @param securityInfoManager SecurityInfoManager privilege checker for the delete column and controls
     */
    public CarlosMeasurementHistoryViewModelAssembler(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles one page of a patient's historical readings for a single measurement type.
     *
     * @param user        LoggedInInfo signed-in provider context
     * @param patient     int canonical demographic identifier
     * @param type        String measurement type code
     * @param historyPage int zero-based page index
     * @param contextPath String servlet context path
     * @param locale      Locale request locale for DataTables labels
     * @return HistoryPage immutable page model
     */
    public HistoryPage assembleHistory(LoggedInInfo user, int patient, String type, int historyPage,
                                       String contextPath, Locale locale) {
        String demo = Integer.toString(patient);
        String patientNameAge = StringUtils.defaultString(
                DemographicNameAgeString.getInstance().getNameAgeString(user, patient));
        boolean canDelete = securityInfoManager.hasPrivilege(user, "_flowsheet", SecurityInfoManager.WRITE, null);
        EctMeasurementsDataBeanHandler handler = new EctMeasurementsDataBeanHandler(
                patient, type, historyPage * HISTORY_PAGE_SIZE, false);
        Collection<EctMeasurementsDataBean> rawRows = handler.getMeasurementsDataVector();
        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        List<HistoryRow> rows = new ArrayList<>();
        boolean canPlot = false;
        boolean first = true;
        if (rawRows != null) {
            for (EctMeasurementsDataBean data : rawRows) {
                if (first) {
                    canPlot = StringUtils.isNotEmpty(data.getCanPlot());
                    first = false;
                }
                String providerName = StringUtils.defaultString(data.getProviderFirstName())
                        + " " + StringUtils.defaultString(data.getProviderLastName());
                String sourceLabUrl = data.getSourceLabNo() == null
                        ? null
                        : LocalAddress.of("/lab/CA/ALL/ViewLabDisplay")
                                .with("segmentID", data.getSourceLabNo())
                                .toString();
                rows.add(new HistoryRow(
                        data.getId(),
                        data.getType(),
                        data.getTypeDescription(),
                        providerName,
                        "NULL".equals(data.getMeasuringInstrc()),
                        data.getMeasuringInstrc(),
                        data.getDataField(),
                        sourceLabUrl,
                        data.getComments(),
                        formatDate(dateFormat, data.getDateObservedAsDate()),
                        formatDate(dateFormat, data.getDateEnteredAsDate())));
            }
        }
        String previousPageUrl = historyPage > 0
                ? LocalAddress.of("/encounter/oscarMeasurements/SetupDisplayHistory")
                        .with("demographicNo", patient)
                        .with("type", type)
                        .with("historyPage", historyPage - 1)
                        .toString()
                : null;
        String nextPageUrl = handler.isMoreReadings()
                ? LocalAddress.of("/encounter/oscarMeasurements/SetupDisplayHistory")
                        .with("demographicNo", patient)
                        .with("type", type)
                        .with("historyPage", historyPage + 1)
                        .toString()
                : null;
        String historyIndexUrl = LocalAddress.of("/encounter/oscarMeasurements/SetupHistoryIndex")
                .with("demographicNo", patient)
                .toString();
        String graphUrl = LocalAddress.of("/encounter/GraphMeasurements")
                .with("demographic_no", patient)
                .with("type", type)
                .toString();
        return new HistoryPage(
                patient,
                demo,
                patientNameAge,
                type,
                historyPage,
                historyPage + 1,
                handler.isMoreReadings(),
                canDelete,
                canPlot,
                previousPageUrl,
                nextPageUrl,
                historyIndexUrl,
                graphUrl,
                dataTablesLanguage(contextPath, locale),
                rows);
    }

    /**
     * Assembles the index of measurement types recorded for a patient.
     *
     * @param session     HttpSession existing session holding flash messages, or {@code null}
     * @param patient     int canonical demographic identifier
     * @param type        String optional type parameter preserved as hidden input
     * @param contextPath String servlet context path
     * @param locale      Locale request locale for DataTables labels
     * @return IndexPage immutable page model
     */
    public IndexPage assembleIndex(HttpSession session, int patient, String type,
                                   String contextPath, Locale locale) {
        String demo = Integer.toString(patient);
        List<String> errorMessages = popMessages(session, WebUtils.ERROR_MESSAGE_SESSION_KEY);
        List<String> infoMessages = popMessages(session, WebUtils.INFO_MESSAGE_SESSION_KEY);
        EctMeasurementsDataBeanHandler handler = new EctMeasurementsDataBeanHandler(patient);
        Collection<EctMeasurementsDataBean> rawRows = handler.getMeasurementsDataVector();
        List<IndexRow> rows = new ArrayList<>();
        if (rawRows != null) {
            for (EctMeasurementsDataBean data : rawRows) {
                String historyUrl = LocalAddress.of("/encounter/oscarMeasurements/SetupDisplayHistory")
                        .with("type", data.getType())
                        .with("demographicNo", demo)
                        .toString();
                rows.add(new IndexRow(data.getType(), data.getTypeDescription(), historyUrl));
            }
        }
        return new IndexPage(patient, demo, type, errorMessages, infoMessages,
                dataTablesLanguage(contextPath, locale), rows);
    }

    private static List<String> popMessages(HttpSession session, String key) {
        if (session == null) {
            return List.of();
        }
        List<String> messages = WebUtils.popMessages(session, key);
        return messages == null ? List.of() : List.copyOf(messages);
    }

    private static String formatDate(SimpleDateFormat format, Date date) {
        return date == null ? "" : format.format(date);
    }

    private static DataTablesLanguage dataTablesLanguage(String contextPath, Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        String code = LocaleUtils.getMessage(effectiveLocale, "global.i18n.datatablescode");
        String safeCode = ALLOWED_DATATABLES_LANGS.contains(code) ? code : DEFAULT_DATATABLES_LANG;
        String prefix = StringUtils.defaultString(contextPath);
        return new DataTablesLanguage(prefix + "/library/DataTables/i18n/" + safeCode + ".json");
    }
}
