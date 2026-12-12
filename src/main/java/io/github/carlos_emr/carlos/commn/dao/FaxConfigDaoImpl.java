/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.fax.provider.FaxDestination;
import io.github.carlos_emr.carlos.fax.provider.FaxRouting;

import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import org.springframework.stereotype.Repository;

@Repository
public class FaxConfigDaoImpl extends AbstractDaoImpl<FaxConfig> implements FaxConfigDao {

    public FaxConfigDaoImpl() {
        super(FaxConfig.class);
    }


    @Override
    public FaxConfig getConfigByNumber(String number) {
        String accountNumber = FaxDestination.accountNumber(number);
        if (accountNumber == null) return null;
        var accounts = entityManager.createQuery(
                "select config from FaxConfig config where config.faxNumber = :number", FaxConfig.class)
                .setParameter("number", accountNumber).getResultList();
        // Status and cancellation must see the retired account even when an SRFax row
        // was added for the same line outside Configure Fax.
        for (FaxConfig account : accounts) {
            if (!FaxRouting.supported(account)) return account;
        }
        return accounts.size() == 1 ? accounts.getFirst() : null;
    }

    @Override
    public FaxConfig getActiveConfigByNumber(String number) {
        FaxConfig account = getConfigByNumber(number);
        return FaxRouting.supported(account) && account.isActive() ? account : null;
    }
}
