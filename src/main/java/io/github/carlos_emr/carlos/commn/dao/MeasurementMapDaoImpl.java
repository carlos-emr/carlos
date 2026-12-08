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

import java.util.List;

import jakarta.persistence.Query;
import org.apache.commons.validator.routines.checkdigit.LuhnCheckDigit;

import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import org.springframework.stereotype.Repository;

@Repository
public class MeasurementMapDaoImpl extends AbstractDaoImpl<MeasurementMap> implements MeasurementMapDao {

    public MeasurementMapDaoImpl() {
        super(MeasurementMap.class);
    }

    @Override
    public void addMeasurementMap(MeasurementMap measurementMap) {
        if (measurementMap.getId() == null)
            persist(measurementMap);
        else
            merge(measurementMap);
    }

    @Override
    public List<MeasurementMap> getAllMaps() {
        String queryStr = "select m FROM MeasurementMap m";
        Query q = entityManager.createQuery(queryStr);

        @SuppressWarnings("unchecked")
        List<MeasurementMap> rs = q.getResultList();

        return rs;
    }

    @Override
    public List<MeasurementMap> getMapsByIdent(String identCode) {
        String queryStr = "select m FROM MeasurementMap m WHERE m.identCode=?1 ORDER BY m.id";
        Query q = entityManager.createQuery(queryStr);
        q.setParameter(1, identCode);

        @SuppressWarnings("unchecked")
        List<MeasurementMap> rs = q.getResultList();

        return rs;
    }

    @Override
    public List<MeasurementMap> findByLoincCode(String loincCode) {
        return getMapsByLoinc(loincCode);
    }

    @Override
    public List<MeasurementMap> getMapsByLoinc(String loinc) {
        String queryStr = "select m FROM MeasurementMap m WHERE m.loincCode=?1";
        Query q = entityManager.createQuery(queryStr);
        q.setParameter(1, loinc);

        @SuppressWarnings("unchecked")
        List<MeasurementMap> rs = q.getResultList();

        return rs;
    }

    @Override
    public List<MeasurementMap> findByLoincCodeAndLabType(String loincCode, String labType) {
        String queryStr = "select m FROM MeasurementMap m WHERE m.loincCode=?1 and m.labType=?2";
        Query q = entityManager.createQuery(queryStr);
        q.setParameter(1, loincCode);
        q.setParameter(2, labType);

        @SuppressWarnings("unchecked")
        List<MeasurementMap> rs = q.getResultList();

        return rs;
    }

    @Override
    public MeasurementMap findByLonicCodeLabTypeAndMeasurementName(String loincCode, String labType,
                                                                   String measurementName) {
        String queryStr = "SELECT m FROM MeasurementMap m WHERE m.loincCode = ?1 AND m.labType = ?2 AND m.name = ?3";
        Query q = entityManager.createQuery(queryStr);
        q.setParameter(1, loincCode);
        q.setParameter(2, labType);
        q.setParameter(3, measurementName);
        List<MeasurementMap> resultList = q.getResultList();
        if (resultList.isEmpty()) {
            return null;
        } else {
            return resultList.get(0);
        }
    }

    @Override
    public List<String> findDistinctLabTypes() {
        String queryStr = "select distinct(m.labType) FROM MeasurementMap m";
        Query q = entityManager.createQuery(queryStr);

        @SuppressWarnings("unchecked")
        List<String> rs = q.getResultList();

        return rs;
    }

    @Override
    public List<String> findDistinctLoincCodes() {
        String queryStr = "select distinct(m.loincCode) FROM MeasurementMap m";
        Query q = entityManager.createQuery(queryStr);

        @SuppressWarnings("unchecked")
        List<String> rs = q.getResultList();

        return rs;
    }

    @Override
    public List<String> findDistinctLoincCodesByLabType(MeasurementMap.LAB_TYPE lab_type) {
        String queryStr = "select distinct(m.loincCode) FROM MeasurementMap m WHERE m.labType LIKE ?1";
        Query q = entityManager.createQuery(queryStr);
        q.setParameter(1, lab_type.name());
        @SuppressWarnings("unchecked")
        List<String> rs = q.getResultList();

        return rs;
    }

    /**
     * Finds measurements for the specified lab type and ident code
     *
     * @param labType Lab type to find
     * @param idCode  Ident code to find
     * @return Returns a list of triples holding {@link MeasurementMap},
     * {@link MeasurementMap}, {@link MeasurementType}
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> findMeasurements(String labType, String idCode, String name) {
        String sql = "SELECT a, b, type FROM MeasurementMap a, MeasurementMap b, " + MeasurementType.class.getSimpleName() + " type WHERE b.labType = ?1 AND (a.labType IS NULL OR a.labType <> 'ExcellerisON') AND a.identCode = ?2 AND a.name LIKE ?3 AND a.loincCode = b.loincCode AND type.type = b.identCode";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, labType);
        q.setParameter(2, idCode);
        q.setParameter(3, name);
        return q.getResultList();
    }

    @Override
    public List<Object[]> findOntarioFlowsheet(String identifier, String observationName, boolean sharedLoinc) {
        boolean loinc = identifier.matches("[0-9]{1,7}-[0-9]")
                && LuhnCheckDigit.LUHN_CHECK_DIGIT.isValid(identifier.replace("-", ""));
        // A clinic's Ontario code always owns the decision, even if it is unmapped to a
        // flowsheet or its observation name differs. PATHL7 also holds the stock LOINC dictionary.
        List<String> codes = entityManager.createQuery("""
                select distinct m.loincCode from MeasurementMap m
                where m.identCode = :code and (:name is null or m.name = :name) and
                  (m.labType = 'ExcellerisON' or
                   (:shared = true and m.labType = 'PATHL7' and m.loincCode = m.identCode
                    and not exists (select x.id from MeasurementMap x
                                    where x.labType = 'ExcellerisON' and x.identCode = :code)))
                order by m.loincCode
                """, String.class).setParameter("code", identifier).setParameter("name", observationName)
                .setParameter("shared", sharedLoinc && loinc)
                .setMaxResults(2).getResultList();
        if (codes.isEmpty() && !loinc) {
            // Before ExcellerisON had its own type the mapping page saved every lab's codes as
            // PATHL7, so an Ontario clinic's mapping of a local code made then is a PATHL7 row.
            // Without this an upgrade silently stopped filing those results to flowsheets. Only
            // the clinic's own mappings qualify (the stock dictionary maps LOINC codes to
            // themselves), never over an Ontario mapping, and only to one LOINC code.
            codes = entityManager.createQuery("""
                    select distinct m.loincCode from MeasurementMap m
                    where m.identCode = :code and (:name is null or m.name = :name)
                      and m.labType = 'PATHL7' and m.loincCode <> m.identCode
                      and not exists (select x.id from MeasurementMap x
                                      where x.labType = 'ExcellerisON' and x.identCode = :code)
                    order by m.loincCode
                    """, String.class).setParameter("code", identifier).setParameter("name", observationName)
                    .setMaxResults(2).getResultList();
        }
        if (codes.size() != 1 || codes.getFirst() == null) return List.of();
        List<Object[]> destinations = entityManager.createQuery("""
                select distinct t.type, t.measuringInstruction from MeasurementMap m, MeasurementType t
                where m.loincCode = :code and m.labType = 'FLOWSHEET' and m.identCode = t.type
                order by t.type, t.measuringInstruction
                """, Object[].class).setParameter("code", codes.getFirst()).setMaxResults(2).getResultList();
        return destinations.size() == 1 ? destinations : List.of();
    }

    @Override
    public List<MeasurementMap> findMeasurementsByName(String searchString) {
        String sql = "SELECT DISTINCT b FROM MeasurementMap b WHERE b.name LIKE ?1 ORDER BY b.name";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, searchString);

        return q.getResultList();
    }

    @Override
    public List<MeasurementMap> searchMeasurementsByName(String searchString) {
        String sql = "SELECT DISTINCT b FROM MeasurementMap b WHERE b.loincCode = b.identCode and b.name LIKE ?1 ORDER BY b.name";
        Query q = entityManager.createQuery(sql);
        q.setParameter(1, searchString);

        return q.getResultList();
    }

}
