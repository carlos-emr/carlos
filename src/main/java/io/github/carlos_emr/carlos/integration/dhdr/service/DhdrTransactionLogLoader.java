/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogPage;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import io.github.carlos_emr.carlos.integration.cms.service.CmsContextLogLoader;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrAuditPage;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrTransactionLogPages;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pages the transaction log (plan section 11.5): one list of DHDR interactions (DHDR15.01) and
 * one of Context Management interactions (CM07.01), each with the identifiers OAG04.01 asks to
 * be visible, and the names of the users listed.
 *
 * <p>The two lists share the date, user, patient and reference filters and are paged on their
 * own. The outcome filter names a DHDR outcome, so it narrows the DHDR list only.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrTransactionLogLoader {

    /** Rows on one page of each list. */
    public static final int PAGE_SIZE = 50;

    private final DhdrTransactionLogDao logDao;
    private final CmsContextLogLoader cmsLogLoader;
    private final ProviderDao providerDao;
    private final ZoneId clinicZone;

    /**
     * @param logDao       DhdrTransactionLogDao the DHDR interactions
     * @param cmsLogLoader CmsContextLogLoader the Context Management interactions
     * @param providerDao  ProviderDao the users' names
     */
    @Autowired
    public DhdrTransactionLogLoader(DhdrTransactionLogDao logDao, CmsContextLogLoader cmsLogLoader,
            ProviderDao providerDao) {
        this(logDao, cmsLogLoader, providerDao, ZoneId.systemDefault());
    }

    /**
     * @param logDao       DhdrTransactionLogDao the DHDR interactions
     * @param cmsLogLoader CmsContextLogLoader the Context Management interactions
     * @param providerDao  ProviderDao the users' names
     * @param clinicZone   ZoneId the zone whose days the date filters name
     */
    DhdrTransactionLogLoader(DhdrTransactionLogDao logDao, CmsContextLogLoader cmsLogLoader,
            ProviderDao providerDao, ZoneId clinicZone) {
        this.logDao = Objects.requireNonNull(logDao, "logDao");
        this.cmsLogLoader = Objects.requireNonNull(cmsLogLoader, "cmsLogLoader");
        this.providerDao = Objects.requireNonNull(providerDao, "providerDao");
        this.clinicZone = Objects.requireNonNull(clinicZone, "clinicZone");
    }

    /**
     * @param command DhdrTransactionLogCommand the filters and the page wanted of each list
     * @return DhdrTransactionLogPages the two pages; past the last page, the last page
     */
    @Transactional(readOnly = true)
    public DhdrTransactionLogPages load(DhdrTransactionLogCommand command) {
        Objects.requireNonNull(command, "command");
        Instant from = command.from() == null ? null : command.from().atStartOfDay(clinicZone).toInstant();
        Instant to = command.to() == null ? null : command.to().plusDays(1).atStartOfDay(clinicZone).toInstant();

        long total = logDao.countFiltered(command.providerNo(), command.demographicNo(), command.outcome(),
                command.reference(), from, to);
        int page = DhdrAuditPage.clamp(total, command.dhdrPage(), PAGE_SIZE);
        List<DhdrTransactionLog> rows = total == 0 ? List.of()
                : logDao.findFiltered(command.providerNo(), command.demographicNo(), command.outcome(),
                        command.reference(), from, to, page * PAGE_SIZE, PAGE_SIZE);
        DhdrAuditPage<DhdrTransactionLog> dhdr = new DhdrAuditPage<>(rows, total, page, PAGE_SIZE);

        CmsLogPage cmsPage = cmsLogLoader.page(command.providerNo(), command.demographicNo(), command.reference(),
                from, to, command.cmsPage(), PAGE_SIZE);
        DhdrAuditPage<CmsContextLog> cms = new DhdrAuditPage<>(cmsPage.rows(), cmsPage.total(), cmsPage.page(),
                PAGE_SIZE);

        Set<String> providerNos = new LinkedHashSet<>();
        rows.forEach(row -> addIfPresent(providerNos, row.getProviderNo()));
        cmsPage.rows().forEach(row -> addIfPresent(providerNos, row.getProviderNo()));
        return new DhdrTransactionLogPages(dhdr, cms, names(providerNos));
    }

    private Map<String, String> names(Set<String> providerNos) {
        Map<String, String> names = new HashMap<>();
        if (providerNos.isEmpty()) {
            return names;
        }
        for (Provider provider : providerDao.getProviders(providerNos.toArray(new String[0]))) {
            String name = ((provider.getFirstName() == null ? "" : provider.getFirstName().trim()) + " "
                    + (provider.getLastName() == null ? "" : provider.getLastName().trim())).trim();
            if (!name.isEmpty() && provider.getProviderNo() != null) {
                names.put(provider.getProviderNo(), name);
            }
        }
        return names;
    }

    private static void addIfPresent(Set<String> values, String value) {
        if (value != null) {
            values.add(value);
        }
    }
}
