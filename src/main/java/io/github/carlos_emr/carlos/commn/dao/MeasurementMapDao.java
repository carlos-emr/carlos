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

import io.github.carlos_emr.carlos.commn.model.MeasurementMap;

public interface MeasurementMapDao extends AbstractDao<MeasurementMap> {

    public void addMeasurementMap(MeasurementMap measurementMap);

    public List<MeasurementMap> getAllMaps();

    public List<MeasurementMap> getMapsByIdent(String identCode);

    public List<MeasurementMap> findByLoincCode(String loincCode);

    public List<MeasurementMap> getMapsByLoinc(String loinc);

    public List<MeasurementMap> findByLoincCodeAndLabType(String loincCode, String labType);

    public MeasurementMap findByLonicCodeLabTypeAndMeasurementName(String loincCode, String labType,
                                                                   String measurementName);

    public List<String> findDistinctLabTypes();

    public List<String> findDistinctLoincCodes();

    public List<String> findDistinctLoincCodesByLabType(MeasurementMap.LAB_TYPE lab_type);

    public List<Object[]> findMeasurements(String labType, String idCode, String name);

    /**
     * Resolves an ExcellerisON observation code to its single flowsheet destination.
     *
     * <p>A clinic's {@code ExcellerisON} mapping for the identifier always decides, even when it
     * has no flowsheet target. Only when the clinic has none may the stock PATHL7 LOINC dictionary
     * be used, and only for a canonical self-mapped code ({@code loinc_code = ident_code}) whose
     * identifier is a LOINC code with a valid check digit.</p>
     *
     * <p>Failing both, a local code (an identifier that is not a LOINC code) may be resolved by
     * the clinic's own PATHL7 mapping of it ({@code loinc_code <> ident_code}). Until
     * ExcellerisON had its own type the mapping page saved every lab's codes as PATHL7, so that
     * row is how a clinic that mapped its Ontario codes before upgrading still has them filed.
     * The same single-destination rule applies.</p>
     *
     * @param identifier the observation identifier (OBX-3.1), trimmed, never null
     * @param observationName the observation name (OBX-3.2) to match the mapping name against, or
     *                        {@code null} to match on the identifier alone
     *                        ({@code MAP_BY_IDENTIFIER_AND_NAME} off)
     * @param sharedLoinc whether the observation's coding system permits the canonical PATHL7
     *                    fallback (standard LOINC or unspecified)
     * @return a one-element list holding {@code [measurementType (String), measuringInstruction
     *         (String)]}, or an empty list when the code is unknown or maps to more than one LOINC
     *         code or flowsheet destination; the code then needs mapping
     */
    List<Object[]> findOntarioFlowsheet(String identifier, String observationName, boolean sharedLoinc);

    public List<MeasurementMap> findMeasurementsByName(String searchString);

    public List<MeasurementMap> searchMeasurementsByName(String searchString);
}
