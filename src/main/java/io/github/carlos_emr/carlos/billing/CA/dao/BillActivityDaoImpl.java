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

import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import org.springframework.stereotype.Repository;

@Repository
public class BillActivityDaoImpl extends AbstractDaoImpl<BillActivity> implements BillActivityDao {

    @Override
    public boolean isImportedFilenameReserved(String filename) {
        return io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao.isReserved(
                entityManager, filename);
    }

    public BillActivityDaoImpl() {
        super(BillActivity.class);
    }

    @Override
    public List<BillActivity> findCurrentByMonthCodeAndGroupNo(String monthCode, String groupNo, Date updateDateTime) {
        Query q = entityManager.createQuery(
                "SELECT b FROM BillActivity b WHERE b.monthCode=?1 AND b.groupNo=?2 AND b.updateDateTime > ?3 AND b.status != 'D' ORDER BY b.batchCount");
        q.setParameter(1, monthCode);
        q.setParameter(2, groupNo);
        q.setParameter(3, updateDateTime);

        @SuppressWarnings("unchecked")
        List<BillActivity> results = q.getResultList();

        return results;
    }

    @Override
    public List<BillActivity> findCurrentByDateRange(Date startDate, Date endDate) {
        Query q = entityManager.createQuery(
                "SELECT b FROM BillActivity b WHERE b.updateDateTime >= ?1 AND  b.updateDateTime <= ?2 AND b.status != 'D' ORDER BY b.id DESC");
        q.setParameter(1, startDate);
        q.setParameter(2, endDate);

        @SuppressWarnings("unchecked")
        List<BillActivity> results = q.getResultList();

        return results;
    }

    @Override
    public List<BillActivity> findCurrentByFilename(String filename) {
        Query q = entityManager.createQuery(
                "SELECT b FROM BillActivity b WHERE (b.ohipFilename = ?1 OR b.htmlFilename = ?1) AND b.status != 'D' ORDER BY b.id");
        q.setParameter(1, filename);

        @SuppressWarnings("unchecked")
        List<BillActivity> results = q.getResultList();

        return results;
    }

    @Override
    public List<Integer> findSameExportClaimFileIds(BillActivity batch) {
        String filename = batch.getOhipFilename();
        Date written = batch.getUpdateDateTime();
        if (batch.getId() == null || filename == null || filename.isBlank() || written == null) {
            return List.of();
        }
        return entityManager.createQuery("SELECT b.id FROM BillActivity b WHERE b.ohipFilename = ?1 AND b.id <> ?2 "
                        + "AND b.status <> 'D' AND b.updateDateTime >= ?3 AND b.updateDateTime <= ?4 ORDER BY b.id",
                        Integer.class)
                .setParameter(1, filename)
                .setParameter(2, batch.getId())
                .setParameter(3, new Date(written.getTime() - SAME_EXPORT_WINDOW_MILLIS))
                .setParameter(4, new Date(written.getTime() + SAME_EXPORT_WINDOW_MILLIS))
                .getResultList();
    }
}
