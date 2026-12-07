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


/*
 * MeasurementMapConfig.java
 *
 * Created on September 28, 2007, 10:15 PM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.data;

import java.util.*;

import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * @author wrighd
 */
public class MeasurementMapConfig {

    private final MeasurementMapDao measurementMapDao = SpringUtils.getBean(MeasurementMapDao.class);
    private final MeasurementsExtDao measurementsExtDao = SpringUtils.getBean(MeasurementsExtDao.class);

    public MeasurementMapConfig() {
    }

    public List<String> getLabTypes() {
        return measurementMapDao.findDistinctLabTypes();
    }

    public List<HashMap<String, String>> getMappedCodesFromLoincCodes(String loincCode) {
        List<HashMap<String, String>> ret = new LinkedList<>();

        for (MeasurementMap map : measurementMapDao.findByLoincCode(loincCode)) {
            HashMap<String, String> ht = new HashMap<String, String>();
            ht.put("id", map.getId().toString());
            ht.put("loinc_code", map.getLoincCode());
            ht.put("ident_code", map.getIdentCode());
            ht.put("name", map.getName());
            ht.put("lab_type", map.getLabType());
            ret.add(ht);
        }
        return ret;
    }

    public HashMap<String, HashMap<String, String>> getMappedCodesFromLoincCodesHash(String loincCode) {
        HashMap<String, HashMap<String, String>> ret = new HashMap<String, HashMap<String, String>>();

        for (MeasurementMap map : measurementMapDao.findByLoincCode(loincCode)) {
            HashMap<String, String> ht = new HashMap<String, String>();
            ht.put("id", map.getId().toString());
            ht.put("loinc_code", map.getLoincCode());
            ht.put("ident_code", map.getIdentCode());
            ht.put("name", map.getName());
            ht.put("lab_type", map.getLabType());
            ret.put(map.getLabType(), ht);
        }
        return ret;
    }

    public List<String> getDistinctLoincCodes() {
        List<String> results = measurementMapDao.findDistinctLoincCodes();
        Collections.sort(results);
        return results;
    }

    public String getLoincCodeByIdentCode(String identifier) {
        if (identifier != null && identifier.trim().length() > 0) {

            for (MeasurementMap map : measurementMapDao.getMapsByIdent(identifier)) {
                return map.getLoincCode();
            }
        }
        return null;
    }

    public boolean isTypeMappedToLoinc(String measurementType) {
        int size = measurementMapDao.getMapsByIdent(measurementType).size();
        if (size > 0)
            return true;
        return false;
    }

    public LoincMapEntry getLoincMapEntryByIdentCode(String identCode) {
        for (MeasurementMap map : measurementMapDao.getMapsByIdent(identCode)) {
            LoincMapEntry loincMapEntry = new LoincMapEntry();
            loincMapEntry.setId(map.getId().toString());
            loincMapEntry.setLoincCode(map.getLoincCode());
            loincMapEntry.setIdentCode(map.getIdentCode());
            loincMapEntry.setName(map.getName());
            loincMapEntry.setLabType(map.getLabType());
            return loincMapEntry;
        }

        return null;
    }

    public List<MeasurementMap> getLoincCodes(String searchString) {
        searchString = "%" + searchString.replaceAll("\\s", "%") + "%";
        return measurementMapDao.searchMeasurementsByName(searchString);
    }

    public List<MeasurementMap> getMeasurementMap(String searchString) {
        searchString = "%" + searchString.replaceAll("\\s", "%") + "%";
        return measurementMapDao.findMeasurementsByName(searchString);
    }

    /**
     * Return List of maps containing an identifier and association object.
     * ie: List["type": type, "identifier": identifier, "name": name]
     */
    /**
     * The observation codes that still need a flowsheet mapping, each with the source feed that
     * sent it, for the mapping administration pages.
     *
     * <p>A code is listed when a reading stored without a flowsheet type carries it and its feed
     * still has no single flowsheet destination for it (unknown or ambiguous codes stay listed).
     * {@code MAP_BY_IDENTIFIER_AND_NAME} applies the same name rule as filing. An ExcellerisON code
     * is not listed when filing would now resolve it through the canonical PATHL7 LOINC dictionary
     * (see {@link MeasurementMapDao#findOntarioFlowsheet}). The reading's OBX-3 coding system is
     * not stored, so that check assumes a standard or unspecified system; a clinic's own
     * ExcellerisON mapping for the code always takes precedence.</p>
     *
     * @return distinct feed, identifier and name triples, ordered by feed, identifier and name
     */
    public List<UnmappedLabCode> getUnmappedMeasurements() {
        boolean matchName = Boolean.parseBoolean(CarlosProperties.getInstance().getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false"));
        return measurementsExtDao.findUnmappedLabCodes(matchName).stream()
                .map(row -> new UnmappedLabCode(row[0], row[1], row[2]))
                .filter(code -> !resolvedByCanonicalLoinc(code, matchName))
                .toList();
    }

    private boolean resolvedByCanonicalLoinc(UnmappedLabCode code, boolean matchName) {
        return MeasurementMap.LAB_TYPE.ExcellerisON.name().equals(code.type())
                && !measurementMapDao.findOntarioFlowsheet(code.identifier(), matchName ? code.name() : null, true).isEmpty();
    }

    /** Retains the source-filtered API used by older mapping views. */
    public ArrayList<HashMap<String, String>> getUnmappedMeasurements(String type) {
        var result = new ArrayList<HashMap<String, String>>();
        for (var code : getUnmappedMeasurements()) {
            if (type == null || type.isBlank() || type.equals(code.type())) {
                result.add(new HashMap<>(Map.of("type", code.type(), "identifier", code.identifier(), "name", code.name())));
            }
        }
        return result;
    }

    /** One unmapped observation code: its source feed, identifier and observation name. */
    public record UnmappedLabCode(String type, String identifier, String name) {}

    public void mapMeasurement(String identifier, String loinc, String name, String type) {
        MeasurementMap mm = new MeasurementMap();
        mm.setLoincCode(loinc);
        mm.setIdentCode(identifier);
        mm.setName(name);
        mm.setLabType(type);
        measurementMapDao.persist(mm);
    }

    public void removeMapping(String id, String provider_no) {
        String ident_code = "";
        String loinc_code = "";
        String name = "";
        String lab_type = "";

        MeasurementMap map = measurementMapDao.find(Integer.parseInt(id));
        if (map != null) {
            ident_code = map.getIdentCode();
            loinc_code = map.getLoincCode();
            name = map.getName();
            lab_type = map.getLabType();


            measurementMapDao.remove(map.getId());

            RecycleBin rb = new RecycleBin();
            rb.setProviderNo(provider_no);
            rb.setUpdateDateTime(new Date());
            rb.setTableName("measurementMap");
            rb.setKeyword(id);
            rb.setTableContent("<id>" + id + "</id><ident_code>" + ident_code + "</ident_code><loinc_code>" + loinc_code + "</loinc_code><name>" + name + "</name><lab_type>" + lab_type + "</lab_type>");

            RecycleBinDao recycleBinDao = SpringUtils.getBean(RecycleBinDao.class);
            recycleBinDao.persist(rb);
        }
    }

    /**
     * Only one identifier per type is allowed to be mapped to a single loinc code
     * Return true if there is already an identifier mapped to the loinc code.
     */
    public boolean checkLoincMapping(String loinc, String type) {
        List<MeasurementMap> maps = measurementMapDao.findByLoincCodeAndLabType(loinc, type);
        return maps.size() > 0;
    }


    public class mapping {
        public String code;
        public String name;

    }

}
