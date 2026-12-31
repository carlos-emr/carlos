/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.web;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;

import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/**
 * Reads the audit log that eReferral and SMART share, page by page.
 *
 * @since 2026-12-31
 */
@Component
@Lazy
public class EReferralAuditLogLoader {

    private static final int PAGE_SIZE = 50;

    private final SmartAuditLogDao log;
    private final ProviderDao providers;

    public EReferralAuditLogLoader(SmartAuditLogDao log, ProviderDao providers) {
        this.log = log;
        this.providers = providers;
    }

    /**
     * One page of the log.
     *
     * @param nextAfter the id of its last entry when another page follows, else {@code null}
     */
    record Page(List<EReferralAuditEntryDto> entries, Long nextAfter) {
    }

    /**
     * @param patient the only one whose entries are wanted, or {@code null} for all
     * @param after   the id of the last entry of the page before, or {@code null} for the newest entries
     */
    Page load(Integer patient, Long after) {
        // One more than the page shows, to know whether there is a next page.
        List<SmartAuditLog> found = log.findNewestFirst(patient, after, PAGE_SIZE + 1);
        List<SmartAuditLog> rows = found.subList(0, Math.min(PAGE_SIZE, found.size()));
        Map<String, String> userNames = namesOfUsers(rows);
        return new Page(rows.stream().map(row -> EReferralAuditEntryDto.of(row, userNames)).toList(),
                found.size() > PAGE_SIZE ? rows.getLast().getId() : null);
    }

    private Map<String, String> namesOfUsers(List<SmartAuditLog> rows) {
        String[] numbers = rows.stream().map(SmartAuditLog::getProviderNo).filter(Objects::nonNull).distinct()
                .toArray(String[]::new);
        Map<String, String> names = new HashMap<>();
        if (numbers.length > 0) {
            for (Provider provider : providers.getProviders(numbers)) {
                names.put(provider.getProviderNo(), provider.getFormattedName());
            }
        }
        return names;
    }
}
