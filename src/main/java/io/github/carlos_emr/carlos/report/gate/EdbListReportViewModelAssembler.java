/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
package io.github.carlos_emr.carlos.report.gate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.FormDao;
import io.github.carlos_emr.carlos.commn.model.Form;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver;
import io.github.carlos_emr.carlos.report.gate.EdbListReportViewModel.EdbRow;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles {@link EdbListReportViewModel} for {@code report/reportedblist.jsp} using read-only
 * in-memory computation without modifying the legacy {@code reporttemp} table (#6628).
 *
 * @since 2027-01-01
 */
@Service
public class EdbListReportViewModelAssembler {

    private static final int DEFAULT_LIMIT_OFFSET = 0;
    private static final int DEFAULT_PAGE_SIZE = 1500;
    private static final int MAX_OFFSET = 1_000_000;
    private static final int MAX_PAGE_SIZE = 1500;
    private static final int PROVIDER_NAME_LIMIT = 11;

    private final ProviderDao providerDao;
    private final FormDao formDao;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the assembler.
     *
     * @param providerDao         ProviderDao active provider lookup
     * @param formDao             FormDao antenatal form lookup
     * @param securityInfoManager SecurityInfoManager cohort access enforcement
     */
    public EdbListReportViewModelAssembler(ProviderDao providerDao, FormDao formDao,
                                           SecurityInfoManager securityInfoManager) {
        this.providerDao = providerDao;
        this.formDao = formDao;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Validates pagination parameters and builds the read-only EDB list view model.
     *
     * @param loggedInInfo LoggedInInfo current user context
     * @param startDate    String optional start date filter
     * @param endDate      String optional end date filter
     * @param limit1Param  String optional pagination offset parameter
     * @param limit2Param  String optional pagination size parameter
     * @return EdbListReportViewModel assembled page data
     * @throws ResponseStatusException with {@link HttpStatus#BAD_REQUEST} when pagination parameters are invalid or out of range
     */
    public EdbListReportViewModel assemble(LoggedInInfo loggedInInfo, String startDate, String endDate,
                                           String limit1Param, String limit2Param) {
        int parsedLimit1 = DEFAULT_LIMIT_OFFSET;
        int parsedLimit2 = DEFAULT_PAGE_SIZE;
        try {
            if (limit1Param != null) {
                parsedLimit1 = Integer.parseInt(limit1Param.trim());
            }
            if (limit2Param != null) {
                parsedLimit2 = Integer.parseInt(limit2Param.trim());
            }
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid pagination parameters", ex);
        }
        if (parsedLimit1 < 0 || parsedLimit1 > MAX_OFFSET || parsedLimit2 < 1 || parsedLimit2 > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Pagination parameters out of range");
        }

        Map<String, String> providerNames = new HashMap<>();
        for (Provider provider : providerDao.getActiveProviders()) {
            if (provider.getProviderNo() != null) {
                String formatted = provider.getFormattedName() == null ? "" : provider.getFormattedName();
                providerNames.put(provider.getProviderNo().toUpperCase(Locale.ROOT), formatted);
            }
        }

        Date filterStartDate = ConversionUtils.fromDateString(startDate);
        List<CandidateRow> candidates = new ArrayList<>();
        List<Integer> candidateDemographics = new ArrayList<>();
        for (Form form : formDao.findAllGroupByDemographicNo()) {
            Form arForm = formDao.search_form_no(form.getDemographicNo(), "ar%");
            if (arForm == null) {
                continue;
            }
            String content = arForm.getContent();
            String edbStr = content != null && SxmlMisc.getXmlContent(content, "xml_fedb") != null
                    ? SxmlMisc.getXmlContent(content, "xml_fedb")
                    : "0001-01-01";
            Date edbDate = MyDateFormat.getSysDate(edbStr);
            if (filterStartDate != null && (edbDate == null || edbDate.before(filterStartDate))) {
                continue;
            }
            String demoName = content != null && SxmlMisc.getXmlContent(content, "xml_name") != null
                    ? SxmlMisc.getXmlContent(content, "xml_name")
                    : "";
            String age = xmlField(content, "xml_age");
            String gravida = xmlField(content, "xml_gra");
            String term = xmlField(content, "xml_term");
            String phone = xmlField(content, "xml_hp");
            candidates.add(new CandidateRow(arForm.getDemographicNo(), edbDate, demoName,
                    age, gravida, term, phone, arForm.getProviderNo()));
            candidateDemographics.add(arForm.getDemographicNo());
        }

        Set<Integer> allowedDemographics = ReportCohortAccessResolver.withSecurityManager(securityInfoManager)
                .filterAllowedDemographics(loggedInInfo, candidateDemographics);
        List<CandidateRow> filtered = new ArrayList<>();
        for (CandidateRow candidate : candidates) {
            if (allowedDemographics.contains(candidate.demographicNo())) {
                filtered.add(candidate);
            }
        }
        filtered.sort(Comparator.comparing(
                        CandidateRow::edb,
                        Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparingInt(CandidateRow::demographicNo));

        int fromIndex = Math.min(parsedLimit1, filtered.size());
        int toIndex = Math.min(fromIndex + parsedLimit2, filtered.size());
        List<CandidateRow> pageItems = filtered.subList(fromIndex, toIndex);

        List<EdbRow> rows = new ArrayList<>(pageItems.size());
        boolean odd = false;
        int rowNumber = 0;
        for (CandidateRow item : pageItems) {
            odd = !odd;
            rowNumber++;
            String formattedEdb = ConversionUtils.toDateString(item.edb()).replace('-', '/');
            String providerName = shortProviderName(providerNames, item.providerNo());
            rows.add(new EdbRow(rowNumber, odd ? "ivory" : "white", formattedEdb,
                    item.demoName(), item.age(), item.gravida(), item.term(), item.phone(), providerName));
        }

        int lastOffset = parsedLimit1 - parsedLimit2;
        int nextOffset = parsedLimit1 + parsedLimit2;
        return new EdbListReportViewModel(
                rows,
                startDate == null ? "" : startDate,
                endDate == null ? "" : endDate,
                parsedLimit2,
                lastOffset >= 0,
                lastOffset,
                rowNumber == parsedLimit2,
                nextOffset);
    }

    private static String xmlField(String content, String tag) {
        if (content == null) {
            return "";
        }
        String value = SxmlMisc.getXmlContent(content, tag);
        return value == null ? "" : value;
    }

    private static String shortProviderName(Map<String, String> providerNames, String providerNo) {
        if (providerNo == null) {
            return "";
        }
        String value = providerNames.getOrDefault(providerNo.toUpperCase(Locale.ROOT), "");
        return value.length() > PROVIDER_NAME_LIMIT ? value.substring(0, PROVIDER_NAME_LIMIT) : value;
    }

    private record CandidateRow(
            int demographicNo,
            Date edb,
            String demoName,
            String age,
            String gravida,
            String term,
            String phone,
            String providerNo) {
    }
}
