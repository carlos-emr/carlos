/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.AbstractModel;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Repository("oscarLogDao")
public class OscarLogDaoImpl extends AbstractDaoImpl<OscarLog> implements OscarLogDao {

    private static final Logger logger = MiscUtils.getLogger();

    /** Ids per query in {@link #findReadContentIds}. */
    static final int READ_BATCH = 500;

    /**
     * Leaves the audit rows of refused attempts ({@code LogConst.NORIGHT}) out of the recent-patient
     * lists. Such a row names the patient so the refusal can be found from the chart, but being
     * refused is not having opened the record: counting it would put a patient the provider may not
     * open into that provider's "recent patients" (and fail the lists that then load each patient).
     */
    private static final String NOT_A_REFUSAL = " and (l.action is null or l.action <> 'no right')";

    /** Recently opened, live, unmerged patients for a provider (?1), latest access first. */
    private static final String RECENT_PATIENTS = "select l.demographicId from OscarLog l"
            + " where l.providerNo = ?1 and l.demographicId > 0" + NOT_A_REFUSAL
            + " and exists (select d.demographicNo from Demographic d where d.demographicNo = l.demographicId"
            + " and (d.patientStatus is null or d.patientStatus <> 'DE'))"
            + " and not exists (select m.id from DemographicMerged m where m.demographicNo = l.demographicId and m.deleted = 0)"
            + " group by l.demographicId order by max(l.created) desc, l.demographicId";

    /** As {@link #RECENT_PATIENTS}, leaving out the patients in the bound set (?2) the caller may not open. */
    private static final String RECENT_PATIENTS_EXCEPT_DENIED = "select l.demographicId from OscarLog l"
            + " where l.providerNo = ?1 and l.demographicId > 0" + NOT_A_REFUSAL
            + " and exists (select d.demographicNo from Demographic d where d.demographicNo = l.demographicId"
            + " and (d.patientStatus is null or d.patientStatus <> 'DE'))"
            + " and not exists (select m.id from DemographicMerged m where m.demographicNo = l.demographicId and m.deleted = 0)"
            + " and l.demographicId not in (?2)"
            + " group by l.demographicId order by max(l.created) desc, l.demographicId";

    public OscarLogDaoImpl() {
        super(OscarLog.class);
    }

    // REQUIRES_NEW suspends the caller's transaction, if any, and inserts on a connection of its own.
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistInNewTransaction(OscarLog oscarLog) {
        entityManager.persist(oscarLog);
    }

    @Override
    public void persistBatch(List<OscarLog> oscarLogs) {
        if (oscarLogs == null || oscarLogs.isEmpty()) {
            return;
        }
        for (OscarLog oscarLog : oscarLogs) {
            entityManager.persist(oscarLog);
        }
    }

    // One REQUIRES_NEW transaction for the full batch collapses N checkouts and N commit fsyncs into one.
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void persistBatchInNewTransaction(List<OscarLog> oscarLogs) {
        if (oscarLogs == null || oscarLogs.isEmpty()) {
            return;
        }
        for (OscarLog oscarLog : oscarLogs) {
            entityManager.persist(oscarLog);
        }
    }

    @Override
    public List<OscarLog> findByDemographicId(Integer demographicId) {

        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.demographicId=?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, demographicId);

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();

        return (results);
    }

    @Override
    public List<OscarLog> findByProviderNo(String providerNo) {

        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.providerNo=?1 order by x.created";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, providerNo);

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();

        return (results);
    }

    @Override
    public java.util.Set<String> findReadContentIds(String providerNo, String content, java.util.Collection<String> contentIds) {
        java.util.Set<String> read = new java.util.HashSet<>();
        List<String> ids = contentIds == null ? List.of()
                : contentIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        // The same match as hasRead, for a batch of ids at a time (a bound list stays well within
        // the database's placeholder limit).
        for (int from = 0; from < ids.size(); from += READ_BATCH) {
            Query query = entityManager.createQuery("select distinct x.contentId from " + modelClass.getSimpleName()
                    + " x where x.action = 'read' and x.providerNo = ?1 and x.content = ?2 and x.contentId in ?3");
            query.setParameter(1, providerNo);
            query.setParameter(2, content);
            query.setParameter(3, ids.subList(from, Math.min(ids.size(), from + READ_BATCH)));
            @SuppressWarnings("unchecked")
            List<String> found = query.getResultList();
            read.addAll(found);
        }
        // The database may match an id stored in another case (as hasRead's comparison does), so
        // answer with the ids as they were given: a caller looks its own ids up in the result.
        java.util.Set<String> matched = new java.util.TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        matched.addAll(read);
        java.util.Set<String> answer = new java.util.HashSet<>();
        for (String id : ids) {
            if (matched.contains(id)) {
                answer.add(id);
            }
        }
        return answer;
    }

    @Override
    public boolean hasRead(String providerNo, String content, String contentId) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.action = 'read' and  x.providerNo=?1 and x.content = ?2 and x.contentId = ?3";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, providerNo);
        query.setParameter(2, content);
        query.setParameter(3, contentId);

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();
        if (results.size() == 0) {
            return false;
        }

        return true;
    }

    @Override
    public List<OscarLog> findByActionAndData(String action, String data) {
        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.action = ?1 and x.data = ?2 order by x.created DESC";
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, action);
        query.setParameter(2, data);

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();

        return results;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    @Override
    public List<OscarLog> findByAction(String action, int start, int length, String orderBy, String orderByDirection) {
        if (!"asc".equalsIgnoreCase(orderByDirection) && !"desc".equalsIgnoreCase(orderByDirection)) {
            return new ArrayList<OscarLog>();
        }
        if (!"id".equals(orderBy) && !"created".equals(orderBy) && !"providerNo".equals(orderBy)
                && !"action".equals(orderBy) && !"content".equals(orderBy) &&
                !"contentId".equals(orderBy) && !"ip".equals(orderBy) && !"demographicId".equals(orderBy)
                && !"data".equals(orderBy) && !"securityId".equals(orderBy)) {
            return new ArrayList<OscarLog>();
        }

        String sqlCommand = "select x from " + modelClass.getSimpleName() + " x where x.action = ?1 order by x."
                + orderBy + " " + orderByDirection;
        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, action);
        query.setFirstResult(start);
        query.setMaxResults(length);

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();

        return results;
    }

    @Override
    public List<Integer> getDemographicIdsOpenedSinceTime(Date value) {
        String sqlCommand = "select distinct x.demographicId from " + modelClass.getSimpleName() + " x where x.created >= ?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, value);

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();
        results.removeAll(Collections.singleton(null));

        return (results);
    }

    /** {@inheritDoc} */
    @Override
    public List<Integer> getRecentDemographicsAccessedByProvider(String providerNo, int startPosition,
                                                                 int itemsToReturn) {
        return getRecentDemographicsAccessedByProvider(providerNo, startPosition, itemsToReturn, java.util.Set.of());
    }

    @Override
    public List<Integer> getRecentDemographicsAccessedByProvider(String providerNo, int startPosition,
            int itemsToReturn, java.util.Set<Integer> deniedPatients) {
        // Audit history outlives deleted/merged patient rows. Exclude missing
        // and soft-deleted patients before pagination so a stale ID neither breaks
        // the picker nor hides the next available patient. Group by latest access.
        var query = deniedPatients.isEmpty()
                ? entityManager.createQuery(RECENT_PATIENTS, Integer.class)
                : entityManager.createQuery(RECENT_PATIENTS_EXCEPT_DENIED, Integer.class);
        query.setParameter(1, providerNo);
        if (!deniedPatients.isEmpty()) query.setParameter(2, deniedPatients);
        query.setFirstResult(startPosition);
        setLimit(query, itemsToReturn);
        return query.getResultList();
    }

    /**
     * @param providerNo
     * @param startPosition
     * @param itemsToReturn
     * @return List of Object array [demographicId (Integer), lastDateViewed Date]
     */
    @Override
    public List<Object[]> getRecentDemographicsViewedByProvider(String providerNo, int startPosition,
                                                                int itemsToReturn) {
        String sqlCommand = "select l.demographicId,MAX(l.created) as dt from " + modelClass.getSimpleName() + " l where l.providerNo = ?1 and l.demographicId is not null and l.demographicId != -1" + NOT_A_REFUSAL + " group by l.demographicId order by MAX(l.created) desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, providerNo);
        query.setFirstResult(startPosition);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Object[]> results = query.getResultList();

        return (results);
    }

    /**
     * @param providerNo
     * @param startPosition
     * @param itemsToReturn
     * @return List of Object array [demographicId (Integer), lastDateViewed Date]
     */
    @Override
    public List<Object[]> getRecentDemographicsViewedByProviderAfterDateIncluded(String providerNo, Date date,
                                                                                 int startPosition, int itemsToReturn) {
        String sqlCommand = "select l.demographicId,MAX(l.created) as dt from " + modelClass.getSimpleName() + " l where l.providerNo = ?1 and l.created >= ?2 and l.demographicId is not null and l.demographicId != -1" + NOT_A_REFUSAL + " group by l.demographicId order by MAX(l.created) desc";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, providerNo);
        query.setParameter(2, date);
        query.setFirstResult(startPosition);
        setLimit(query, itemsToReturn);

        @SuppressWarnings("unchecked")
        List<Object[]> results = query.getResultList();

        return (results);
    }

    @Override
    public List<OscarLog> findForReport(Date startDate, Date endDateExclusive, String content, String providerNo,
                                        List<String> siteProviderNos) {
        if (siteProviderNos != null && siteProviderNos.isEmpty()) {
            return Collections.emptyList();
        }

        // Native SQL preserves the FORCE INDEX (datetime) hint inherited from the previous JDBC
        // implementation. The composite index datetime(dateTime, provider_no) covers the
        // date-range and provider predicates; without the hint MariaDB may choose
        // provider_noIndex and sort, which regresses on large production audit-log tables.
        // H2 (used in tests) does not recognise FORCE INDEX even in MySQL compatibility mode,
        // so the hint is only emitted against MySQL/MariaDB connections.
        //
        // When a specific provider is supplied the caller (LogReport2Action) has already verified
        // that it falls within the site-allowed set, so the provider_no IN (?4) clause would be
        // redundant and is omitted.
        String fromClause = isMySqlFamilyDatabase()
                ? "from log force index (datetime)"
                : "from log";

        String sql;
        if (providerNo != null) {
            sql = "select * " + fromClause + " where dateTime < ?1 and dateTime >= ?2 and content like ?3 and provider_no = ?4 order by dateTime desc";
        } else if (siteProviderNos != null) {
            sql = "select * " + fromClause + " where dateTime < ?1 and dateTime >= ?2 and content like ?3 and provider_no in (?4) order by dateTime desc";
        } else {
            sql = "select * " + fromClause + " where dateTime < ?1 and dateTime >= ?2 and content like ?3 order by dateTime desc";
        }

        Query query = entityManager.createNativeQuery(sql, OscarLog.class);
        query.setParameter(1, endDateExclusive);
        query.setParameter(2, startDate);
        query.setParameter(3, content);

        if (providerNo != null) {
            query.setParameter(4, providerNo);
        } else if (siteProviderNos != null) {
            query.setParameter(4, siteProviderNos);
        }

        @SuppressWarnings("unchecked")
        List<OscarLog> results = query.getResultList();

        return results;
    }

    private Boolean mysqlFamilyCache;

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean isMySqlFamilyDatabase() {
        if (mysqlFamilyCache != null) {
            return mysqlFamilyCache;
        }
        try {
            String product = entityManager.unwrap(org.hibernate.Session.class)
                    .doReturningWork(connection -> connection.getMetaData().getDatabaseProductName());
            mysqlFamilyCache = product != null
                    && (product.equalsIgnoreCase("MySQL") || product.equalsIgnoreCase("MariaDB"));
            return mysqlFamilyCache;
        } catch (PersistenceException e) {
            logger.warn("Unable to determine database product for OscarLog query selection; using portable log table", e);
            mysqlFamilyCache = false;
            return mysqlFamilyCache;
        }
    }

    /*
     * Warning. Don't use this. It's only for the log purging feature.
     */
    @Override
    public int purgeLogEntries(Date maxDateToRemove) {
        String sqlCommand = "delete from " + modelClass.getSimpleName() + " WHERE created <= ?1";

        Query query = entityManager.createQuery(sqlCommand);
        query.setParameter(1, maxDateToRemove);
        int ret = query.executeUpdate();

        return ret;

    }

    @Override
    public void remove(AbstractModel<?> o) {
        throw new SecurityException("Cannot remove audit log entries!");
    }

    @Override
    public boolean remove(Object id) {
        throw new SecurityException("Cannot remove audit log entries!");
    }

}
