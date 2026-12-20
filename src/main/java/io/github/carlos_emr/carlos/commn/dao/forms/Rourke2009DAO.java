/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.commn.dao.forms;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;

import jakarta.persistence.Query;

import org.springframework.stereotype.Repository;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;

import io.github.carlos_emr.carlos.form.model.FormRourke2009;

/**
 * @author rjonasz
 */
@Repository
public class Rourke2009DAO extends AbstractDaoImpl<FormRourke2009> {

    public Rourke2009DAO() {
        super(FormRourke2009.class);
    }

    /** Resolve the latest revision on this chart without hydrating nullable historical flags. */
    public Integer latestRevision(int patient) {
        return entityManager.createQuery(
                        "select max(r.id) from FormRourke2009 r where r.demographicNo = :patient", Integer.class)
                .setParameter("patient", patient)
                .getSingleResult();
    }

    /**
     * Read only the columns plotted by the growth templates. A historical visit can have
     * nullable flags that cannot be loaded into the legacy entity's primitive fields.
     */
    public Map<String, String> findGrowthMeasurements(int demographicNo, int recordId) {
        return entityManager.unwrap(Session.class).doReturningWork(
                connection -> readGrowthMeasurements(connection, demographicNo, recordId));
    }

    static Map<String, String> readGrowthMeasurements(Connection connection, int demographicNo, int recordId)
            throws SQLException {
        try (var query = connection.prepareStatement("""
                SELECT c_pName, c_birthDate, c_birthWeight, c_headCirc, c_length,
                       p1_date1w, p1_wt1w, p1_ht1w, p1_hc1w,
                       p1_date2w, p1_wt2w, p1_ht2w, p1_hc2w,
                       p1_date1m, p1_wt1m, p1_ht1m, p1_hc1m,
                       p2_date2m, p2_wt2m, p2_ht2m, p2_hc2m,
                       p2_date4m, p2_wt4m, p2_ht4m, p2_hc4m,
                       p2_date6m, p2_wt6m, p2_ht6m, p2_hc6m,
                       p3_date9m, p3_wt9m, p3_ht9m, p3_hc9m,
                       p3_date12m, p3_wt12m, p3_ht12m, p3_hc12m,
                       p3_date15m, p3_wt15m, p3_ht15m, p3_hc15m,
                       p4_date18m, p4_wt18m, p4_ht18m, p4_hc18m,
                       p4_date24m, p4_wt24m, p4_ht24m, p4_hc24m,
                       p4_date48m, p4_wt48m, p4_ht48m
                  FROM formRourke2009 WHERE demographic_no = ? AND ID = ?
                """)) {
            query.setInt(1, demographicNo);
            query.setInt(2, recordId);
            try (var row = query.executeQuery()) {
                if (!row.next()) throw new SecurityException("Growth record unavailable");
                var result = new HashMap<String, String>();
                var metadata = row.getMetaData();
                for (int column = 1; column <= metadata.getColumnCount(); column++) {
                    String value = row.getString(column);
                    if (value != null) result.put(metadata.getColumnName(column), value);
                }
                if (row.next()) throw new IllegalStateException("Ambiguous growth record");
                return Map.copyOf(result);
            }
        }
    }

    @SuppressWarnings("unchecked")
    public List<FormRourke2009> findAllDistinctForms(Integer demographicNo) {
        String sql = "select frm from FormRourke2009 frm where frm.demographicNo = ?1 and frm.id = (select max(frm2.id) from FormRourke2009 frm2 where frm2.formCreated = frm.formCreated and frm2.demographicNo = frm.demographicNo)";
        Query query = entityManager.createQuery(sql);
        query = query.setParameter(1, demographicNo);
        return query.getResultList();
    }

}
