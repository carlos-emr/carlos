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
 * Modifications by CARLOS Contributors, 2026: derived from billingAccountReports.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.util.DateUtils;

/**
 * Assembles {@link BillingAccountReportsViewModel} for {@code billing/CA/BC/billingAccountReports.jsp}.
 *
 * <p>Intended to be injected into {@code BillingReportController#accounts} by the coordinator during
 * integration (that controller is shared with lane W5-07).</p>
 *
 * @since 2027-01-01
 */
@Service
public class BillingAccountReportsViewModelAssembler {

    private final ReportProviderDao reportProviderDao;

    /**
     * Constructs the assembler backed by the report provider DAO.
     *
     * @param reportProviderDao ReportProviderDao used to load {@code billingreport} providers
     */
    public BillingAccountReportsViewModelAssembler(ReportProviderDao reportProviderDao) {
        this.reportProviderDao = Objects.requireNonNull(reportProviderDao);
    }

    /**
     * Builds the view model for the BC billing account reports selection page.
     *
     * @return BillingAccountReportsViewModel containing today's date and report provider options
     */
    @Transactional(readOnly = true)
    public BillingAccountReportsViewModel assemble() {
        List<BillingAccountReportsViewModel.ProviderOption> providers = new ArrayList<>();
        List<ReporterRow> rows = reportProviderDao.search_reportprovider("billingreport");
        if (rows != null) {
            for (ReporterRow row : rows) {
                if (row != null) {
                    providers.add(new BillingAccountReportsViewModel.ProviderOption(
                            Objects.toString(row.providerNo(), ""),
                            Objects.toString(row.lastName(), ""),
                            Objects.toString(row.firstName(), "")));
                }
            }
        }
        return new BillingAccountReportsViewModel(DateUtils.sumDate("yyyy-M-d", "0"), providers);
    }
}
