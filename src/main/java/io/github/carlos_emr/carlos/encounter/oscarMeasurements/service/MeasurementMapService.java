/**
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.service;

import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementMap;
import io.github.carlos_emr.carlos.commn.model.RecycleBin;

/**
 * Maps, removes, and replaces laboratory/flowsheet-to-LOINC measurement mappings inside service transactions.
 *
 * @since 2027-01-01
 */
@Service
public class MeasurementMapService {

    private final MeasurementMapDao measurementMapDao;
    private final RecycleBinDao recycleBinDao;

    public MeasurementMapService(MeasurementMapDao measurementMapDao, RecycleBinDao recycleBinDao) {
        this.measurementMapDao = measurementMapDao;
        this.recycleBinDao = recycleBinDao;
    }

    /**
     * Maps a code to a LOINC code for a laboratory type.
     *
     * @return {@code success}, {@code failure}, or {@code failedcheck} when the LOINC code is already mapped for that type
     */
    @Transactional
    public String map(String code, String labType, String name, String loincCode) {
        return doMap(code, labType, name, loincCode);
    }

    /** Removes a measurement mapping and archives it in the recycle bin. */
    @Transactional
    public void remove(int id, String providerNo) {
        doRemove(id, providerNo);
    }

    /**
     * Writes the new mapping before removing the old one in a single transaction so failure keeps the old row intact.
     *
     * @return {@code success}, {@code failure}, or {@code failedcheck}
     */
    @Transactional
    public String replace(int id, String code, String labType, String name, String loincCode, String providerNo) {
        String outcome = doMap(code, labType, name, loincCode);
        if ("success".equals(outcome)) {
            doRemove(id, providerNo);
        }
        return outcome;
    }

    private String doMap(String code, String labType, String name, String loincCode) {
        if (loincCode.isBlank() || "0".equals(loincCode)) {
            return "failure"; // The list says "None Selected".
        }
        if (!measurementMapDao.findByLoincCodeAndLabType(loincCode, labType).isEmpty()) {
            return "failedcheck";
        }
        MeasurementMap mapping = new MeasurementMap();
        mapping.setLoincCode(loincCode);
        mapping.setIdentCode(code);
        mapping.setName(name);
        mapping.setLabType(labType);
        measurementMapDao.persist(mapping);
        return "success";
    }

    private void doRemove(int id, String providerNo) {
        MeasurementMap existing = measurementMapDao.find(id);
        if (existing == null) {
            return;
        }
        String identCode = existing.getIdentCode();
        String loincCode = existing.getLoincCode();
        String name = existing.getName();
        String labType = existing.getLabType();

        measurementMapDao.remove(existing.getId());

        RecycleBin recycleBin = new RecycleBin();
        recycleBin.setProviderNo(providerNo);
        recycleBin.setUpdateDateTime(new Date());
        recycleBin.setTableName("measurementMap");
        recycleBin.setKeyword(String.valueOf(id));
        recycleBin.setTableContent("<id>" + id + "</id><ident_code>" + identCode + "</ident_code><loinc_code>"
                + loincCode + "</loinc_code><name>" + name + "</name><lab_type>" + labType + "</lab_type>");
        recycleBinDao.persist(recycleBin);
    }
}
