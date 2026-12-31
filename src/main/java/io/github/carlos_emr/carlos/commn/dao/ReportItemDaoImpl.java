/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ReportItem;
import org.springframework.stereotype.Repository;

@Repository
public class ReportItemDaoImpl extends AbstractDaoImpl<ReportItem> implements ReportItemDao {

    public ReportItemDaoImpl() {
        super(ReportItem.class);
    }

    @Override
    public java.util.List<ReportItem> findByStatus(int status) {
        return entityManager.createQuery("select x from ReportItem x where x.status=:status order by x.id", ReportItem.class)
                .setParameter("status", status).getResultList();
    }

    @Override
    public void updateStatus(int id, int status) {
        entityManager.createQuery("update ReportItem x set x.status=:status where x.id=:id")
                .setParameter("status", status).setParameter("id", id).executeUpdate();
    }
}
