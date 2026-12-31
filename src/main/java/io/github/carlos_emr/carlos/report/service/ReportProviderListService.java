/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;

/**
 * The lists of providers that a report offers. The name of the report names the list.
 *
 * @since 2026-12-31
 */
@Service
public class ReportProviderListService {

    private static final String ACTIVE = "A";

    private final ReportProviderDao providers;

    public ReportProviderListService(ReportProviderDao providers) {
        this.providers = providers;
    }

    /** A provider as a member of a team. */
    public record Member(String providerNo, String team) {

        /**
         * Reads the number of the provider and the team, which a {@code |} separates.
         *
         * @throws IllegalArgumentException if the number or the {@code |} is missing
         */
        public static Member parse(String value) {
            int end = value.indexOf('|');
            if (end < 1) {
                throw new IllegalArgumentException("Not a provider with a team");
            }
            return new Member(value.substring(0, end), value.substring(end + 1));
        }
    }

    /**
     * Replaces the list of a report, or leaves it as it is when a member cannot be stored. The deletion comes first
     * and locks the rows, so that of two requests at the same time the later one replaces the list of the earlier one.
     * In a table without any row there is nothing to lock, and MariaDB refuses one of the two.
     */
    @Transactional
    public void replace(String report, List<Member> members) {
        providers.removeByAction(report);
        for (Member member : members) {
            ReportProvider provider = new ReportProvider();
            provider.setAction(report);
            provider.setProviderNo(member.providerNo());
            provider.setTeam(member.team());
            provider.setStatus(ACTIVE);
            providers.persist(provider);
        }
    }
}
