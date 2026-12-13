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
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class FaxConfigDaoImpl extends AbstractDaoImpl<FaxConfig> implements FaxConfigDao {

    public FaxConfigDaoImpl() {
        super(FaxConfig.class);
    }


    /**
     * Serialize the ownership check with the write, including new lines with no row to lock yet.
     * Existing conflicts stay readable for reconciliation. A blanket unique constraint would
     * prevent upgrading installations which already contain a shared line.
     */
    @Override
    @Transactional(isolation = Isolation.SERIALIZABLE)
    public FaxConfig saveEntity(FaxConfig account) {
        var lines = FaxRouting.storedForms(account.getFaxNumber());
        if (!lines.isEmpty()) {
            var owners = entityManager.createQuery(
                    "select c from FaxConfig c order by c.id", FaxConfig.class)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                    .getResultList();
            for (FaxConfig owner : owners) {
                if (!FaxRouting.sameLine(owner.getFaxNumber(), account.getFaxNumber())) {
                    continue;
                }
                if (!owner.getId().equals(account.getId()) || !FaxRouting.supported(owner)) {
                    throw new IllegalArgumentException("Fax line already assigned. Reload Configure Fax.");
                }
            }
        }
        if (FaxRouting.downloadsInbox(account, account.getFaxUser())) {
            var downloaders = entityManager.createQuery(
                    "select c from FaxConfig c where c.active = true and c.download = true order by c.id", FaxConfig.class)
                    .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
            for (var owner : downloaders) {
                if (!owner.getId().equals(account.getId()) && FaxRouting.downloadsInbox(owner, account.getFaxUser())) {
                    throw new IllegalArgumentException("Fax inbox already assigned. Reload Configure Fax.");
                }
            }
        }
        return super.saveEntity(account);
    }

    @Override
    public FaxConfig getConfigByNumber(String number) {
        String accountNumber = FaxDestination.accountNumber(number);
        if (accountNumber == null) return null;
        var accounts = entityManager.createQuery(
                "select config from FaxConfig config order by config.id", FaxConfig.class)
                .getResultList().stream()
                .filter(config -> FaxDestination.sameAccount(config.getFaxNumber(), accountNumber))
                .toList();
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
