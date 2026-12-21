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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dao.CmsContextLogDao;
import io.github.carlos_emr.carlos.integration.cms.dto.CmsLogPage;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Pages the Context Management log for an administration page (CM07.01, OAG04.01): every
 * attempt, with the identifiers sent and returned, most recent first.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
@Transactional(readOnly = true)
public class CmsContextLogLoader {

    private final CmsContextLogDao logDao;

    /**
     * @param logDao CmsContextLogDao the log
     */
    public CmsContextLogLoader(CmsContextLogDao logDao) {
        this.logDao = Objects.requireNonNull(logDao, "logDao");
    }

    /**
     * Counts the matching rows first, so that a page past the end shows the last page.
     *
     * @param providerNo    String the user, or {@code null} for every user
     * @param demographicNo Integer the patient, or {@code null} for every patient
     * @param reference     String a request identifier or support reference, or {@code null}
     * @param from          Instant inclusive lower bound, or {@code null}
     * @param to            Instant exclusive upper bound, or {@code null}
     * @param page          int the page wanted, counted from 0
     * @param pageSize      int the most rows on a page, at least 1
     * @return CmsLogPage the page
     */
    public CmsLogPage page(String providerNo, Integer demographicNo, String reference, Instant from, Instant to,
            int page, int pageSize) {
        if (pageSize < 1) {
            throw new IllegalArgumentException("pageSize");
        }
        long total = logDao.countFiltered(providerNo, demographicNo, reference, from, to);
        int last = (int) Math.max(0, (total + pageSize - 1) / pageSize - 1);
        int shown = Math.max(0, Math.min(page, last));
        List<CmsContextLog> rows = total == 0 ? List.of()
                : logDao.findFiltered(providerNo, demographicNo, reference, from, to, shown * pageSize, pageSize);
        return new CmsLogPage(rows, total, shown);
    }
}
