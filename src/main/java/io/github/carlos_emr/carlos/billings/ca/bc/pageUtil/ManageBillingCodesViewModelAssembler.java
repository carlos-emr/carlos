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
 * Modifications by CARLOS Contributors, 2026: derived from ManageBillingCodes.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Compares MSP-published BC billing codes against the local fee schedule to build
 * {@link ManageBillingCodesViewModel} for {@code teleplan/ManageBillingCodes.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class ManageBillingCodesViewModelAssembler {

    private static final Logger log = MiscUtils.getLogger();

    private final BillingServiceDao billingServiceDao;

    /**
     * Creates the assembler backed by the billing service DAO.
     *
     * @param billingServiceDao BillingServiceDao used to look up current BC billing codes
     */
    public ManageBillingCodesViewModelAssembler(BillingServiceDao billingServiceDao) {
        this.billingServiceDao = Objects.requireNonNull(billingServiceDao);
    }

    /**
     * Builds the view model for the downloaded MSP billing code list.
     *
     * @param rawCodes List of maps produced by {@code TeleplanCodesManager#parse}
     * @return ManageBillingCodesViewModel containing comparison rows
     */
    @Transactional(readOnly = true)
    public ManageBillingCodesViewModel assemble(List<?> rawCodes) {
        List<ManageBillingCodesViewModel.BillingCodeRow> rows = new ArrayList<>();
        if (rawCodes != null) {
            for (Object item : rawCodes) {
                if (item instanceof Map<?, ?> entry) {
                    rows.add(toRow(entry));
                }
            }
        }
        return new ManageBillingCodesViewModel(rows);
    }

    private ManageBillingCodesViewModel.BillingCodeRow toRow(Map<?, ?> entry) {
        String code = (String) entry.get("code");
        BigDecimal newFee = (BigDecimal) entry.get("fee");
        String desc = (String) entry.get("desc");
        BillingService existing = billingServiceDao.searchBillingCode(code, "BC");

        String oldFee = "---";
        String status = "newCode";
        boolean selected = true;

        if (existing != null) {
            oldFee = existing.getValue();
            try {
                double parsedOld = Double.parseDouble(oldFee);
                BigDecimal oldPriceDec = BigDecimal.valueOf(parsedOld).setScale(2, RoundingMode.HALF_UP);
                int comparison = oldPriceDec.compareTo(newFee);
                if (comparison == 0) {
                    status = "nochange";
                    selected = false;
                } else if (comparison > 0) {
                    status = "down";
                } else {
                    status = "up";
                }
            } catch (NumberFormatException | NullPointerException e) {
                log.error("Unable to parse stored BC billing code fee ({})", e.getClass().getSimpleName());
                status = "error";
            }
        }

        String line = Misc.forwardSpace("" + code, 5)
                + Misc.forwardSpace("" + newFee, 8)
                + Misc.forwardSpace("" + desc, 50);
        return new ManageBillingCodesViewModel.BillingCodeRow(
                code, oldFee, String.valueOf(newFee), desc, status, selected, line);
    }
}
