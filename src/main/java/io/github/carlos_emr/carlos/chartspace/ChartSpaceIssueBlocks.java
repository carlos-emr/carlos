/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The ChartSpace issue lists (#4349): one {@link IssueListBlockLoader} bean for the unresolved issues
 * and one for the resolved. The block ids are stored in layouts, so they must never change once
 * released.
 *
 * @since 2026-12-03
 */
@Configuration
public class ChartSpaceIssueBlocks {

    public static final String UNRESOLVED = "unresolvedIssues";
    public static final String RESOLVED = "resolvedIssues";

    @Bean
    public ChartSpaceBlockLoader unresolvedIssuesBlock(CaseManagementManager issues, SecurityInfoManager security) {
        return new IssueListBlockLoader(UNRESOLVED, false, issues, security);
    }

    @Bean
    public ChartSpaceBlockLoader resolvedIssuesBlock(CaseManagementManager issues, SecurityInfoManager security) {
        return new IssueListBlockLoader(RESOLVED, true, issues, security);
    }
}
