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

import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.model.ReportAgeSex;
import org.springframework.stereotype.Repository;

@Repository
public class ReportAgeSexDaoImpl extends AbstractDaoImpl<ReportAgeSex> implements ReportAgeSexDao {

    public ReportAgeSexDaoImpl() {
        super(ReportAgeSex.class);
    }

    @Override
    public List<ReportAgeSex> findBeforeReportDate(Date reportDate) {
        String sql = "select x from ReportAgeSex x where x.reportDate=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, reportDate);

        @SuppressWarnings("unchecked")
        List<ReportAgeSex> results = query.getResultList();
        return results;
    }

    @Override
    public void deleteAllByDate(Date reportDate) {
        String sql = "delete from ReportAgeSex x where x.reportDate <= ?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, reportDate);
        query.executeUpdate();
    }

    /** {@inheritDoc} */
    @NativeSql("reportagesex")
    @Override
    public void rebuild(LocalDate clinicDate) {
        entityManager.createQuery("delete from ReportAgeSex").executeUpdate();

        // reportagesex.roster is varchar(4) but demographic.roster_status is varchar(20) and holds values such as
        // "NA - not applicable". A permissive sql_mode used to cut them to four characters silently; a strict one
        // rejects the whole INSERT (error 1406) and the report fails. The report only compares the column with short
        // codes such as "RO", so LEFT() keeps exactly the value that was always stored.
        String copyQuery =
                "INSERT INTO reportagesex(demographic_no, age, roster, sex, provider_no, reportdate, status, date_joined) " +
                        "SELECT d.demographic_no, TIMESTAMPDIFF(YEAR, STR_TO_DATE(CONCAT(d.year_of_birth,'-',d.month_of_birth,'-',d.date_of_birth), '%Y-%m-%d'), ?1), LEFT(d.roster_status, 4), d.sex, d.provider_no, ?1, d.patient_status, d.date_joined " +
                        "FROM demographic d WHERE d.year_of_birth >= '1800'";
        Query query = entityManager.createNativeQuery(copyQuery);
        query.setParameter(1, clinicDate);
        query.executeUpdate();
    }

    /**
     * A provider's active patients. A comparison with NULL is never true in SQL, so each optional field
     * says what its NULL means: a patient without a status is active, one without a roster status is
     * not rostered.
     */
    private static final String ACTIVE_PATIENTS = "select count(x) from ReportAgeSex x "
            + "where (x.status is null or x.status not in ('OP','IN','DE')) and x.providerNo=:providerNo ";
    private static final String WITH_ROSTER = "and coalesce(x.roster,'') like :roster ";
    private static final String WITHOUT_ROSTER = "and coalesce(x.roster,'') <> :roster ";

    @Override
    public Long count_reportagesex_noroster(String roster, String sex, String providerNo, int minAge, int maxAge, Date dateStarted, Date dateEnded) {
        return count(WITHOUT_ROSTER, roster, sex, providerNo, minAge, maxAge, dateStarted, dateEnded);
    }

    @Override
    public Long count_reportagesex(String roster, String sex, String providerNo, int minAge, int maxAge, Date startDate, Date endDate) {
        return count(WITH_ROSTER, roster, sex, providerNo, minAge, maxAge, startDate, endDate);
    }

    private Long count(String rosterCondition, String roster, String sex, String providerNo, int minAge, int maxAge, Date joinedFrom, Date joinedTo) {
        String sql = ACTIVE_PATIENTS + rosterCondition + "and x.sex like :sex and x.age >= :minAge and x.age <= :maxAge"
                + (joinedFrom == null ? "" : " and x.dateJoined >= :joinedFrom")
                + (joinedTo == null ? "" : " and x.dateJoined <= :joinedTo");
        Query query = entityManager.createQuery(sql); // NOSONAR java:S2077 - only fixed texts of this class; every value is bound
        query.setParameter("roster", roster);
        query.setParameter("sex", sex);
        query.setParameter("providerNo", providerNo);
        query.setParameter("minAge", minAge);
        query.setParameter("maxAge", maxAge);
        if (joinedFrom != null) query.setParameter("joinedFrom", joinedFrom);
        if (joinedTo != null) query.setParameter("joinedTo", joinedTo);
        return (Long) query.getSingleResult();
    }

    @Override
    public Long countWithoutDateJoined(String roster, String providerNo) {
        return countWithoutDateJoined(WITH_ROSTER, roster, providerNo);
    }

    @Override
    public Long countNotRosteredWithoutDateJoined(String roster, String providerNo) {
        return countWithoutDateJoined(WITHOUT_ROSTER, roster, providerNo);
    }

    private Long countWithoutDateJoined(String rosterCondition, String roster, String providerNo) {
        // The report's age limits, so that both figures speak of the same patients.
        Query query = entityManager.createQuery(ACTIVE_PATIENTS + rosterCondition // NOSONAR java:S2077 - only fixed texts of this class; every value is bound
                + "and x.age >= 0 and x.age <= 200 and x.dateJoined is null");
        query.setParameter("roster", roster);
        query.setParameter("providerNo", providerNo);
        return (Long) query.getSingleResult();
    }
}
