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
// The content of this file will be the same as the original ProfessionalSpecialistDao.java file
// but with the class name changed to ProfessionalSpecialistDaoImpl and implementing the ProfessionalSpecialistDao interface.

package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.consultation.dto.SpecialistListRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Stream;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.criteria.Predicate;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class ProfessionalSpecialistDaoImpl extends AbstractDaoImpl<ProfessionalSpecialist> implements ProfessionalSpecialistDao {

    public ProfessionalSpecialistDaoImpl() {
        super(ProfessionalSpecialist.class);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ProfessionalSpecialist findForUpdate(int id) {
        return entityManager.find(ProfessionalSpecialist.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    /** {@inheritDoc} */
    @Override
    public List<SpecialistListRow> findListRows() {
        return entityManager.createQuery("select new io.github.carlos_emr.carlos.consultation.dto.SpecialistListRow("
                + "x.id, x.firstName, x.lastName, x.professionalLetters, x.streetAddress, x.phoneNumber, "
                + "x.faxNumber, x.webSite, x.emailAddress, x.specialtyType) "
                + "from ProfessionalSpecialist x where x.deleted = false order by x.lastName,x.firstName",
                SpecialistListRow.class).getResultList();
    }

    @Override
    public List<ProfessionalSpecialist> findAll() {
        Query query = entityManager.createQuery("select x from ProfessionalSpecialist x where x.deleted = false order by x.lastName,x.firstName");

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> results = query.getResultList();

        return (results);
    }

    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    @Override
    // S2077 reviewed: every appended predicate is a fixed literal, ordering is fixed, and all
    // search values are bound. ServerTablePagingIntegrationTest verifies SQL syntax stays data.
    @SuppressWarnings("java:S2077")
    public QueryPage<ProfessionalSpecialist> findDirectoryPage(String referralNo, String lastName, String firstName,
            String specialty, String address, boolean includeHidden, int page) {
        StringBuilder where = new StringBuilder(" FROM ProfessionalSpecialist x WHERE x.deleted = false");
        java.util.Map<String, Object> values = new java.util.LinkedHashMap<>();
        if (referralNo != null) {
            if (referralNo.isBlank()) {
                where.append(" AND 1 = 0");
            } else {
                where.append(" AND x.referralNo = :referral");
                values.put("referral", referralNo);
            }
        }
        if (lastName != null && !lastName.isEmpty()) {
            where.append(" AND x.lastName LIKE :last ESCAPE '!'");
            values.put("last", "%" + escapeLike(lastName) + "%");
        }
        if (firstName != null && !firstName.isEmpty()) {
            where.append(" AND x.firstName LIKE :first ESCAPE '!'");
            values.put("first", "%" + escapeLike(firstName) + "%");
        }
        if (specialty != null && !specialty.isEmpty()) {
            where.append(" AND x.specialtyType LIKE :specialty ESCAPE '!'");
            values.put("specialty", "%" + escapeLike(specialty) + "%");
        }
        if (address != null && !address.isEmpty()) {
            where.append(" AND x.streetAddress LIKE :address ESCAPE '!'");
            values.put("address", "%" + escapeLike(address) + "%");
        }
        if (!includeHidden) where.append(" AND x.hideFromView = false");
        Query query = entityManager.createQuery("SELECT x" + where);
        values.forEach(query::setParameter);
        return QueryPage.load(entityManager, query, "SELECT x" + where, page, 15, "x.lastName, x.firstName, x.id", false,
                ProfessionalSpecialist.class);
    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist entities by their full name.
     */
    @SuppressWarnings("java:S2077")
    public List<ProfessionalSpecialist> findByFullName(String lastName, String firstName) {
        StringBuilder sql = new StringBuilder("select x from ProfessionalSpecialist x WHERE x.deleted = false");
        java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();
        if (lastName != null && !lastName.isEmpty()) {
            sql.append(" and x.lastName like :lastName escape '!'");
            params.put("lastName", "%" + escapeLike(lastName) + "%");
        }
        if (firstName != null && !firstName.isEmpty()) {
            sql.append(" and x.firstName like :firstName escape '!'");
            params.put("firstName", "%" + escapeLike(firstName) + "%");
        }
        sql.append(" order by x.lastName, x.firstName, x.id");

        Query query = entityManager.createQuery(sql.toString());
        params.forEach(query::setParameter);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        if (cList != null && cList.size() > 0) {
            return cList;
        }

        return null;
    }

    @Override
    public List<ProfessionalSpecialist> findByLastName(String lastName) {
        return findByFullName(lastName, "");
    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist by specialty type.
     */
    public List<ProfessionalSpecialist> findBySpecialty(String specialty) {
        StringBuilder sql = new StringBuilder("select x from ProfessionalSpecialist x WHERE x.deleted = false");
        boolean hasSpecialty = specialty != null && !specialty.isEmpty();
        if (hasSpecialty) {
            sql.append(" and x.specialtyType like ?1 escape '!'");
        }
        sql.append(" order by x.lastName, x.firstName, x.id");

        Query query = entityManager.createQuery(sql.toString());
        if (hasSpecialty) {
            query.setParameter(1, "%" + escapeLike(specialty) + "%");
        }

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        if (cList != null && cList.size() > 0) {
            return cList;
        }

        return null;

    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist entities by exact referral number.
     */
    public List<ProfessionalSpecialist> findByReferralNo(String referralNo) {
        if (StringUtils.isBlank(referralNo)) {
            return null;
        }

        // referral numbers often have zeros prepended and are stored as varchar.
        Query query = entityManager.createQuery("select x from ProfessionalSpecialist x WHERE x.deleted = false and x.referralNo = ?1 order by x.lastName, x.firstName, x.id");
        query.setParameter(1, referralNo);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        if (cList != null && cList.size() > 0) {
            return cList;
        }

        return null;

    }

    @Override
    public List<ProfessionalSpecialist> findActiveReferralCandidates(List<String> numbers) {
        if (numbers.isEmpty()) return List.of();
        return entityManager.createQuery("select x from ProfessionalSpecialist x "
                        + "where x.deleted = false and x.referralNo in :numbers", ProfessionalSpecialist.class)
                .setParameter("numbers", numbers).setMaxResults(2).getResultList();
    }

    @Override
    public List<ProfessionalSpecialist> findByReferralNumbers(List<String> numbers, int limit) {
        if (numbers.isEmpty()) return List.of();
        return entityManager.createQuery("select x from ProfessionalSpecialist x where x.deleted = false and x.referralNo in :numbers"
                        + " order by x.lastName, x.firstName, x.id", ProfessionalSpecialist.class)
                .setParameter("numbers", numbers).setMaxResults(limit).getResultList();
    }

    @Override
    public List<ProfessionalSpecialist> searchDirectory(String lastName, String firstName, String specialty, List<String> words, int limit) {
        var criteria = entityManager.getCriteriaBuilder();
        var query = criteria.createQuery(ProfessionalSpecialist.class);
        var entry = query.from(ProfessionalSpecialist.class);
        BiFunction<String, String, Predicate> contains = (field, text) -> criteria.like(entry.get(field), "%" + text.replaceAll("[!%_]", "!$0") + "%", '!');
        var needed = new ArrayList<>(List.of(criteria.isFalse(entry.get("deleted")), criteria.isFalse(entry.get("hideFromView"))));
        Map.of("lastName", lastName, "firstName", firstName, "specialtyType", specialty).forEach((field, text) -> {
            if (!text.isEmpty()) needed.add(contains.apply(field, text));
        });
        for (var word : words) {
            needed.add(criteria.or(Stream.of("lastName", "firstName", "specialtyType", "referralNo").map(field -> contains.apply(field, word)).toArray(Predicate[]::new)));
        }
        query.where(needed.toArray(Predicate[]::new)).orderBy(criteria.asc(entry.get("lastName")), criteria.asc(entry.get("firstName")), criteria.asc(entry.get("id")));
        return entityManager.createQuery(query).setMaxResults(limit).getResultList();
    }

    @Override
    public List<ProfessionalSpecialist> findByReferralNoPrefix(String referralNoPrefix) {
        if (StringUtils.isBlank(referralNoPrefix)) {
            return null;
        }

        Query query = entityManager.createQuery("select x from ProfessionalSpecialist x WHERE x.deleted = false and x.referralNo LIKE ?1 ESCAPE '!' order by x.lastName, x.firstName, x.id");
        query.setParameter(1, escapeLike(referralNoPrefix) + "%");

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        if (cList != null && cList.size() > 0) {
            return cList;
        }

        return null;
    }

    @Override
    public ProfessionalSpecialist getByReferralNo(String referralNo) {
        List<ProfessionalSpecialist> cList = findByReferralNo(referralNo);

        if (cList != null && cList.size() > 0) {
            return cList.get(0);
        }

        return null;

    }

    @Override
    public List<ProfessionalSpecialist> search(String keyword) {
        String[] temp = keyword == null ? new String[]{""} : keyword.split("\\,\\p{Space}*", 2);
        String last = temp[0].trim();
        String first = temp.length > 1 ? temp[1].trim() : "";

        StringBuilder sql = new StringBuilder("SELECT c from ProfessionalSpecialist c where c.deleted = false");
        java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();
        if (!last.isEmpty()) {
            sql.append(" and c.lastName like :lastName escape '!'");
            params.put("lastName", escapeLike(last) + "%");
        }
        if (!first.isEmpty()) {
            sql.append(" and c.firstName like :firstName escape '!'");
            params.put("firstName", escapeLike(first) + "%");
        }
        sql.append(" order by c.lastName, c.firstName, c.id");

        Query query = entityManager.createQuery(sql.toString());
        params.forEach(query::setParameter);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> contacts = query.getResultList();
        return contacts;
    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist entities based on the provided full name, specialty, and address.
     *
     * This method constructs a dynamic SQL query to filter ProfessionalSpecialist records that match the given
     * last name and first name, while optionally including filters for specialty and address. It also considers
     * whether to include hidden records based on the showHidden parameter. The results are ordered by last name.
     *
     * @param lastName the last name of the professional specialist to search for
     * @param firstName the first name of the professional specialist to search for
     * @param specialty the specialty type to filter by (optional)
     * @param address the street address to filter by (optional)
     * @param showHidden flag indicating whether to include hidden records
     */
    @SuppressWarnings("java:S2077")
    public List<ProfessionalSpecialist> findByFullNameAndSpecialtyAndAddress(String lastName, String firstName, String specialty, String address, Boolean showHidden) {
        StringBuilder sql = new StringBuilder("select x from ProfessionalSpecialist x WHERE x.deleted = false");
        java.util.Map<String, Object> params = new java.util.LinkedHashMap<>();

        if (!StringUtils.isEmpty(lastName)) {
            sql.append(" AND x.lastName LIKE :lastName ESCAPE '!'");
            params.put("lastName", "%" + escapeLike(lastName) + "%");
        }
        if (!StringUtils.isEmpty(firstName)) {
            sql.append(" AND x.firstName LIKE :firstName ESCAPE '!'");
            params.put("firstName", "%" + escapeLike(firstName) + "%");
        }
        if (!StringUtils.isEmpty(specialty)) {
            sql.append(" AND x.specialtyType LIKE :specialty ESCAPE '!'");
            params.put("specialty", "%" + escapeLike(specialty) + "%");
        }
        if (!StringUtils.isEmpty(address)) {
            sql.append(" AND x.streetAddress LIKE :address ESCAPE '!'");
            params.put("address", "%" + escapeLike(address) + "%");
        }

        if (showHidden == null || !showHidden) {
            sql.append(" AND x.hideFromView=false");
        }
        sql.append(" order by x.lastName, x.firstName, x.id");

        Query query = entityManager.createQuery(sql.toString());
        params.forEach(query::setParameter);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        return cList;
    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist entities by the specified service name.
     */
    public List<ProfessionalSpecialist> findByService(String serviceName) {
        Query query = entityManager.createQuery("select x from ProfessionalSpecialist x, ConsultationServices cs, ServiceSpecialists ss WHERE x.deleted = false and x.id = ss.id.specId and ss.id.serviceId = cs.serviceId and cs.serviceDesc = ?1");
        query.setParameter(1, serviceName);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();


        return cList;
    }

    @Override
    /**
     * Retrieves a list of ProfessionalSpecialist entities by the given service ID.
     */
    public List<ProfessionalSpecialist> findByServiceId(Integer serviceId) {
        Query query = entityManager.createQuery("select x from ProfessionalSpecialist x, ServiceSpecialists ss WHERE x.deleted = false and x.id = ss.id.specId and ss.id.serviceId = ?1");
        query.setParameter(1, serviceId);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();


        return cList;
    }

    @Override
    // S2077: The switch maps to four fixed model attributes. The search term is bound.
    @SuppressWarnings("java:S2077")
    public List<ProfessionalSpecialist> findByContactNumber(String field, String term) {
        String column = switch (field) {
            case "workPhone" -> "x.phoneNumber";
            case "residencePhone" -> "x.privatePhoneNumber";
            case "cellPhone" -> "x.cellPhoneNumber";
            case "fax" -> "x.faxNumber";
            default -> throw new IllegalArgumentException("Unknown contact field");
        };
        String digits = DemographicDaoImpl.phoneSearchDigits(term);
        if (digits.isEmpty()) return List.of();
        return entityManager.createQuery("from ProfessionalSpecialist x where x.deleted = false and ("
                + PhoneSearchPredicate.digits(column) + " like :term or "
                + PhoneSearchPredicate.withoutNanpPrefix(column) + " like :term)", ProfessionalSpecialist.class)
                .setParameter("term", digits + "%").getResultList();
    }

    /**
     * Retrieves ProfessionalSpecialist entities whose phone number contains the given fragment.
     * Results are ordered by last name and first name and limited to the specified maximum count.
     *
     * @param phone String the phone number fragment to search for (matched with LIKE contains)
     * @param maxResults int the maximum number of results to return
     * @return List&lt;ProfessionalSpecialist&gt; list of matching healthcare specialists, empty if none found
     */
    @Override
    public List<ProfessionalSpecialist> findByPhoneContains(String phone, int maxResults) {
        String digits = DemographicDaoImpl.phoneSearchDigits(phone);
        if (digits.isEmpty()) return List.of();
        Query query = entityManager.createQuery("SELECT x FROM ProfessionalSpecialist x WHERE x.deleted = false"
                + " AND cast(function('regexp_replace', x.phoneNumber, '[^0-9]', '') as String) LIKE :phone"
                + " ORDER BY x.lastName, x.firstName");
        query.setParameter("phone", "%" + digits + "%");
        query.setMaxResults(maxResults);

        @SuppressWarnings("unchecked")
        List<ProfessionalSpecialist> cList = query.getResultList();

        return cList != null ? cList : java.util.Collections.emptyList();
    }
}
