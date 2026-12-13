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

package io.github.carlos_emr.carlos.billing.CA.dao;

import java.time.LocalDate;
import java.util.List;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;
import io.github.carlos_emr.carlos.commn.dao.AbstractDao;

public interface BillingInrDao extends AbstractDao<BillingInr> {

    public List<Object[]> search_inrbilling_dt_billno(Integer billingInrNo);

    public List<BillingInr> findCurrentByProviderNo(String providerNo);

    /**
     * Reads one INR row and holds its write lock until the caller's transaction ends, so two INR
     * batch runs that select the same row queue behind each other instead of both billing it.
     * Callers that lock several rows lock them in ascending id order, so they cannot deadlock.
     *
     * @param id the {@code billinginr_no}
     * @return the locked row, or null for a null id or a missing row
     */
    public BillingInr findForUpdate(Integer id);

    /** Exact generation receipt. The caller holds the corresponding billinginr row lock. */
    boolean hasBilledDate(int id, LocalDate serviceDate);

    /** Records a previously unseen billed date inside the transaction holding the INR row lock. */
    void recordBilledDate(int id, LocalDate serviceDate);
}
