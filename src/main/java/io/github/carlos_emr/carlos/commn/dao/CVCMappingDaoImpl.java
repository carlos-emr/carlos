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

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;

import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.commn.model.CVCMapping;
import io.github.carlos_emr.carlos.prevention.PreventionTypeAliases;
import org.springframework.stereotype.Repository;

@Repository
public class CVCMappingDaoImpl extends AbstractDaoImpl<CVCMapping> implements CVCMappingDao {

    public CVCMappingDaoImpl() {
        super(CVCMapping.class);
    }

    @Override
    public CVCMapping findByOscarName(String oscarName) {
        // The unattended CDS importer must use the configured name. A preferred
        // retired alias must not suppress the configured healthCanadaType.
        return findMultipleByOscarName(oscarName).stream()
                .filter(mapping -> Objects.equals(oscarName, mapping.getOscarName()))
                .findFirst().orElse(null);
    }

    public CVCMapping findBySnomedId(String cvcSnomedId) {
        Query query = entityManager.createQuery("SELECT x FROM CVCMapping x WHERE x.cvcSnomedId = :cvcSnomedId");
        query.setParameter("cvcSnomedId", cvcSnomedId);

        return this.getSingleResultOrNull(query);
    }

    @Override
    public List<CVCMapping> findMultipleByOscarName(String oscarName) {
        List<String> names = PreventionTypeAliases.storedNames(oscarName);
        if (names.isEmpty()) {
            return List.of();
        }
        // Import retains the clinic's original names. MariaDB can match dTap and
        // DTaP on the same query even though they denote different vaccines.
        List<CVCMapping> mappings = entityManager.createQuery(
                        "SELECT x FROM CVCMapping x WHERE x.oscarName IN :names ORDER BY x.id", CVCMapping.class)
                .setParameter("names", names)
                .getResultList().stream()
                .filter(mapping -> names.contains(mapping.getOscarName()))
                .toList();
        if (mappings.size() < 2) {
            return mappings;
        }
        // The chart and prevention pages open a chooser for multiple candidates.
        // Agreeing aliases are one choice even if the vaccine is no longer available.
        CVCMapping first = mappings.getFirst();
        for (CVCMapping mapping : mappings) {
            if (disagree(first, mapping)) {
                return mappings;
            }
        }
        // Only a preference saved under the configured name may replace that choice.
        return List.of(mappings.stream().filter(mapping -> oscarName.equals(mapping.getOscarName()))
                .findFirst().orElse(first));
    }

    private static boolean disagree(CVCMapping first, CVCMapping other) {
        return !Objects.equals(first.getCvcSnomedId(), other.getCvcSnomedId())
                || !Objects.equals(first.getPreferCVC(), other.getPreferCVC());
    }

    @Override
    public Set<String> findAmbiguousPreventionTypes() {
        Map<String, CVCMapping> first = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        for (CVCMapping mapping : entityManager.createQuery("select m from CVCMapping m", CVCMapping.class).getResultList()) {
            String type = PreventionTypeAliases.current(mapping.getOscarName());
            CVCMapping previous = first.putIfAbsent(type, mapping);
            if (previous != null && disagree(previous, mapping)) {
                ambiguous.addAll(PreventionTypeAliases.storedNames(type));
            }
        }
        return ambiguous;
    }

    /** Bounded public vocabulary capture inside the owning read-only patient snapshot. */
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return CdsExportNativeMetadataReadSupport.read(entityManager, CdsExportNativeMetadataReadSupport.Table.CVC_MAPPING);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return CdsExportPatientTableReadSupport.schema(entityManager, CdsExportPatientTableReadSupport.Plan.CVC_MAPPING);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return CdsExportPatientTableReadSupport.count(entityManager, CdsExportPatientTableReadSupport.Plan.CVC_MAPPING, patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return CdsExportPatientTableReadSupport.page(entityManager, CdsExportPatientTableReadSupport.Plan.CVC_MAPPING, patient, afterId, limit);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return CdsExportPatientTableReadSupport.chunk(entityManager, CdsExportPatientTableReadSupport.Plan.CVC_MAPPING, patient, rowId, column, offset, length);
    }


}
