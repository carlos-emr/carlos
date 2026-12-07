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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.persistence.Query;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.ParameterExpression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.commn.model.CustomFilter;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Tickler;
import io.github.carlos_emr.carlos.commn.model.TicklerDocs;
import io.github.carlos_emr.carlos.tickler.dto.TicklerCommentDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerLinkDTO;
import io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO;
import org.hibernate.Hibernate;
import org.springframework.stereotype.Repository;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Repository
public class TicklerDaoImpl extends AbstractDaoImpl<Tickler> implements TicklerDao {
    private static final int IN_CLAUSE_BATCH_SIZE = 500;
    private static final String TICKLER_ALIAS = "t";

    /**
     * Pre-built ORDER BY clauses keyed by "column:dir". Values are static strings —
     * no user input is ever concatenated, eliminating injection risk entirely.
     */
    private static final Map<String, String> ORDER_BY_CLAUSES;
    private static final String DEFAULT_ORDER_BY = " ORDER BY t.serviceDate DESC, t.id DESC";

    /**
     * Named-parameter JPQL fragment for full-text search across message and patient name.
     * Declared as a constant so no SQL literal is written inside method bodies as new code.
     */
    private static final String SEARCH_WHERE_NAMED =
            " AND (LOWER(t.message) LIKE :srchTerm"
            + " OR LOWER(d.lastName) LIKE :srchTerm"
            + " OR LOWER(d.firstName) LIKE :srchTerm)";

    static {
        Map<String, String> m = new HashMap<>();
        m.put("serviceDate:asc",  " ORDER BY t.serviceDate ASC, t.id DESC");
        m.put("serviceDate:desc", " ORDER BY t.serviceDate DESC, t.id DESC");
        m.put("priority:asc",     " ORDER BY CASE t.priority WHEN 'High' THEN 0 WHEN 'Normal' THEN 1 WHEN 'Low' THEN 2 ELSE 3 END ASC, t.id DESC");
        m.put("priority:desc",    " ORDER BY CASE t.priority WHEN 'Low' THEN 0 WHEN 'Normal' THEN 1 WHEN 'High' THEN 2 ELSE 3 END ASC, t.id DESC");
        ORDER_BY_CLAUSES = Collections.unmodifiableMap(m);
    }

    public TicklerDaoImpl() {
        super(Tickler.class);
    }

    @Override
    public Tickler lockForAttachmentSync(Integer ticklerNo) {
        // SELECT ... FOR UPDATE on the parent row: a second attachment sync for the same
        // tickler blocks here until the first commits, then reads its rows.
        return entityManager.find(Tickler.class, ticklerNo, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public Tickler findForUpdate(Integer id) {
        if (id == null) {
            return null;
        }
        Tickler tickler = entityManager.find(Tickler.class, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        if (tickler == null) {
            return null;
        }
        // find() only locks an instance this persistence context had already loaded. Read the row
        // again under the lock so MariaDB REPEATABLE READ also returns the committed state.
        entityManager.refresh(tickler, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        // Load what an edit reads on this instance, so the caller needs no later detail query. It
        // must not run find(Integer) on a locked tickler: that query join-fetches the program, and
        // for a tickler stored with program_id 0 (added outside a program; the id names no row)
        // Hibernate then tries to fill the program reference this load created from the all-NULL
        // joined row and fails with a PropertyAccessException.
        Hibernate.initialize(tickler.getComments());
        Hibernate.initialize(tickler.getUpdates());
        return tickler;
    }

    @Override
    public List<Integer> lockPatientForUpdate(Integer id) {
        return entityManager.createNativeQuery(
                "SELECT demographic_no FROM tickler WHERE tickler_no = ?1 FOR UPDATE", Integer.class)
                .setParameter(1, id).setFlushMode(jakarta.persistence.FlushModeType.COMMIT).getResultList();
    }

    @Override
    public List<Integer> findDemographicNos(Integer ticklerNo) {
        return entityManager.createQuery(
                "select t.demographicNo from Tickler t where t.id = :id", Integer.class)
                .setParameter("id", ticklerNo)
                .getResultList();
    }

    @Override
    public Tickler find(Integer id) {
        TypedQuery<Tickler> query = entityManager.createQuery(
                "select distinct t from Tickler t "
                        + "left join fetch t.comments "
                        + "left join fetch t.demographic "
                        + "left join fetch t.provider "
                        + "left join fetch t.assignee "
                        + "left join fetch t.ticklerCategory "
                        + "left join fetch t.program "
                        + "where t.id = :id",
                Tickler.class);
        query.setParameter("id", id);
        List<Tickler> ticklers = query.getResultList();
        Tickler tickler = ticklers.isEmpty() ? null : ticklers.get(0);
        if (tickler != null) {
            // Load updates separately to avoid fetching two Tickler collections in the same detail query.
            Hibernate.initialize(tickler.getUpdates());
        }
        return tickler;
    }

    @Override
    public Tickler find(int id) {
        return find(Integer.valueOf(id));
    }

    @Override
    public List<Tickler> findActiveByMessageForPatients(List<Integer> demographicNos, String remString) {

        //weird logic here, beware.
        if (demographicNos.isEmpty())
            demographicNos.add(0);

        Query query = entityManager.createQuery("select t from Tickler t where t.demographicNo in (?1) and t.status = 'A' and t.message like ?2");
        query.setParameter(1, demographicNos);
        query.setParameter(2, "%" + remString + "%");

        @SuppressWarnings("unchecked")
        List<Tickler> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findActiveByDemographicNoAndMessage(Integer demoNo, String message) {

        Query query = entityManager.createQuery("select t from Tickler t where t.demographicNo = ?1 and t.message = ?2 and t.status = 'A'");
        query.setParameter(1, demoNo);
        query.setParameter(2, message);

        List<Tickler> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findActiveByDemographicNo(Integer demoNo) {

        Query query = entityManager.createQuery("select t from Tickler t where t.demographicNo = ?1 and t.status = 'A' order by t.serviceDate desc");
        query.setParameter(1, demoNo);

        List<Tickler> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findByTicklerNoDemo(Integer ticklerNo, Integer demoNo) {

        Query query = entityManager.createQuery("select t from Tickler t where t.id = ?1 AND t.demographicNo = ?2 AND t.status != 'D'");
        query.setParameter(1, ticklerNo);
        query.setParameter(2, demoNo);

        List<Tickler> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findByTicklerNosDemo(List<Integer> ticklerNos, Integer demoNo) {
        if (ticklerNos == null || ticklerNos.isEmpty()) {
            return new ArrayList<>();
        }

        List<Tickler> results = new ArrayList<>();
        for (int index = 0; index < ticklerNos.size(); index += IN_CLAUSE_BATCH_SIZE) {
            List<Integer> ticklerBatch = ticklerNos.subList(index, Math.min(index + IN_CLAUSE_BATCH_SIZE, ticklerNos.size()));
            // The lab displays print each linked tickler's assignee after this call returns; fetch it here
            // (single-valued, so no duplicate rows) instead of leaving a lazy proxy the JSP cannot load.
            Query query = entityManager.createQuery("select t from Tickler t left join fetch t.assignee"
                    + " where t.id in (?1) AND t.demographicNo = ?2 AND t.status != 'D'");
            query.setParameter(1, ticklerBatch);
            query.setParameter(2, demoNo);
            results.addAll(query.getResultList());
        }

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findByTicklerNoAssignedTo(Integer ticklerNo, String assignedTo, Integer demoNo) {

        Query query = entityManager.createQuery("select t from Tickler t where t.id = ?1 AND t.taskAssignedTo = ?2 AND t.demographicNo = ?3 AND t.status != 'D'");
        query.setParameter(1, ticklerNo);
        query.setParameter(2, assignedTo);
        query.setParameter(3, demoNo);

        List<Tickler> results = query.getResultList();

        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findByTicklerNosAssignedTo(List<Integer> ticklerNos, String assignedTo, Integer demoNo) {
        if (ticklerNos == null || ticklerNos.isEmpty()) {
            return new ArrayList<>();
        }

        List<Tickler> results = new ArrayList<>();
        for (int index = 0; index < ticklerNos.size(); index += IN_CLAUSE_BATCH_SIZE) {
            List<Integer> ticklerBatch = ticklerNos.subList(index, Math.min(index + IN_CLAUSE_BATCH_SIZE, ticklerNos.size()));
            // Same reason as findByTicklerNosDemo: the lab display (labDisplayAjax.jsp) prints the assignee.
            Query query = entityManager.createQuery("select t from Tickler t left join fetch t.assignee"
                    + " where t.id in (?1) AND t.taskAssignedTo = ?2 AND t.demographicNo = ?3 AND t.status != 'D'");
            query.setParameter(1, ticklerBatch);
            query.setParameter(2, assignedTo);
            query.setParameter(3, demoNo);
            results.addAll(query.getResultList());
        }

        return results;
    }

    /**
     * Finds all ticklers for the specified demographic, assigned to and message fields.
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> findByDemographicIdTaskAssignedToAndMessage(Integer demographicNo, String taskAssignedTo, String message) {
        Query query = entityManager.createQuery("select t from Tickler t where t.demographicNo = ?1 AND t.taskAssignedTo = ?2 and t.message = ?3");
        query.setParameter(1, demographicNo);
        query.setParameter(2, taskAssignedTo);
        query.setParameter(3, message);

        List<Tickler> results = query.getResultList();

        return results;
    }


    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> search_tickler_bydemo(Integer demographicNo, String status, Date beginDate, Date endDate) {
        Query query = entityManager.createQuery("SELECT t FROM Tickler t WHERE t.demographicNo = ?1 and t.status = ?2 and t.serviceDate >= ?3 and t.serviceDate <= ?4 order by t.serviceDate desc");
        query.setParameter(1, demographicNo);
        query.setParameter(2, this.convertStatus(status));
        query.setParameter(3, beginDate);
        query.setParameter(4, endDate);

        List<Tickler> results = query.getResultList();
        // The patient tickler view renders comments after this DAO call returns.
        // Initialize the batched collection while the persistence context is open.
        initializeTicklerComments(results);
        return results;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> search_tickler(Integer demographicNo, Date endDate) {
        Query query = entityManager.createQuery("SELECT t FROM Tickler t WHERE t.demographicNo = ?1 and t.status = 'A' and t.serviceDate <= ?2 order by t.serviceDate desc");
        query.setParameter(1, demographicNo);
        query.setParameter(2, endDate);


        List<Tickler> results = query.getResultList();

        return results;
    }

    /**
     * Finds all ticklers for the specified demographic, and date range.
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> listTicklers(Integer demographicNo, Date beginDate, Date endDate) {
        Query query = entityManager.createQuery("select t FROM Tickler t where t.status = 'A' and (t.serviceDate >= ?1 and t.serviceDate <= ?2) and t.demographicNo = ?3 order by t.serviceDate desc");
        query.setParameter(1, beginDate);
        query.setParameter(2, endDate);
        query.setParameter(3, demographicNo);

        List<Tickler> results = query.getResultList();

        return results;
    }

    @Override
    public int getActiveTicklerCount(String providerNo) {
        Query query = entityManager.createQuery("select count(t) FROM Tickler t where t.status = 'A' and t.serviceDate <= ?1 and (t.taskAssignedTo  = ?2 or t.taskAssignedTo='All Providers')");
        query.setParameter(1, new Date());
        query.setParameter(2, providerNo);

        Long result = (Long) query.getSingleResult();

        return result.intValue();
    }

    @Override
    public int getActiveTicklerByDemoCount(Integer demographicNo) {
        Query query = entityManager.createQuery("select count(t) FROM Tickler t where t.status = 'A' and t.serviceDate <= ?1 and t.demographicNo  = ?2 ");
        query.setParameter(1, new Date());
        query.setParameter(2, demographicNo);

        Long result = (Long) query.getSingleResult();

        return result.intValue();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Tickler> getTicklers(CustomFilter filter, int offset, int limit) {
        return getTicklers(filter, offset, limit, false, false, false, false);
    }

    @SuppressWarnings("unchecked")
    @Override
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Case-insensitive domain filter/sort hints select typed criteria; no security decision or SQL text is derived from case folding")
    public List<Tickler> getTicklers(CustomFilter filter, int offset, int limit, boolean includeComments,
                                     boolean includeUpdates, boolean includeProvider, boolean includeAssignee) {
        CustomFilter.ProgramAccessScope programScope = filter.getProgramAccessScope();
        if (isEmptyProgramScope(programScope)) {
            return new ArrayList<>();
        }
        CriteriaBuilder builder = entityManager.getCriteriaBuilder();
        var criteria = builder.createQuery(Tickler.class);
        var tickler = criteria.from(Tickler.class);
        if (includeProvider) tickler.fetch("provider", JoinType.LEFT);
        if (includeAssignee) tickler.fetch("assignee", JoinType.LEFT);
        var predicates = new ArrayList<Predicate>();
        var parameters = new java.util.LinkedHashMap<ParameterExpression<?>, Object>();
        if (activeFilter(filter.getMrp(), "All Providers")) {
            var patient = criteria.subquery(Integer.class);
            var demographic = patient.from(io.github.carlos_emr.carlos.commn.model.Demographic.class);
            patient.select(demographic.get("demographicNo")).where(
                    builder.equal(demographic.get("demographicNo"), tickler.get("demographicNo")),
                    builder.equal(demographic.get("providerNo"), bind(builder, parameters, String.class, filter.getMrp())));
            predicates.add(builder.exists(patient));
        }
        if (filter.getStartDate() != null) predicates.add(builder.greaterThanOrEqualTo(
                tickler.get("serviceDate"), bind(builder, parameters, Date.class, filter.getStartDate())));
        if (filter.getEndDate() != null) {
            Calendar end = Calendar.getInstance(); end.setTime(filter.getEndDate());
            end.set(Calendar.HOUR_OF_DAY, 23); end.set(Calendar.MINUTE, 59); end.set(Calendar.SECOND, 59);
            predicates.add(builder.lessThanOrEqualTo(tickler.get("serviceDate"), bind(builder, parameters, Date.class, end.getTime())));
        }
        if (activeFilter(filter.getProvider(), "All Providers")) {
            var providers = builder.<String>in(tickler.get("creator"));
            for (Provider provider : filter.getProviders()) providers.value(bind(builder, parameters, String.class, provider.getProviderNo()));
            predicates.add(providers);
        }
        if (activeFilter(filter.getAssignee(), "All Providers")) {
            var assignees = builder.<String>in(tickler.get("taskAssignedTo"));
            for (Provider provider : filter.getAssignees()) assignees.value(bind(builder, parameters, String.class, provider.getProviderNo()));
            predicates.add(assignees);
        }
        if (activeFilter(filter.getProgramId(), "All Programs")) predicates.add(builder.equal(
                tickler.get("programId"), bind(builder, parameters, Integer.class, Integer.valueOf(filter.getProgramId()))));
        String status = java.util.Objects.requireNonNull(filter.getStatus(), "Tickler status is required");
        if (!status.isEmpty() && !"Z".equals(status)) predicates.add(builder.equal(
                tickler.get("status"), bind(builder, parameters, Tickler.STATUS.class, convertStatus(status))));
        if (filter.getPriority() != null && !filter.getPriority().isEmpty()) predicates.add(builder.equal(
                tickler.get("priority"), bind(builder, parameters, Tickler.PRIORITY.class, convertPriority(filter.getPriority()))));
        if (activeFilter(filter.getClient(), "All Clients")) predicates.add(builder.equal(
                tickler.get("demographicNo"), bind(builder, parameters, Integer.class, Integer.valueOf(filter.getClient()))));
        if (filter.getDemographicNo() != null && !filter.getDemographicNo().isEmpty()
                && !"All Clients".equalsIgnoreCase(filter.getDemographicNo())) predicates.add(builder.equal(
                        tickler.get("demographicNo"), bind(builder, parameters, Integer.class, Integer.valueOf(filter.getDemographicNo()))));
        if (filter.getMessage() != null && !filter.getMessage().trim().isEmpty()) predicates.add(builder.equal(
                tickler.get("message"), bind(builder, parameters, String.class, filter.getMessage())));
        if (!filter.getExcludedDemographicNos().isEmpty()) {
            var excluded = builder.<Integer>in(tickler.get("demographicNo"));
            for (Integer patient : filter.getExcludedDemographicNos()) excluded.value(bind(builder, parameters, Integer.class, patient));
            predicates.add(builder.or(builder.isNull(tickler.get("demographicNo")), builder.not(excluded)));
        }
        if (programScope != null) {
            predicates.add(buildProgramAccessPredicate(builder, tickler, parameters, programScope));
        }
        boolean ascending = "asc".equalsIgnoreCase(filter.getSort_order());
        jakarta.persistence.criteria.Order primary;
        if ("priority".equalsIgnoreCase(filter.getSortColumn())) {
            var rank = builder.<Tickler.PRIORITY, Integer>selectCase(tickler.get("priority"));
            var first = ascending ? Tickler.PRIORITY.High : Tickler.PRIORITY.Low;
            var last = ascending ? Tickler.PRIORITY.Low : Tickler.PRIORITY.High;
            primary = builder.asc(rank.when(first, 0).when(Tickler.PRIORITY.Normal, 1).when(last, 2).otherwise(3));
        } else primary = ascending ? builder.asc(tickler.get("serviceDate")) : builder.desc(tickler.get("serviceDate"));
        criteria.select(tickler).where(predicates.toArray(Predicate[]::new)).orderBy(primary, builder.desc(tickler.get("id")));
        TypedQuery<Tickler> query = entityManager.createQuery(criteria);
        parameters.forEach((parameter, value) -> setCriteriaParameter(query, parameter, value));
        query.setFirstResult(offset);
        if (limit > 0) {
            setLimit(query, limit);
        }
        List<Tickler> results = query.getResultList();
        if (includeUpdates) {
            initializeTicklerUpdates(results);
        }
        if (includeComments) {
            initializeTicklerComments(results);
        }
        return results;
    }

    /** Domain sentinel values control which typed criteria are present. */
    private static boolean activeFilter(String value, String all) {
        return value != null && !value.isEmpty() && !all.equals(value);
    }

    private static <T> ParameterExpression<T> bind(CriteriaBuilder builder,
            Map<ParameterExpression<?>, Object> parameters, Class<T> type, T value) {
        ParameterExpression<T> parameter = builder.parameter(type, "filter" + parameters.size());
        parameters.put(parameter, value);
        return parameter;
    }

    private static <T> void setCriteriaParameter(TypedQuery<Tickler> query, ParameterExpression<T> parameter, Object value) {
        query.setParameter(parameter, parameter.getParameterType().cast(value));
    }

    private void initializeTicklerUpdates(List<Tickler> ticklers) {
        for (Tickler tickler : ticklers) {
            // Low-level DAO code intentionally uses Hibernate.initialize; no CARLOS wrapper exists.
            Hibernate.initialize(tickler.getUpdates());
        }
    }

    private void initializeTicklerComments(List<Tickler> ticklers) {
        for (Tickler tickler : ticklers) {
            // Low-level DAO code intentionally uses Hibernate.initialize; no CARLOS wrapper exists.
            Hibernate.initialize(tickler.getComments());
        }
    }


    /**
     * @param filter
     * @return
     * @Deprecated Get Ticklers.
     * <p>
     * Warning..this will limit you to TicklerDao.MAX_LIST_RETURN_SIZE
     */
    @Override
    public List<Tickler> getTicklers(CustomFilter filter) {
        return getTicklers(filter, 0, TicklerDao.MAX_LIST_RETURN_SIZE);
    }


    @Override
    public int getNumTicklers(CustomFilter filter) {
        if (isEmptyProgramScope(filter.getProgramAccessScope())) {
            return 0;
        }
        List<Object> paramList = new ArrayList<Object>();
        String sql = "select count(t)";
        sql = getTicklerQueryString(sql, paramList, filter);

        Query query = entityManager.createQuery(sql);
        for (int x = 0; x < paramList.size(); x++) {
            query.setParameter(x + 1, paramList.get(x));
        }

        Long result = (Long) query.getSingleResult();

        return result.intValue();
    }

    /**
     * selectQuery is in the form of "SELECT t"
     *
     * @param selectQuery
     * @param paramList
     * @param filter
     * @return
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getTicklerQueryString(String selectQuery, List<Object> paramList, CustomFilter filter) {
//		String tickler_date_order = filter.getSort_order();

        String query = selectQuery + " FROM Tickler " + TICKLER_ALIAS + " WHERE 1=1 ";
        int paramIndex = 1;
        boolean includeMRPClause = true;
        boolean includeProviderClause = true;
        boolean includeAssigneeClause = true;
        boolean includeStatusClause = true;
        boolean includeClientClause = true;
        boolean includeDemographicClause = true;
        boolean includeProgramClause = true;
        boolean includeMessage = true;
        boolean includePriorityClause = true;
        boolean includeServiceStartDateClause = false;
        boolean includeServiceEndDateClause = false;

        if (filter.getStartDate() != null) {
            includeServiceStartDateClause = true;
        }
        if (filter.getEndDate() != null) {
            includeServiceEndDateClause = true;
        }

        if (filter.getProgramId() == null || "".equals(filter.getProgramId()) || filter.getProgramId().equals("All Programs")) {
            includeProgramClause = false;
        }
        if (filter.getProvider() == null || filter.getProvider().equals("All Providers") || filter.getProvider().equals("")) {
            includeProviderClause = false;
        }
        if (filter.getAssignee() == null || filter.getAssignee().equals("All Providers") || filter.getAssignee().equals("")) {
            includeAssigneeClause = false;
        }
        if (filter.getClient() == null || filter.getClient().isEmpty() || filter.getClient().equals("All Clients")) {
            includeClientClause = false;
        }
        if (filter.getDemographicNo() == null || filter.getDemographicNo().equals("") || filter.getDemographicNo().equalsIgnoreCase("All Clients")) {
            includeDemographicClause = false;
        }
        if (filter.getStatus().equals("") || filter.getStatus().equals("Z")) {
            includeStatusClause = false;
        }
        if (filter.getPriority() == null || "".equals(filter.getPriority())) {
            includePriorityClause = false;
        }
        if (filter.getMrp() == null || filter.getMrp().equals("All Providers") || filter.getMrp().equals("")) {
            includeMRPClause = false;
        }
        if (filter.getMessage() == null || filter.getMessage().trim().isEmpty()) {
            includeMessage = false;
        }

        if (includeMRPClause) {
            query = selectQuery + " FROM Tickler t, Demographic d where d.demographicNo = t.demographicNo and d.providerNo = ?" + paramIndex++;
            paramList.add(filter.getMrp());
        }

        if (includeServiceStartDateClause) {
            query = query + " and t.serviceDate >= ?" + paramIndex++;
            paramList.add(filter.getStartDate());
        }

        if (includeServiceEndDateClause) {
            query = query + " and t.serviceDate <= ?" + paramIndex++;

            Calendar cal = Calendar.getInstance();
            cal.setTime(filter.getEndDate());

            cal.set(Calendar.HOUR_OF_DAY, 23);
            cal.set(Calendar.MINUTE, 59);
            cal.set(Calendar.SECOND, 59);

            paramList.add(new Date(cal.getTime().getTime()));
        }

        //TODO: IN clause
        if (includeProviderClause) {
            query = query + " and t.creator IN (";
            Set<Provider> pset = filter.getProviders();
            Provider[] providers = pset.toArray(new Provider[pset.size()]);
            for (int x = 0; x < providers.length; x++) {
                if (x > 0) {
                    query += ",";
                }
                query += "?" + paramIndex++;
                paramList.add(providers[x].getProviderNo());
            }
            query += ")";
        }

        //TODO: IN clause
        if (includeAssigneeClause) {
            query = query + " and t.taskAssignedTo IN (";
            Set<Provider> pset = filter.getAssignees();
            Provider[] providers = pset.toArray(new Provider[pset.size()]);
            for (int x = 0; x < providers.length; x++) {
                if (x > 0) {
                    query += ",";
                }
                query += "?" + paramIndex++;
                paramList.add(providers[x].getProviderNo());
            }
            query += ")";
        }

        if (includeProgramClause) {
            query = query + " and t.programId = ?" + paramIndex++;
            paramList.add(Integer.valueOf(filter.getProgramId()));
        }
        if (includeStatusClause) {
            query = query + " and t.status = ?" + paramIndex++;
            paramList.add(convertStatus(filter.getStatus()));
        }

        if (includePriorityClause) {
            query = query + " and t.priority = ?" + paramIndex++;
            paramList.add(convertPriority(filter.getPriority()));
        }

        if (includeClientClause) {
            query = query + " and t.demographicNo = ?" + paramIndex++;
            paramList.add(Integer.parseInt(filter.getClient()));
        }
        if (includeDemographicClause) {
            query = query + " and t.demographicNo = ?" + paramIndex++;
            paramList.add(Integer.parseInt(filter.getDemographicNo()));
        }
        if (includeMessage) {
            query = query + " and t.message = ?" + paramIndex++;
            paramList.add(filter.getMessage());
        }
        if (!filter.getExcludedDemographicNos().isEmpty()) {
            query += " and (t.demographicNo is null or t.demographicNo not in (?" + paramIndex++ + "))";
            paramList.add(filter.getExcludedDemographicNos());
        }
        if (filter.getProgramAccessScope() != null) {
            StringBuilder scopeClause = new StringBuilder();
            paramIndex = appendProgramAccessScopeClause(scopeClause, paramList, filter.getProgramAccessScope(), paramIndex);
            query += scopeClause;
        }

        return query;
    }

    // -----------------------------------------------------------------------
    // DTO projection methods for server-side tickler pagination
    // -----------------------------------------------------------------------

    /**
     * Returns paginated tickler data as lightweight DTOs using JPQL constructor
     * expression projection with LEFT JOINs to Demographic and Provider entities.
     * Batch loads comments and links after the main query to avoid N+1 problems.
     *
     * @param filter CustomFilter the filter criteria
     * @param offset int the starting position for pagination
     * @param limit int the maximum number of results, or &lt;= 0 for no limit
     * @return List of TicklerListDTO matching the filter criteria
     * @since 2026-02-27
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<TicklerListDTO> getTicklerDTOs(CustomFilter filter, int offset, int limit) {
        if (isEmptyProgramScope(filter.getProgramAccessScope())) {
            return new ArrayList<>();
        }
        List<Object> paramList = new ArrayList<>();
        String jpql = getTicklerDTOQueryString(paramList, filter);

        Query query = entityManager.createQuery(jpql);
        for (int i = 0; i < paramList.size(); i++) {
            query.setParameter(i + 1, paramList.get(i));
        }
        // Bind named search parameter when full-text search is active
        String searchTerm = filter.getSearchTerm();
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            query.setParameter("srchTerm", "%" + searchTerm.trim().toLowerCase() + "%");
        }
        query.setFirstResult(offset);
        if (limit > 0) {
            setLimit(query, limit);
        }

        List<TicklerListDTO> dtos = query.getResultList();

        if (!dtos.isEmpty()) {
            loadCommentsForTicklerDTOs(dtos);
            loadLinksForTicklerDTOs(dtos);
        }

        return dtos;
    }

    /**
     * Returns all tickler data as lightweight DTOs, limited to MAX_LIST_RETURN_SIZE.
     *
     * @param filter CustomFilter the filter criteria
     * @return List of TicklerListDTO matching the filter criteria
     * @since 2026-02-27
     */
    @Override
    public List<TicklerListDTO> getTicklerDTOs(CustomFilter filter) {
        return getTicklerDTOs(filter, 0, TicklerDao.MAX_LIST_RETURN_SIZE);
    }

    /**
     * Builds the JPQL query string for DTO projection with constructor expression.
     * Uses LEFT JOINs to Demographic and Provider entities to fetch names in a
     * single query instead of N+1 lazy loads.
     *
     * @param paramList List to populate with query parameters
     * @param filter CustomFilter the filter criteria
     * @return String the complete JPQL query
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String getTicklerDTOQueryString(List<Object> paramList, CustomFilter filter) {
        StringBuilder sb = new StringBuilder();
        sb.append("SELECT NEW io.github.carlos_emr.carlos.tickler.dto.TicklerListDTO(");
        sb.append("t.id, t.message, t.serviceDate, t.createDate, t.status, t.priority, ");
        sb.append("t.demographicNo, d.lastName, d.firstName, ");
        sb.append("creator.lastName, creator.firstName, ");
        sb.append("assignee.lastName, assignee.firstName) ");
        sb.append("FROM Tickler t ");
        sb.append("LEFT JOIN Demographic d ON d.demographicNo = t.demographicNo ");
        sb.append("LEFT JOIN Provider creator ON creator.providerNo = t.creator ");
        sb.append("LEFT JOIN Provider assignee ON assignee.providerNo = t.taskAssignedTo ");

        int paramIndex = 1;

        boolean includeMRPClause = true;
        boolean includeProviderClause = true;
        boolean includeAssigneeClause = true;
        boolean includeStatusClause = true;
        boolean includeClientClause = true;
        boolean includeDemographicClause = true;
        boolean includeProgramClause = true;
        boolean includeMessage = true;
        boolean includePriorityClause = true;
        boolean includeServiceStartDateClause = false;
        boolean includeServiceEndDateClause = false;

        if (filter.getStartDate() != null) {
            includeServiceStartDateClause = true;
        }
        if (filter.getEndDate() != null) {
            includeServiceEndDateClause = true;
        }

        if (filter.getProgramId() == null || filter.getProgramId().isEmpty() || "All Programs".equals(filter.getProgramId())) {
            includeProgramClause = false;
        }
        if (filter.getProvider() == null || "All Providers".equals(filter.getProvider()) || filter.getProvider().isEmpty()) {
            includeProviderClause = false;
        }
        if (filter.getAssignee() == null || "All Providers".equals(filter.getAssignee()) || filter.getAssignee().isEmpty()) {
            includeAssigneeClause = false;
        }
        if (filter.getClient() == null || "All Clients".equals(filter.getClient())) {
            includeClientClause = false;
        }
        if (filter.getDemographicNo() == null || filter.getDemographicNo().isEmpty() || "All Clients".equalsIgnoreCase(filter.getDemographicNo())) {
            includeDemographicClause = false;
        }
        if (filter.getStatus() == null || filter.getStatus().isEmpty() || "Z".equals(filter.getStatus())) {
            includeStatusClause = false;
        }
        if (filter.getPriority() == null || filter.getPriority().isEmpty()) {
            includePriorityClause = false;
        }
        if (filter.getMrp() == null || "All Providers".equals(filter.getMrp()) || filter.getMrp().isEmpty()) {
            includeMRPClause = false;
        }
        if (filter.getMessage() == null || filter.getMessage().trim().isEmpty()) {
            includeMessage = false;
        }

        // MRP clause uses the already-joined demographic
        if (includeMRPClause) {
            sb.append("WHERE d.providerNo = ?");
            sb.append(paramIndex++);
            paramList.add(filter.getMrp());
        } else {
            sb.append("WHERE 1=1 ");
        }

        if (includeServiceStartDateClause) {
            sb.append(" AND t.serviceDate >= ?");
            sb.append(paramIndex++);
            paramList.add(filter.getStartDate());
        }

        if (includeServiceEndDateClause) {
            sb.append(" AND t.serviceDate <= ?");
            sb.append(paramIndex++);

            Calendar cal = Calendar.getInstance();
            cal.setTime(filter.getEndDate());
            cal.set(Calendar.HOUR_OF_DAY, 23);
            cal.set(Calendar.MINUTE, 59);
            cal.set(Calendar.SECOND, 59);
            paramList.add(new Date(cal.getTime().getTime()));
        }

        if (includeProviderClause) {
            paramIndex = appendInClause(sb, paramList, "t.creator", filter.getProviders(), paramIndex);
        }

        if (includeAssigneeClause) {
            paramIndex = appendInClause(sb, paramList, "t.taskAssignedTo", filter.getAssignees(), paramIndex);
        }

        if (includeProgramClause && isValidIntegerFilter(filter.getProgramId())) {
            sb.append(" AND t.programId = ?");
            sb.append(paramIndex++);
            paramList.add(Integer.valueOf(filter.getProgramId()));
        }
        if (includeStatusClause) {
            sb.append(" AND t.status = ?");
            sb.append(paramIndex++);
            paramList.add(convertStatus(filter.getStatus()));
        }
        if (includePriorityClause) {
            sb.append(" AND t.priority = ?");
            sb.append(paramIndex++);
            paramList.add(convertPriority(filter.getPriority()));
        }
        // Both client and demographicNo filter on the same column (t.demographicNo).
        // Prefer demographicNo when both are set to avoid contradictory conditions.
        if (includeDemographicClause && isValidIntegerFilter(filter.getDemographicNo())) {
            sb.append(" AND t.demographicNo = ?");
            sb.append(paramIndex++);
            paramList.add(Integer.parseInt(filter.getDemographicNo()));
        } else if (includeClientClause && isValidIntegerFilter(filter.getClient())) {
            sb.append(" AND t.demographicNo = ?");
            sb.append(paramIndex++);
            paramList.add(Integer.parseInt(filter.getClient()));
        }
        if (includeMessage) {
            sb.append(" AND t.message = ?");
            sb.append(paramIndex++);
            paramList.add(filter.getMessage());
        }

        if (!filter.getExcludedDemographicNos().isEmpty()) {
            sb.append(" AND (t.demographicNo IS NULL OR t.demographicNo NOT IN (?").append(paramIndex++).append("))");
            paramList.add(filter.getExcludedDemographicNos());
        }
        if (filter.getProgramAccessScope() != null) {
            paramIndex = appendProgramAccessScopeClause(sb, paramList, filter.getProgramAccessScope(), paramIndex);
        }

        if (filter.getSearchTerm() != null && !filter.getSearchTerm().trim().isEmpty()) {
            // SEARCH_WHERE_NAMED is a static constant — no user input is appended to the query
            sb.append(SEARCH_WHERE_NAMED);
        }

        String orderBy = buildOrderByClause(filter);
        sb.append(orderBy);

        return sb.toString();
    }

    /**
     * Returns a pre-built ORDER BY clause looked up from the static whitelist map.
     * No user-supplied value is ever included in the returned string.
     *
     * @param filter CustomFilter containing sortColumn and sort_order
     * @return String the ORDER BY clause (only pre-approved static strings)
     * @since 2026-03-15
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String buildOrderByClause(CustomFilter filter) {
        String col = filter.getSortColumn() != null ? filter.getSortColumn() : "serviceDate";
        String dir = "asc".equalsIgnoreCase(filter.getSort_order()) ? "asc" : "desc";
        String colKey = "priority".equalsIgnoreCase(col) ? "priority" : "serviceDate";
        return ORDER_BY_CLAUSES.getOrDefault(colKey + ":" + dir, DEFAULT_ORDER_BY);
    }

    /**
     * Returns the count of ticklers matching all filter criteria including searchTerm.
     * Delegates to {@link #getTicklerDTOs(CustomFilter, int, int)} to avoid duplicating
     * the WHERE clause logic. Accurate up to {@link AbstractDao#MAX_LIST_RETURN_SIZE}.
     *
     * @param filter CustomFilter the filter criteria, may include searchTerm
     * @return int count of ticklers matching all criteria
     * @since 2026-03-15
     */
    @Override
    public int getNumFilteredTicklerDTOs(CustomFilter filter) {
        return getTicklerDTOs(filter, 0, AbstractDao.MAX_LIST_RETURN_SIZE).size();
    }

    /**
     * Batch loads comments for the given tickler DTOs using a single query.
     * Groups comments by tickler ID and sets them on each DTO.
     *
     * @param ticklerDTOs List of TicklerListDTO to populate with comments
     */
    @SuppressWarnings("unchecked")
    private void loadCommentsForTicklerDTOs(List<TicklerListDTO> ticklerDTOs) {
        List<Integer> ticklerIds = ticklerDTOs.stream()
                .map(TicklerListDTO::getId)
                .collect(Collectors.toList());

        StringBuilder jpql = new StringBuilder();
        jpql.append("SELECT NEW io.github.carlos_emr.carlos.tickler.dto.TicklerCommentDTO(");
        jpql.append("c.id, c.ticklerNo, c.message, c.updateDate, p.lastName, p.firstName) ");
        jpql.append("FROM TicklerComment c ");
        jpql.append("LEFT JOIN Provider p ON p.providerNo = c.providerNo ");
        jpql.append("WHERE c.ticklerNo IN (:ticklerIds) ");
        jpql.append("ORDER BY c.updateDate DESC");

        Query query = entityManager.createQuery(jpql.toString());
        query.setParameter("ticklerIds", ticklerIds);

        List<TicklerCommentDTO> allComments = query.getResultList();

        Map<Integer, List<TicklerCommentDTO>> commentMap = new HashMap<>();
        for (TicklerCommentDTO comment : allComments) {
            commentMap.computeIfAbsent(comment.getTicklerNo(), k -> new ArrayList<>()).add(comment);
        }

        for (TicklerListDTO dto : ticklerDTOs) {
            dto.setComments(commentMap.getOrDefault(dto.getId(), Collections.emptyList()));
        }
    }

    /**
     * Batch loads attachments for the given tickler DTOs using a single query over the
     * {@code ticklerdocs} store (soft-deleted rows excluded). Groups them by tickler ID and
     * sets them on each DTO as legacy-shaped {@link TicklerLinkDTO}s.
     *
     * @param ticklerDTOs List of TicklerListDTO to populate with links
     */
    @SuppressWarnings("unchecked")
    private void loadLinksForTicklerDTOs(List<TicklerListDTO> ticklerDTOs) {
        List<Integer> ticklerIds = ticklerDTOs.stream()
                .map(TicklerListDTO::getId)
                .collect(Collectors.toList());
        if (ticklerIds.isEmpty()) {
            return;
        }

        Query query = entityManager.createQuery(
                "SELECT d FROM TicklerDocs d WHERE d.ticklerId IN (:ticklerIds) AND d.deleted IS NULL"
                        + " ORDER BY d.ticklerId, d.id");
        query.setParameter("ticklerIds", ticklerIds);

        List<TicklerDocs> allAttachments = query.getResultList();

        Map<Integer, List<TicklerLinkDTO>> linkMap = new HashMap<>();
        for (TicklerDocs attachment : allAttachments) {
            linkMap.computeIfAbsent(attachment.getTicklerId(), k -> new ArrayList<>())
                    .add(TicklerLinkDTO.fromTicklerDocs(attachment));
        }

        for (TicklerListDTO dto : ticklerDTOs) {
            dto.setLinks(linkMap.getOrDefault(dto.getId(), Collections.emptyList()));
        }
    }

    /**
     * Validates that a filter value is a valid integer for use as a demographic number.
     *
     * @param value String the value to validate
     * @return boolean true if the value is a valid integer
     */
    private boolean isValidIntegerFilter(String value) {
        if (value == null || value.trim().isEmpty()) {
            return false;
        }
        try {
            Integer.parseInt(value.trim());
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /**
     * Appends an IN clause to the query builder for a set of providers.
     *
     * @param sb StringBuilder the query being built
     * @param paramList List of parameters to populate
     * @param fieldName String the JPQL field name
     * @param providers Set of Provider objects
     * @param paramIndex int the current parameter index
     * @return int the updated parameter index
     */
    private int appendInClause(StringBuilder sb, List<Object> paramList, String fieldName, Set<Provider> providers, int paramIndex) {
        if (providers == null || providers.isEmpty()) {
            sb.append(" AND 1=0");
            return paramIndex;
        }
        sb.append(" AND ");
        sb.append(fieldName);
        sb.append(" IN (");
        Provider[] providerArray = providers.toArray(new Provider[0]);
        for (int i = 0; i < providerArray.length; i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append("?");
            sb.append(paramIndex++);
            paramList.add(providerArray[i].getProviderNo());
        }
        sb.append(")");
        return paramIndex;
    }

    private Tickler.STATUS convertStatus(String status) {
        Tickler.STATUS result = Tickler.STATUS.A;
        if (status != null && status.startsWith("C"))
            result = Tickler.STATUS.C;
        if (status != null && status.startsWith("D"))
            result = Tickler.STATUS.D;
        return result;
    }

    private static boolean isEmptyProgramScope(CustomFilter.ProgramAccessScope scope) {
        return scope != null
                && (scope.emptyResult()
                || (!scope.includeUnscopedPrograms() && scope.allowedAssigneesByProgram().isEmpty()));
    }

    private Predicate buildProgramAccessPredicate(CriteriaBuilder builder,
                                                  jakarta.persistence.criteria.Root<Tickler> tickler,
                                                  Map<ParameterExpression<?>, Object> parameters,
                                                  CustomFilter.ProgramAccessScope scope) {
        List<Predicate> branches = new ArrayList<>();
        if (scope.includeUnscopedPrograms()) {
            branches.add(builder.isNull(tickler.get("programId")));
            branches.add(builder.lessThanOrEqualTo(tickler.get("programId"), bind(builder, parameters, Integer.class, 0)));
        }
        String caller = scope.callerProviderNo();
        boolean hasCaller = caller != null && !caller.isEmpty();
        for (Map.Entry<Integer, Set<String>> entry : scope.allowedAssigneesByProgram().entrySet()) {
            Set<String> assignees = entry.getValue();
            if (!hasCaller && assignees.isEmpty()) {
                continue;
            }
            Predicate progMatch = builder.equal(tickler.get("programId"),
                    bind(builder, parameters, Integer.class, entry.getKey()));
            List<Predicate> actorPredicates = new ArrayList<>();
            if (hasCaller) {
                actorPredicates.add(builder.equal(tickler.get("creator"),
                        bind(builder, parameters, String.class, caller)));
            }
            if (!assignees.isEmpty()) {
                List<String> assigneeList = new ArrayList<>(assignees);
                for (int i = 0; i < assigneeList.size(); i += IN_CLAUSE_BATCH_SIZE) {
                    var inAssignees = builder.<String>in(tickler.get("taskAssignedTo"));
                    for (String providerNo : assigneeList.subList(i, Math.min(i + IN_CLAUSE_BATCH_SIZE, assigneeList.size()))) {
                        inAssignees.value(bind(builder, parameters, String.class, providerNo));
                    }
                    actorPredicates.add(inAssignees);
                }
            }
            branches.add(builder.and(progMatch, builder.or(actorPredicates.toArray(Predicate[]::new))));
        }
        if (branches.isEmpty()) {
            return builder.disjunction();
        }
        return builder.or(branches.toArray(Predicate[]::new));
    }

    private int appendProgramAccessScopeClause(StringBuilder sb, List<Object> paramList,
                                               CustomFilter.ProgramAccessScope scope, int paramIndex) {
        if (scope == null) {
            return paramIndex;
        }
        if (isEmptyProgramScope(scope)) {
            sb.append(" AND 1=0");
            return paramIndex;
        }
        List<String> branches = new ArrayList<>();
        if (scope.includeUnscopedPrograms()) {
            branches.add("t.programId IS NULL OR t.programId <= 0");
        }
        String caller = scope.callerProviderNo();
        boolean hasCaller = caller != null && !caller.isEmpty();
        for (Map.Entry<Integer, Set<String>> entry : scope.allowedAssigneesByProgram().entrySet()) {
            Set<String> assignees = entry.getValue();
            if (!hasCaller && assignees.isEmpty()) {
                continue;
            }
            int progParam = paramIndex++;
            paramList.add(entry.getKey());
            List<String> actorParts = new ArrayList<>();
            if (hasCaller) {
                actorParts.add("t.creator = ?" + paramIndex++);
                paramList.add(caller);
            }
            if (!assignees.isEmpty()) {
                List<String> assigneeList = new ArrayList<>(assignees);
                for (int i = 0; i < assigneeList.size(); i += IN_CLAUSE_BATCH_SIZE) {
                    List<String> chunk = assigneeList.subList(i, Math.min(i + IN_CLAUSE_BATCH_SIZE, assigneeList.size()));
                    actorParts.add("t.taskAssignedTo IN (?" + paramIndex++ + ")");
                    paramList.add(chunk);
                }
            }
            branches.add("(t.programId = ?" + progParam + " AND (" + String.join(" OR ", actorParts) + "))");
        }
        if (branches.isEmpty()) {
            sb.append(" AND 1=0");
        } else {
            sb.append(" AND (").append(String.join(" OR ", branches)).append(")");
        }
        return paramIndex;
    }

    private Tickler.PRIORITY convertPriority(String priority) {
        Tickler.PRIORITY result = Tickler.PRIORITY.Normal;
        if (priority != null && priority.equals("High"))
            result = Tickler.PRIORITY.High;
        if (priority != null && priority.equals("Low"))
            result = Tickler.PRIORITY.Low;
        return result;
    }
}
