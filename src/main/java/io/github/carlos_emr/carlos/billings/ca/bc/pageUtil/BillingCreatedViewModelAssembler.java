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
 * Modifications by CARLOS Contributors, 2026: derived from billingCreated.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.DiagnosticCode;
import io.github.carlos_emr.carlos.commn.model.Provider;

/**
 * Assembles {@link BillingCreatedViewModel} for {@code billing/CA/BC/billingCreated.jsp}
 * without scriptlets or {@code SpringUtils.getBean} lookups.
 *
 * @since 2027-01-01
 */
@Service
public class BillingCreatedViewModelAssembler {

    private final ProviderDao providerDao;
    private final DiagnosticCodeDao diagnosticCodeDao;
    private final BillingreferralDao billingReferralDao;

    /**
     * Constructs the assembler with its required DAOs.
     *
     * @param providerDao        ProviderDao for resolving provider display names
     * @param diagnosticCodeDao  DiagnosticCodeDao for resolving diagnostic descriptions
     * @param billingReferralDao BillingreferralDao for resolving referring doctor names
     */
    public BillingCreatedViewModelAssembler(
            ProviderDao providerDao,
            DiagnosticCodeDao diagnosticCodeDao,
            BillingreferralDao billingReferralDao) {
        this.providerDao = Objects.requireNonNull(providerDao);
        this.diagnosticCodeDao = Objects.requireNonNull(diagnosticCodeDao);
        this.billingReferralDao = Objects.requireNonNull(billingReferralDao);
    }

    /**
     * Builds the view model for the staged BC bill review screen.
     *
     * @param bean BillingSessionBean the staged bill being reviewed
     * @return BillingCreatedViewModel with resolved provider, referral, item, and diagnosis data
     */
    @Transactional(readOnly = true)
    public BillingCreatedViewModel assemble(BillingSessionBean bean) {
        List<BillingCreatedViewModel.BillItemRow> items = new ArrayList<>();
        if (bean.getBillItem() != null) {
            for (Object entry : bean.getBillItem()) {
                if (entry instanceof BillingBillingManager.BillingItem bi) {
                    items.add(new BillingCreatedViewModel.BillItemRow(
                            Objects.toString(bi.getServiceCode(), ""),
                            Objects.toString(bi.getDescription(), ""),
                            Objects.toString(bi.getUnit(), ""),
                            Objects.toString(bi.getDispPrice(), ""),
                            Objects.toString(bi.getDispLineTotal(), "")));
                }
            }
        }

        List<BillingCreatedViewModel.DxRow> dxRows = new ArrayList<>();
        addDxRow(dxRows, bean.getDx1(), bean.getBillRegion());
        addDxRow(dxRows, bean.getDx2(), bean.getBillRegion());
        addDxRow(dxRows, bean.getDx3(), bean.getBillRegion());

        return new BillingCreatedViewModel(
                providerName(bean.getBillingProvider()),
                providerName(bean.getApptProviderNo()),
                providerName(bean.getCreator()),
                afterHoursLabel(bean.getAfterHours()),
                referralLabel(bean.getReferType1()),
                referralName(bean.getReferral1()),
                bracketed(bean.getReferral1()),
                referralLabel(bean.getReferType2()),
                referralName(bean.getReferral2()),
                bracketed(bean.getReferral2()),
                "pri".equalsIgnoreCase(bean.getBillingType()),
                items,
                dxRows);
    }

    private String providerName(String providerNo) {
        if (providerNo == null || providerNo.isEmpty()) {
            return "";
        }
        Provider provider = providerDao.getProvider(providerNo);
        return provider == null ? "" : Objects.toString(provider.getFormattedName(), "");
    }

    private String referralName(String referralNo) {
        if (referralNo == null || referralNo.isEmpty()) {
            return "";
        }
        return Objects.toString(billingReferralDao.getReferralDocName(referralNo), "");
    }

    private void addDxRow(List<BillingCreatedViewModel.DxRow> rows, String dxCode, String region) {
        if (dxCode == null || dxCode.isEmpty()) {
            return;
        }
        String desc = "";
        List<DiagnosticCode> matches = diagnosticCodeDao.findByDiagnosticCodeAndRegion(dxCode, region);
        if (matches != null) {
            for (DiagnosticCode code : matches) {
                if (code != null) {
                    desc = Objects.toString(code.getDescription(), "");
                }
            }
        }
        rows.add(new BillingCreatedViewModel.DxRow(dxCode, desc));
    }

    private static String referralLabel(String type) {
        if ("T".equals(type)) {
            return "Referred To:";
        }
        if ("B".equals(type)) {
            return "Referred By:";
        }
        return "";
    }

    private static String afterHoursLabel(String value) {
        if ("E".equals(value)) {
            return "Evening";
        }
        if ("N".equals(value)) {
            return "Night";
        }
        if ("W".equals(value)) {
            return "Weekend";
        }
        return "No";
    }

    private static String bracketed(String value) {
        if (value == null || value.trim().isEmpty()) {
            return "";
        }
        return "(" + value + ")";
    }
}
