/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.commn.dao.BatchBillingDAO;
import io.github.carlos_emr.carlos.commn.model.BatchBilling;

import java.sql.Timestamp;
import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Puts patients on the batch billing list. A patient has one entry for each fee code.
 *
 * @since 2026-12-29
 */
@Service
public class BatchBillingEntryPersister {

    private final BatchBillingDAO entries;

    public BatchBillingEntryPersister(BatchBillingDAO entries) {
        this.entries = entries;
    }

    /**
     * Adds the entry, or gives the one that the patient has for the code this diagnosis and billing provider.
     *
     * <p>An entry that exists is locked before it is read. The whole row is written back, and with it the date on which it was
     * last billed: a batch that bills it at the same moment must not lose that date, which refuses a second bill for the day.
     * Read committed keeps the search for an entry that does not exist from locking its neighbours.</p>
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void save(int demographicNo, String serviceCode, String dxCode, String billingProviderNo,
                     LocalDateTime created, String creatorNo) {
        BatchBilling entry = entries.findForUpdate(demographicNo, serviceCode).stream().findFirst()
                .orElseGet(() -> newEntry(demographicNo, serviceCode));
        entry.setDxcode(dxCode);
        entry.setBillingProviderNo(billingProviderNo);
        entry.setCreateDate(Timestamp.valueOf(created));
        entry.setCreator(creatorNo);
        entries.saveEntity(entry);
    }

    private static BatchBilling newEntry(int demographicNo, String serviceCode) {
        BatchBilling entry = new BatchBilling();
        entry.setDemographicNo(demographicNo);
        entry.setServiceCode(serviceCode);
        return entry;
    }
}
