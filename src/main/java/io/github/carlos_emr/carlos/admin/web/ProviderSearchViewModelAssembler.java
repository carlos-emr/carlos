/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.admin.service.ProviderSearchNavigation;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.ProviderSearchResultsViewModel.ProviderRow;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Executes scoped provider searches and pagination for {@code WEB-INF/jsp/admin/providersearchresults.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ProviderSearchViewModelAssembler {

    private static final int DEFAULT_OFFSET = 0;
    private static final int DEFAULT_LIMIT = 10_000;
    private static final int MAX_FILTER_BATCHES = 10;

    private final ProviderDataDao providerDao;
    private final UserAdminTargetValidator targetValidator;

    /**
     * Creates a new assembler.
     *
     * @param providerDao     ProviderDataDao provider directory DAO
     * @param targetValidator UserAdminTargetValidator delegated-admin boundary validator
     */
    public ProviderSearchViewModelAssembler(ProviderDataDao providerDao, UserAdminTargetValidator targetValidator) {
        this.providerDao = providerDao;
        this.targetValidator = targetValidator;
    }

    /**
     * Queries providers matching the search criteria, keeping only accounts the actor may administer.
     *
     * @param loggedInInfo     LoggedInInfo authenticated administrator
     * @param keywordParam     String search term
     * @param searchModeParam  String {@code search_name} or {@code search_providerno}
     * @param searchStatusParam String {@code "All"}, {@code "1"}, {@code "0"}, or {@code null}
     * @param orderByParam     String sort column
     * @param limit1Param      String starting offset
     * @param limit2Param      String maximum rows per page
     * @param pageStartsParam  String encoded offset history for previous-page links
     * @return ProviderSearchResultsViewModel immutable search results page model
     */
    @Transactional(readOnly = true)
    public ProviderSearchResultsViewModel assemble(
            LoggedInInfo loggedInInfo,
            String keywordParam,
            String searchModeParam,
            String searchStatusParam,
            String orderByParam,
            String limit1Param,
            String limit2Param,
            String pageStartsParam) {
        int offset = parsePositiveOrDefault(limit1Param, DEFAULT_OFFSET, true);
        int limit = parsePositiveOrDefault(limit2Param, DEFAULT_LIMIT, false);
        String keyword = keywordParam != null ? keywordParam : "";
        String searchMode = searchModeParam != null ? searchModeParam : "search_name";
        String orderBy = orderByParam != null ? orderByParam : "last_name";
        String searchStatus = "All".equalsIgnoreCase(searchStatusParam) ? null : searchStatusParam;

        boolean filterTargets = !targetValidator.isSuperAdmin(loggedInInfo);
        int scanOffset = offset;
        boolean hasMorePages = false;
        List<ProviderData> providerList = null;

        if ("search_name".equals(searchMode) || "search_providerno".equals(searchMode)) {
            if (!filterTargets) {
                providerList = queryPage(searchMode, keyword, searchStatus, limit, offset, orderBy);
                hasMorePages = providerList != null && providerList.size() == limit;
                scanOffset = offset + limit;
            } else {
                List<ProviderData> filtered = new ArrayList<>();
                for (int batch = 0; batch < MAX_FILTER_BATCHES && filtered.size() < limit; batch++) {
                    List<ProviderData> pageRows = queryPage(searchMode, keyword, searchStatus, limit, scanOffset, orderBy);
                    if (pageRows == null || pageRows.isEmpty()) {
                        hasMorePages = false;
                        break;
                    }
                    List<String> candidateIds = new ArrayList<>(pageRows.size());
                    for (ProviderData row : pageRows) {
                        candidateIds.add(row.getId());
                    }
                    Set<String> allowedIds = targetValidator.filterAdministrableProviderNos(loggedInInfo, candidateIds);
                    int consumed = 0;
                    for (ProviderData row : pageRows) {
                        consumed++;
                        if (allowedIds.contains(row.getId())) {
                            filtered.add(row);
                            if (filtered.size() == limit) {
                                break;
                            }
                        }
                    }
                    scanOffset += consumed;
                    hasMorePages = consumed < pageRows.size() || pageRows.size() == limit;
                    if (pageRows.size() < limit) {
                        break;
                    }
                }
                providerList = filtered;
            }
        }

        List<ProviderRow> rows = new ArrayList<>();
        if (providerList != null) {
            for (ProviderData provider : providerList) {
                String lastName = provider.getLastName() == null ? "" : provider.getLastName();
                String firstName = provider.getFirstName() == null ? "" : provider.getFirstName();
                rows.add(new ProviderRow(
                        provider.getId() == null ? "" : provider.getId(),
                        lastName + ", " + firstName,
                        provider.getOhipNo() == null ? "" : provider.getOhipNo(),
                        provider.getSpecialty() == null ? "" : provider.getSpecialty(),
                        provider.getTeam() == null ? "" : provider.getTeam(),
                        provider.getSex() == null ? "" : provider.getSex(),
                        provider.getPhone() == null ? "" : provider.getPhone(),
                        provider.getStatus()));
            }
        }

        ProviderSearchNavigation navigation = ProviderSearchNavigation.at(offset, limit, pageStartsParam);
        return new ProviderSearchResultsViewModel(
                keyword,
                searchMode,
                searchStatus,
                orderBy,
                offset,
                limit,
                scanOffset,
                navigation.previousOffset() >= 0,
                navigation.previousOffset(),
                navigation.previousHistory(),
                hasMorePages && scanOffset > offset,
                navigation.nextHistory(),
                providerList == null,
                rows);
    }

    private List<ProviderData> queryPage(
            String searchMode, String keyword, String searchStatus, int limit, int offset, String orderBy) {
        return "search_name".equals(searchMode)
                ? providerDao.findByProviderName(keyword, searchStatus, limit, offset, orderBy)
                : providerDao.findByProviderNo(keyword, searchStatus, limit, offset, orderBy);
    }

    private static int parsePositiveOrDefault(String value, int fallback, boolean allowZero) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(value.trim());
            return allowZero ? Math.max(parsed, 0) : (parsed > 0 ? parsed : fallback);
        } catch (NumberFormatException _) {
            return fallback;
        }
    }
}
