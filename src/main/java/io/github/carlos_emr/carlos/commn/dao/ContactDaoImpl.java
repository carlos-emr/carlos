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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.Contact;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.stereotype.Repository;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Repository
public class ContactDaoImpl extends AbstractDaoImpl<Contact> implements ContactDao {
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.CONTACT);
    }


    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.CONTACT);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.CONTACT, patient);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.CONTACT, patient, afterId, limit);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.CONTACT, patient, rowId, column, offset, length);
    }



    /**
     * Allowlist of valid search-mode values. Most entries map directly to HQL property
     * names on the Contact entity; {@code search_name} is a logical mode that triggers
     * a composite lastName/firstName search and is not used as an HQL property.
     */
    private static final Map<String, String> VALID_SEARCH_MODES = Map.ofEntries(
            Map.entry("search_name", "search_name"),
            Map.entry("updateDate", "updateDate"),
            Map.entry("id", "id"),
            Map.entry("lastName", "lastName"),
            Map.entry("firstName", "firstName"),
            Map.entry("address", "address"),
            Map.entry("address2", "address2"),
            Map.entry("city", "city"),
            Map.entry("province", "province"),
            Map.entry("country", "country"),
            Map.entry("postal", "postal"),
            Map.entry("residencePhone", "residencePhone"),
            Map.entry("cellPhone", "cellPhone"),
            Map.entry("workPhone", "workPhone"),
            Map.entry("workPhoneExtension", "workPhoneExtension"),
            Map.entry("email", "email"),
            Map.entry("fax", "fax"),
            Map.entry("note", "note"),
            Map.entry("deleted", "deleted")
    );

    /** Allowlist mapping valid ORDER BY column names to safe HQL property names. */
    private static final Map<String, String> VALID_ORDER_BY_COLUMNS = Map.ofEntries(
            Map.entry("updateDate", "updateDate"),
            Map.entry("id", "id"),
            Map.entry("lastName", "lastName"),
            Map.entry("firstName", "firstName"),
            Map.entry("address", "address"),
            Map.entry("address2", "address2"),
            Map.entry("city", "city"),
            Map.entry("province", "province"),
            Map.entry("country", "country"),
            Map.entry("postal", "postal"),
            Map.entry("residencePhone", "residencePhone"),
            Map.entry("cellPhone", "cellPhone"),
            Map.entry("workPhone", "workPhone"),
            Map.entry("workPhoneExtension", "workPhoneExtension"),
            Map.entry("email", "email"),
            Map.entry("fax", "fax"),
            Map.entry("note", "note"),
            Map.entry("deleted", "deleted")
    );

    public ContactDaoImpl() {
        super(Contact.class);
    }

    @Override
    public List<Contact> search(String searchMode, String orderBy, String keyword) {
        StringBuilder where = new StringBuilder();
        List<String> paramList = new ArrayList<String>();

        // Validate searchMode to prevent SQL injection
        String validatedSearchMode = validateSearchMode(searchMode);
        
        if (validatedSearchMode.equals("search_name")) {
            String[] temp = keyword.split("\\,\\p{Space}*");
            if (temp.length == 0) return List.of(); // commas without a name
            if (temp.length > 1) {
                where.append("c.lastName like ?1 and c.firstName like ?2");
                paramList.add(temp[0] + "%");
                paramList.add(temp[1] + "%");
            } else {
                where.append("c.lastName like ?1");
                paramList.add(temp[0] + "%");
            }
        } else if (PhoneSearchPredicate.isDirectoryPhone(validatedSearchMode)) {
            String column = "c." + validatedSearchMode;
            String digits = DemographicDaoImpl.phoneSearchDigits(keyword);
            if (digits.isEmpty()) return List.of();
            where.append('(').append(PhoneSearchPredicate.digits(column)).append(" like ?1 or ")
                    .append(PhoneSearchPredicate.withoutNanpPrefix(column)).append(" like ?1)");
            paramList.add(digits + "%");
        } else {
            where.append("c.").append(validatedSearchMode).append(" like ?1");
            paramList.add(keyword + "%");
        }
        
        // Validate and sanitize orderBy to prevent SQL injection
        String validatedOrderBy = validateOrderBy(orderBy);
        
        String sql = "SELECT c from Contact c where " + where.toString() + " order by " + validatedOrderBy;
        MiscUtils.getLogger().debug(sql);
        Query query = entityManager.createQuery(sql);
        for (int x = 0; x < paramList.size(); x++) {
            query.setParameter(x + 1, paramList.get(x));
        }

        @SuppressWarnings("unchecked")
        List<Contact> contacts = query.getResultList();
        return contacts;
    }
    
    /**
     * Validates the searchMode parameter against the allowlist.
     *
     * @param searchMode the search mode to validate
     * @return the validated search mode from the allowlist, defaulting to {@code "lastName"}
     *         if the input is null or empty
     * @throws IllegalArgumentException if searchMode is not in the allowlist
     */
    private String validateSearchMode(String searchMode) {
        if (searchMode == null || searchMode.trim().isEmpty()) {
            return "lastName";
        }

        String safeMode = VALID_SEARCH_MODES.get(searchMode);
        if (safeMode != null) {
            return safeMode;
        }

        throw new IllegalArgumentException("Invalid search mode: "
                + searchMode.substring(0, Math.min(searchMode.length(), 50)));
    }

    /**
     * Validates the orderBy parameter against the allowlist.
     *
     * @param orderBy the order by clause to validate
     * @return the validated order by clause built from allowlisted constants, defaulting to
     *         {@code "c.lastName, c.firstName"} if the input is null or empty
     * @throws IllegalArgumentException if orderBy contains invalid column names
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String validateOrderBy(String orderBy) {
        if (orderBy == null || orderBy.trim().isEmpty()) {
            return "c.lastName, c.firstName";
        }

        StringBuilder validatedOrderBy = new StringBuilder();
        String[] orderByParts = orderBy.split(",");

        for (int i = 0; i < orderByParts.length; i++) {
            String part = orderByParts[i].trim();
            if (part.isEmpty()) continue;

            if (part.startsWith("c.")) {
                part = part.substring(2);
            }

            String[] columnAndOrder = part.split("\\s+");
            String column = columnAndOrder[0];
            String sortOrder = "";

            if (columnAndOrder.length > 1) {
                String order = columnAndOrder[1].toUpperCase();
                if ("ASC".equals(order) || "DESC".equals(order)) {
                    sortOrder = " " + order;
                }
            }

            String safeColumn = VALID_ORDER_BY_COLUMNS.get(column);
            if (safeColumn == null) {
                String truncated = column.length() > 50 ? column.substring(0, 50) : column;
                throw new IllegalArgumentException("Invalid sort column: " + truncated);
            }

            if (i > 0) {
                validatedOrderBy.append(", ");
            }
            validatedOrderBy.append("c.").append(safeColumn).append(sortOrder);
        }

        return validatedOrderBy.length() > 0 ? validatedOrderBy.toString() : "c.lastName, c.firstName";
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public <T extends Contact> T findForUpdate(Class<T> kind, int id) {
        return entityManager.find(kind, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void mergeActive(Contact edited) {
        // Check the database at write time, even when the persistence context already
        // holds a detached editor's earlier snapshot. Both types share this table.
        var active = entityManager.createQuery(
                "select c from Contact c where c.id = :id and c.deleted = false", Contact.class)
                .setParameter("id", edited.getId())
                .setFlushMode(jakarta.persistence.FlushModeType.COMMIT)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        if (active.isEmpty()) {
            throw new org.springframework.dao.OptimisticLockingFailureException("Contact is no longer available");
        }
        merge(edited);
    }
}
