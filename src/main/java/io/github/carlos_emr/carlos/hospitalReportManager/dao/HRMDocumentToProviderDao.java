/**
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import java.util.Collections;
import java.util.Date;
import java.util.List;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.dao.InboxCategoryDao.DateSearchType;
import io.github.carlos_emr.carlos.commn.service.InboxDateSearchTypeResolver;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

@Repository
public class HRMDocumentToProviderDao extends AbstractDaoImpl<HRMDocumentToProvider> {

    /** Optional patient attributes supplied by the inbox search form. */
    public record PatientSearch(String firstName, String lastName, String hin) {
        public static PatientSearch from(String firstName, String lastName, String hin) {
            String given = StringUtils.stripToNull(firstName);
            String surname = StringUtils.stripToNull(lastName);
            String healthNumber = StringUtils.stripToNull(hin);
            return given == null && surname == null && healthNumber == null
                    ? null : new PatientSearch(given, surname, healthNumber);
        }
    }

    public HRMDocumentToProviderDao() {
        super(HRMDocumentToProvider.class);
    }

    public List<HRMDocumentToProvider> findByProviderNo(String providerNo, Integer page, Integer pageSize) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.providerNo=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        query.setMaxResults(pageSize);
        query.setFirstResult(page * pageSize);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }


    public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate,
                                                             Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize) {
        return findByProviderNoLimit(providerNo, demographicNumbers, patientSearch, newestDate, oldestDate, viewed, signedOff, isPaged, page, pageSize, null);
    }

    /**
     * Finds one page of a provider's HRM routing rows, filtered like the overload without
     * {@code signedOffSince} (patient, report-date range, viewed and signed-off flags) and
     * additionally keeping only reports signed off at or after {@code signedOffSince}.
     *
     * <p>The bound is the sign-off time, not the report's own dates. The Inbox Hub toolbar uses it
     * to list the reports signed off today without paging in the provider's whole history.
     *
     * @param signedOffSince inclusive lower bound on the sign-off timestamp, or null for none
     */
    public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate,
                                                             Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize,
                                                             Date signedOffSince) {

        if (patientSearch && (demographicNumbers == null || demographicNumbers.isEmpty())) {
            return Collections.emptyList();
        }

        return findForInbox(providerNo, demographicNumbers, null, newestDate, oldestDate,
                viewed, signedOff, isPaged, page, pageSize, signedOffSince);
    }

    /** Filters linked patient attributes before paging the report routes. */
    public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient,
            Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged,
            Integer page, Integer pageSize, Date signedOffSince) {
        var mode = new InboxDateSearchTypeResolver(SpringUtils.getBean(SystemPreferencesDao.class)).resolve();
        return findForInbox(providerNo, demographicNumbers, patient, newestDate, oldestDate, viewed, signedOff,
                isPaged, page, pageSize, signedOffSince, mode);
    }

    /** Reuse the same date mode for every database page and the final inbox merge. */
    public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient,
            Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged,
            Integer page, Integer pageSize, Date signedOffSince, DateSearchType mode) {
        // Building the query dynamically with JOINs and conditional parameters
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT x FROM ").append(this.modelClass.getName()).append(" x JOIN HRMDocument h ON x.hrmDocumentId = h.id ");

        boolean hasDemographics = (demographicNumbers != null && !demographicNumbers.isEmpty());
        if (hasDemographics && !(demographicNumbers.size() == 1 && demographicNumbers.get(0) == 0)) {
            sql.append("JOIN HRMDocumentToDemographic d ON x.hrmDocumentId = d.hrmDocumentId ");
        }

        sql.append("WHERE x.providerNo LIKE :providerNo ");

        // Demographic number condition
        if (hasDemographics) {
            if (demographicNumbers.size() == 1 && demographicNumbers.get(0) == 0) {
                sql.append("AND h.id NOT IN (SELECT d.hrmDocumentId FROM HRMDocumentToDemographic d) ");
            } else {
                sql.append("AND d.demographicNo IN (:demographicNumbers) ");
            }
        }

        if (patient != null) {
            sql.append("AND EXISTS (SELECT 1 FROM HRMDocumentToDemographic link JOIN Demographic pt ")
                    .append("ON pt.demographicNo = link.demographicNo WHERE link.hrmDocumentId = h.id ");
            if (patient.firstName() != null) {
                sql.append("AND (upper(pt.firstName) LIKE upper(:givenName) OR upper(pt.alias) LIKE upper(:givenName)) ");
            }
            if (patient.lastName() != null) sql.append("AND upper(pt.lastName) LIKE upper(:surname) ");
            if (patient.hin() != null) sql.append("AND pt.hin LIKE :healthNumber ");
            sql.append(") ");
        }

        boolean byReceipt = mode == DateSearchType.RECEIVED_CREATED;
        // Adding date filters
        if (newestDate != null) {
            sql.append(byReceipt ? "AND h.timeReceived <= :newest " : "AND h.reportDate <= :newest ");
        }
        if (oldestDate != null) {
            sql.append(byReceipt ? "AND h.timeReceived >= :oldest " : "AND h.reportDate >= :oldest ");
        }

        // Other filters
        if (viewed != 2) {
            sql.append("AND x.viewed = :viewed ");
        }
        if (signedOff != 2) {
            sql.append("AND x.signedOff = :signedOff ");
        }
        if (signedOffSince != null) {
            sql.append("AND x.signedOffTimestamp >= :signedOffSince ");
        }

        // Stable offsets even when several reports or routes have the same timestamp.
        sql.append(byReceipt ? "ORDER BY h.timeReceived" : "ORDER BY h.reportDate");
        sql.append(" DESC, h.id DESC, x.id DESC");

        // Construct the query and set parameters
        Query query = entityManager.createQuery(sql.toString());
        query.setParameter("providerNo", providerNo);

        if (hasDemographics && !(demographicNumbers.size() == 1 && demographicNumbers.get(0) == 0)) {
            query.setParameter("demographicNumbers", demographicNumbers);
        }
        if (patient != null) {
            if (patient.firstName() != null) query.setParameter("givenName", "%" + patient.firstName() + "%");
            if (patient.lastName() != null) query.setParameter("surname", "%" + patient.lastName() + "%");
            if (patient.hin() != null) query.setParameter("healthNumber", "%" + patient.hin() + "%");
        }
        if (newestDate != null) {
            query.setParameter("newest", newestDate);
        }
        if (oldestDate != null) {
            query.setParameter("oldest", oldestDate);
        }
        if (viewed != 2) {
            query.setParameter("viewed", viewed);
        }
        if (signedOff != 2) {
            query.setParameter("signedOff", signedOff);
        }
        if (signedOffSince != null) {
            query.setParameter("signedOffSince", signedOffSince);
        }

        // Pagination handling
        if (isPaged) {
            query.setFirstResult(page * pageSize);
            query.setMaxResults(pageSize);
        }

        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }


    public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.hrmDocumentId=?1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hrmDocumentId);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }

    public List<HRMDocumentToProvider> findByHrmDocumentIdNoSystemUser(Integer hrmDocumentId) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.hrmDocumentId=?1 and x.providerNo != '-1'";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hrmDocumentId);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }

    public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.hrmDocumentId=?1 and x.providerNo=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, providerNo);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> results = query.getResultList();
        return results.isEmpty() ? null : results.get(results.size() - 1);
    }

    public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.hrmDocumentId=?1 and x.providerNo=?2";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, providerNo);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }

    /**
     * Deletes a report's routing rows for one provider number with a bulk statement.
     *
     * <p>Use this, not {@code remove(entity)}, while the report is locked with
     * {@code HRMDocumentDao.findForUpdate}: that loads {@code HRMDocument.matchedProviders}, an eager
     * unidirectional collection, and an {@code EntityManager.remove()} of one of its rows leaves the
     * document referencing a removed instance, so the next flush throws
     * {@code TransientPropertyValueException}. A bulk delete bypasses the persistence context.</p>
     *
     * @param hrmDocumentId the report
     * @param providerNo the provider number whose rows are deleted (for example {@code -1}, unclaimed)
     * @return the number of rows deleted
     */
    public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo) {
        Query query = entityManager.createQuery(
                "delete from HRMDocumentToProvider x where x.hrmDocumentId=?1 and x.providerNo=?2");
        query.setParameter(1, hrmDocumentId);
        query.setParameter(2, providerNo);
        return query.executeUpdate();
    }

    /** Deletes only a rule-owned row; bulk DML avoids the report's eager collection cascade. */
    public int deleteAutomaticRouting(Integer routingId) {
        return entityManager.createQuery("delete from HRMDocumentToProvider x where x.id=:id"
                + " and x.mrpDemographicNo is not null")
                .setParameter("id", routingId).executeUpdate();
    }

    public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId) {
        String sql = "select x from " + this.modelClass.getName() + " x where x.hrmDocumentId=?1 and x.signedOff=1";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, hrmDocumentId);
        @SuppressWarnings("unchecked")
        List<HRMDocumentToProvider> documentToProviders = query.getResultList();
        return documentToProviders;
    }

    public Integer getCountByProviderNo(String providerNo) {
        String sql = "select count(*) from " + this.modelClass.getName() + " x where x.providerNo=?1 and x.signedOff=0";
        Query query = entityManager.createQuery(sql);
        query.setParameter(1, providerNo);
        @SuppressWarnings("unchecked")
        Long result = (Long) query.getSingleResult();
        return result.intValue();
    }
}
