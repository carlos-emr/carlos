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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/demographicAudit.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.log.AuditActionLabels;

/**
 * Assembles {@link DemographicAuditViewModel} entries for {@code demographicAudit.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicAuditViewModelAssembler {

    private final DemographicDao demographicDao;
    private final OscarLogDao oscarLogDao;
    private final ProviderDao providerDao;

    /**
     * Creates a stateless assembler backed by demographic, audit log, and provider DAOs.
     *
     * @param demographicDao DemographicDao used to resolve the patient identifier
     * @param oscarLogDao    OscarLogDao used to load audit trail rows
     * @param providerDao    ProviderDao used to resolve provider display names
     */
    public DemographicAuditViewModelAssembler(
            DemographicDao demographicDao,
            OscarLogDao oscarLogDao,
            ProviderDao providerDao) {
        this.demographicDao = demographicDao;
        this.oscarLogDao = oscarLogDao;
        this.providerDao = providerDao;
    }

    /**
     * Loads and formats the patient's audit trail in ascending chronological order.
     *
     * @param demographicNo String patient demographic number
     * @return DemographicAuditViewModel populated with formatted audit entries
     */
    public DemographicAuditViewModel assemble(String demographicNo) {
        Demographic demographic = demographicDao.getDemographic(demographicNo);
        if (demographic == null || demographic.getDemographicNo() == null) {
            return new DemographicAuditViewModel(StringUtils.defaultString(demographicNo), List.of());
        }
        int id = demographic.getDemographicNo();
        List<OscarLog> logs = new ArrayList<>(oscarLogDao.findByDemographicId(id));
        logs.sort(Comparator.comparing(OscarLog::getCreated, Comparator.nullsLast(Comparator.naturalOrder())));
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        List<DemographicAuditViewModel.Row> rows = logs.stream()
                .map(entry -> new DemographicAuditViewModel.Row(
                        entry.getCreated() == null ? "" : fmt.format(entry.getCreated()),
                        StringUtils.defaultString(providerDao.getProviderName(entry.getProviderNo())),
                        AuditActionLabels.messageKey(entry.getAction()),
                        StringUtils.defaultString(entry.getAction()),
                        StringUtils.defaultString(entry.getContent()),
                        cleanNullLiteral(entry.getContentId()),
                        cleanNullLiteral(entry.getData())))
                .toList();
        return new DemographicAuditViewModel(String.valueOf(id), rows);
    }

    private static String cleanNullLiteral(String value) {
        return value != null && !"null".equals(value) ? value : "";
    }
}
