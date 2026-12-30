/**
 * Modifications by CARLOS Contributors, 2026.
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

import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import org.hibernate.engine.spi.EntityKey;
import org.hibernate.engine.spi.PersistenceContext;
import org.hibernate.engine.spi.SessionImplementor;
import org.hibernate.persister.entity.EntityPersister;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow;

import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.consultation.dto.ConsultantOptionDto;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationListFilterDto;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto;
import io.github.carlos_emr.carlos.consultation.dto.ConsultationRequestListItemDTO;

@SuppressWarnings("unchecked")
public class ConsultationRequestDaoImpl extends AbstractDaoImpl<ConsultationRequest> implements ConsultationRequestDao {

    /**
     * Name tokens honoured by {@link #searchDistinctConsultants(String, int)}. A person's name has
     * at most a handful of parts; the cap keeps a pasted paragraph from producing an unbounded
     * number of LIKE predicates.
     */
    static final int MAX_CONSULTANT_SEARCH_TOKENS = 4;

    // Full entity results must be safe for detached rendering, including the legacy getConsults APIs.
    private static final String REQUEST_DETAILS = """
            select cr from ConsultationRequest cr
            left join fetch cr.professionalSpecialist
            left join fetch cr.demographicContact
            """;

    public ConsultationRequestDaoImpl() {
        super(ConsultationRequest.class);
    }

    public int getCountReferralsAfterCutOffDateAndNotCompleted(Date referralDateCutoff) {
        Query query = entityManager.createNativeQuery("select count(*) from consultationRequests where referalDate < ?1 and (status IS NULL OR status <> '4')");
        query.setParameter(1, referralDateCutoff);

        return ((Number) query.getSingleResult()).intValue();
    }

    public int getCountReferralsAfterCutOffDateAndNotCompleted(Date referralDateCutoff, String sendto) {
        Query query = entityManager.createNativeQuery("select count(*) from consultationRequests where referalDate < ?1 and (status IS NULL OR status <> '4') and sendto = ?2");
        query.setParameter(1, referralDateCutoff);
        query.setParameter(2, sendto);

        return ((Number) query.getSingleResult()).intValue();
    }

    /**
     * @deprecated since 2026.08; use {@link #getConsultationListRows(Integer)}, which returns
     *     {@code List<ConsultationListRow>} instead of {@code List<ConsultationRequest>}
     */
    @Deprecated(since = "2026.08", forRemoval = false)
    public List<ConsultationRequest> getConsults(Integer demoNo) {
        // Compatibility entity lookup. Production lists use getConsultationListRows instead;
        // retain this patient-only query and the merged override for external callers.
        Query query = entityManager.createQuery(REQUEST_DETAILS + "where cr.demographicId = ?1");
        query.setParameter(1, demoNo);

        List<ConsultationRequest> results = query.getResultList();
        return results;
    }


    /**
     * @deprecated since 2026.08; construct a {@link ConsultationListFilterDto} and use
     *     {@link #getConsultationListRows(ConsultationListFilterDto)}, which returns
     *     {@code List<ConsultationListRow>} instead of {@code List<ConsultationRequest>}
     */
    @Deprecated(since = "2026.08", forRemoval = false)
    public List<ConsultationRequest> getConsults(String team, boolean showCompleted, Date startDate, Date endDate, String orderby, String desc, String searchDate, Integer offset, Integer limit) {
        return getConsults(new ConsultationListFilterDto(team, showCompleted, startDate, endDate, orderby, desc,
                searchDate, offset, limit, null, null));
    }

    private static final String LIST_ROW_SELECTION = "new io.github.carlos_emr.carlos.consultation.dto.ConsultationListRow(cr.id, cr.status, cr.demographicId, d.alias, cr.providerNo, cr.serviceId, service.serviceId, service.serviceDesc, specialist.id, specialist.lastName, specialist.firstName, p.providerNo, p.lastName, p.firstName, cr.urgency, cr.siteName, cr.sendTo, cr.referralDate, cr.appointmentDate, cr.appointmentTime, cr.followUpDate, cr.patientWillBook)";

    /**
     * @deprecated since 2026.08; use {@link #getConsultationListRows(ConsultationListFilterDto)}, which
     *     returns {@code List<ConsultationListRow>} instead of {@code List<ConsultationRequest>}
     */
    @Override
    @Deprecated(since = "2026.08", forRemoval = false)
    public List<ConsultationRequest> getConsults(ConsultationListFilterDto filter) {
        Query query = consultationListQuery(filter, "cr");
        return query == null ? List.of() : query.getResultList();
    }

    /** {@inheritDoc} */
    @Override
    public List<ConsultationListRow> getConsultationListRows(ConsultationListFilterDto filter) {
        Query query = consultationListQuery(filter, LIST_ROW_SELECTION);
        return query == null ? List.of() : query.getResultList();
    }

    /**
     * {@inheritDoc}
     * LEFT joins retain orphaned relationships. The list assembler must tolerate null related
     * fields and authorize patient names separately; joining names here does not authorize them.
     */
    @Override
    public List<ConsultationListRow> getConsultationListRows(Integer demographicNo) {
        return entityManager.createQuery("SELECT " + LIST_ROW_SELECTION
                + " FROM ConsultationRequest cr LEFT JOIN cr.professionalSpecialist specialist"
                + " LEFT JOIN ConsultationServices service ON cr.serviceId = service.serviceId"
                + " LEFT JOIN Demographic d ON cr.demographicId = d.demographicNo"
                + " LEFT JOIN Provider p ON d.providerNo = p.providerNo WHERE cr.demographicId = :demographicNo",
                ConsultationListRow.class).setParameter("demographicNo", demographicNo).getResultList();
    }

    private Query consultationListQuery(ConsultationListFilterDto filter, String selection) {
        Objects.requireNonNull(filter, "filter");
        if ((filter.visibleProviderNos() != null && filter.visibleProviderNos().isEmpty())
                || (filter.visibleSiteNames() != null && filter.visibleSiteNames().isEmpty())) {
            return null;
        }
        String team = filter.team();
        boolean showCompleted = filter.showCompleted();
        Date startDate = filter.startDate();
        Date endDate = filter.endDate();
        String orderby = filter.orderby();
        String desc = filter.desc();
        String searchDate = filter.searchDate();
        Integer offset = filter.offset();
        Integer limit = filter.limit();
        Integer consultantId = filter.consultantId();
        String mrpProviderNo = filter.mrpProviderNo() == null ? null : filter.mrpProviderNo().trim();
        boolean filterByMrp = mrpProviderNo != null && !mrpProviderNo.isEmpty();

        StringBuilder sql = new StringBuilder("SELECT " + selection + " " +
					"FROM ConsultationRequest cr " +
                    ("cr".equals(selection)
                            ? "LEFT JOIN FETCH cr.professionalSpecialist specialist LEFT JOIN FETCH cr.demographicContact "
                            : "LEFT JOIN cr.professionalSpecialist specialist ") +
                    "LEFT JOIN ConsultationServices service ON cr.serviceId = service.serviceId " +
					"LEFT JOIN Demographic d on cr.demographicId = d.demographicNo " +
					"LEFT JOIN Provider p on d.providerNo = p.providerNo WHERE 1=1 ");

        // Apply visibility before offsets and the lookahead row, matching the list's privacy checks.
        if (filter.visibleProviderNos() != null) sql.append("and p.providerNo in (:visibleProviders) ");
        if (filter.visibleSiteNames() != null) sql.append("and cr.siteName in (:visibleSites) ");

        if (!showCompleted) {
            sql.append("and (cr.status IS NULL OR cr.status <> '4') ");
        }

        if (team != null && !team.isEmpty()) {
            sql.append("and cr.sendTo = :team ");
        }

        boolean searchByAppt = searchDate != null && searchDate.equals("1");

        if (startDate != null) {
            sql.append(searchByAppt
                    ? "and cr.appointmentDate >= :startDate "
                    : "and cr.referralDate >= :startDate ");
        }

        if (endDate != null) {
            sql.append(searchByAppt
                    ? "and cr.appointmentDate <= :endDate "
                    : "and cr.referralDate <= :endDate ");
        }

        // Issue #3976: "every request sent to Dr X" and "every request for my own patients".
        // The MRP is the patient's demographic.provider_no (the same column the list shows in its
        // Provider column), not the requesting provider on the consult row.
        if (consultantId != null) {
            sql.append("and specialist.id = :consultantId ");
        }

        if (filterByMrp) {
            sql.append("and d.providerNo = :mrpProviderNo ");
        }

        String orderDesc = desc != null && desc.equals("1") ? "DESC" : "";
        String service = ", service.serviceDesc";
        if (orderby == null) {
            sql.append("order by cr.referralDate desc ");
        } else if (orderby.equals("1")) {               //1 = msgStatus
            sql.append("order by cr.status " + orderDesc + service);
        } else if (orderby.equals("2")) {               //2 = msgTeam
            sql.append("order by cr.sendTo " + orderDesc + service);
        } else if (orderby.equals("3")) {               //3 = msgPatient
            sql.append("order by d.lastName " + orderDesc + service);
        } else if (orderby.equals("4")) {               //4 = msgProvider
            sql.append("order by p.lastName " + orderDesc + service);
        } else if (orderby.equals("5")) {               //5 = msgService Desc
            sql.append("order by service.serviceDesc " + orderDesc);
        } else if (orderby.equals("6")) {               //6 = msgSpecialist Name
            sql.append("order by specialist.lastName " + orderDesc + service);
        } else if (orderby.equals("7")) {               //7 = msgRefDate
            sql.append("order by cr.referralDate " + orderDesc);
        } else if (orderby.equals("8")) {               //8 = Appointment Date
            sql.append("order by cr.appointmentDate " + orderDesc);
        } else if (orderby.equals("9")) {               //9 = FollowUp Date
            sql.append("order by cr.followUpDate " + orderDesc);
        } else if (orderby.equals("10")) {              //10 = Site
            sql.append("order by cr.siteName " + orderDesc + service);
        } else {
            sql.append("order by cr.referralDate desc");
        }


        // Equal dates/names must not reshuffle between pages.
        sql.append(", cr.id");

        Query query = entityManager.createQuery(sql.toString());
        if (team != null && !team.isEmpty()) {
            query.setParameter("team", team);
        }
        if (startDate != null) {
            query.setParameter("startDate", startDate);
        }
        if (endDate != null) {
            query.setParameter("endDate", endDate);
        }
        if (consultantId != null) {
            query.setParameter("consultantId", consultantId);
        }
        if (filterByMrp) {
            query.setParameter("mrpProviderNo", mrpProviderNo);
        }
        if (filter.visibleProviderNos() != null) query.setParameter("visibleProviders", filter.visibleProviderNos());
        if (filter.visibleSiteNames() != null) query.setParameter("visibleSites", filter.visibleSiteNames());
        query.setFirstResult(offset != null ? offset : 0);

        //need to never send more than MAX_LIST_RETURN_SIZE
        int myLimit = limit != null ? limit : DEFAULT_CONSULT_REQUEST_RESULTS_LIMIT;
        query.setMaxResults(Math.min(myLimit, MAX_LIST_RETURN_SIZE));

        return query;
    }


    public List<ConsultationRequest> getConsultationsByStatus(Integer demographicNo, String status) {
        Query query = entityManager.createQuery(REQUEST_DETAILS + "where cr.demographicId = ?1 and cr.status = ?2");
        query.setParameter(1, demographicNo);
        query.setParameter(2, status);


        List<ConsultationRequest> results = query.getResultList();
        return results;
    }

    @Override
    public ConsultationRequest getConsultation(Integer requestId) {
        return entityManager.createQuery(REQUEST_DETAILS + "where cr.id = :requestId", ConsultationRequest.class)
                .setParameter("requestId", requestId).getSingleResultOrNull();
    }


    public List<ConsultationRequest> getReferrals(String providerId, Date cutoffDate) {
        Query query = entityManager.createQuery(REQUEST_DETAILS
                + "where cr.referralDate <= ?1 AND cr.status = '1' and cr.providerNo = ?2");
        query.setParameter(1, cutoffDate);
        query.setParameter(2, providerId);
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Executes a JPQL {@code SELECT NEW} projection with a LEFT JOIN on
     * {@code professionalSpecialist} to pre-populate the specialist's name,
     * ordered by {@code referralDate} descending.</p>
     */
    @Override
    public List<ConsultationRequestListItemDTO> findConsultationDTOsByDemographicId(Integer demographicId) {
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.consultation.dto.ConsultationRequestListItemDTO(
                    cr.id, cr.referralDate, cr.serviceId, cr.demographicId,
                    cr.providerNo, cr.status, cr.statusText, cr.urgency,
                    cr.reasonForReferral, cr.appointmentDate, cr.followUpDate,
                    cr.sendTo, cr.siteName, cr.letterheadName, cr.source, cr.lastUpdateDate,
                    ps.lastName, ps.firstName)
                FROM ConsultationRequest cr
                LEFT JOIN cr.professionalSpecialist ps
                WHERE cr.demographicId = :demoId
                ORDER BY cr.referralDate DESC
                """);
        query.setParameter("demoId", demographicId);
        return query.getResultList();
    }
    /**
     * {@inheritDoc}
     *
     * <p>Only specialists referenced by a consultation request are returned (an {@code EXISTS}
     * on {@code consultationRequests.specId}), so a large specialist directory does not flood the
     * suggestions with people nobody has referred to. Every token is bound as a parameter with
     * {@code !} as the LIKE escape character; the number of predicates depends only on the token
     * count, never on the token text.</p>
     */
    @Override
    public List<ConsultantOptionDto> searchDistinctConsultants(String keyword, int maxResults) {
        List<String> tokens = tokenizeConsultantKeyword(keyword);
        if (tokens.isEmpty() || maxResults < 1) {
            return Collections.emptyList();
        }

        StringBuilder jpql = new StringBuilder("""
                SELECT NEW io.github.carlos_emr.carlos.consultation.dto.ConsultantOptionDto(
                    s.id, s.lastName, s.firstName)
                FROM ProfessionalSpecialist s
                WHERE EXISTS (SELECT 1 FROM ConsultationRequest cr WHERE cr.professionalSpecialist.id = s.id)
                """);
        for (int i = 0; i < tokens.size(); i++) {
            jpql.append(" AND LOWER(CONCAT(COALESCE(s.lastName, ''), ', ', COALESCE(s.firstName, ''))) LIKE :term")
                    .append(i)
                    .append(" ESCAPE '!'");
        }
        jpql.append(" ORDER BY s.lastName, s.firstName, s.id");

        Query query = entityManager.createQuery(jpql.toString());
        for (int i = 0; i < tokens.size(); i++) {
            query.setParameter("term" + i, "%" + escapeLikeLiteral(tokens.get(i)) + "%");
        }
        query.setMaxResults(Math.min(maxResults, MAX_LIST_RETURN_SIZE));
        return query.getResultList();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Projects only the provider number and name; the dropdown never needs the full
     * {@code Provider} entity. A provider row that no longer exists is simply absent.</p>
     */
    @Override
    public List<ConsultationMrpOptionDto> findDistinctConsultMrps() {
        Query query = entityManager.createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.consultation.dto.ConsultationMrpOptionDto(
                    p.providerNo, p.lastName, p.firstName)
                FROM Provider p
                WHERE EXISTS (
                    SELECT 1 FROM ConsultationRequest cr, Demographic d
                    WHERE d.demographicNo = cr.demographicId AND d.providerNo = p.providerNo)
                ORDER BY p.lastName, p.firstName, p.providerNo
                """);
        return query.getResultList();
    }

    /**
     * Splits a consultant keyword on whitespace and commas into lower-case tokens
     * ({@link Locale#ROOT}, so the result does not depend on the server locale).
     *
     * @param keyword String the raw keyword; may be null
     * @return at most {@link #MAX_CONSULTANT_SEARCH_TOKENS} non-empty tokens
     */
    static List<String> tokenizeConsultantKeyword(String keyword) {
        List<String> tokens = new ArrayList<>();
        if (keyword == null) {
            return tokens;
        }
        for (String part : keyword.toLowerCase(Locale.ROOT).split("[\\s,]+")) {
            if (!part.isEmpty()) {
                tokens.add(part);
                if (tokens.size() == MAX_CONSULTANT_SEARCH_TOKENS) {
                    break;
                }
            }
        }
        return tokens;
    }

    /**
     * Escapes the LIKE metacharacters so user text is matched literally under {@code ESCAPE '!'}.
     * The escape character itself is escaped first.
     *
     * @param value String the token to escape; not null
     * @return the escaped token
     */
    static String escapeLikeLiteral(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    @Override
    public Integer findAttachmentPatient(Integer id) {
        return entityManager.createQuery(
                "SELECT r.demographicId FROM ConsultationRequest r WHERE r.id = :id", Integer.class)
                .setParameter("id", id).getSingleResultOrNull();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public ConsultationRequest lockForEdit(Integer id) {
        if (id != null) {
            detachIfManaged(id);
        }
        return lockRootRow(id);
    }

    @Override
    public ConsultationRequest lockForAttachmentSync(Integer id) {
        return lockRootRow(id);
    }

    /**
     * Locks only {@code consultationRequests} with {@code FOR UPDATE}, so {@code professionalSpecialists}
     * and {@code DemographicContact} associations are not joined into the locking read. A request this
     * transaction already holds stays the managed one: the query first writes its pending changes.
     */
    private ConsultationRequest lockRootRow(Integer id) {
        if (id == null) {
            return null;
        }
        List<ConsultationRequest> rows = entityManager.createQuery(
                        "SELECT c FROM ConsultationRequest c WHERE c.id = :id", ConsultationRequest.class)
                .setParameter("id", id)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Drops the loaded request, and every change to it not written yet, so that the next read sees the stored row. */
    private void detachIfManaged(Integer id) {
        SessionImplementor session;
        try {
            session = entityManager.unwrap(SessionImplementor.class);
        } catch (PersistenceException | UnsupportedOperationException ignored) {
            return;
        }
        if (session == null || session.getFactory() == null) {
            return;
        }
        var metamodel = session.getFactory().getMappingMetamodel();
        PersistenceContext persistenceContext = session.getPersistenceContextInternal();
        if (metamodel == null || persistenceContext == null) {
            return;
        }
        EntityPersister persister = metamodel.getEntityDescriptor(ConsultationRequest.class);
        if (persister == null) {
            return;
        }
        EntityKey key = session.generateEntityKey(id, persister);
        Object proxy = persistenceContext.getProxy(key);
        if (proxy != null) {
            entityManager.detach(proxy);
        }
        Object cached = persistenceContext.getEntity(key);
        if (cached != null) {
            entityManager.detach(cached);
        }
    }

}
