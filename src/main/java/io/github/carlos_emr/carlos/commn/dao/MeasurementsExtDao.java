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

import java.util.HashMap;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;

public interface MeasurementsExtDao extends AbstractDao<MeasurementsExt>, CdsExportPatientTableReadDao {
    List<MeasurementsExt> getMeasurementsExtByMeasurementId(Integer measurementId);

    HashMap<String, MeasurementsExt> getMeasurementsExtMapByMeasurementId(Integer measurementId);

    List<MeasurementsExt> getMeasurementsExtListByMeasurementIdList(List<Integer> measurementIdList);

    List<MeasurementsExt> findByMeasurementIdsAndKey(List<Integer> measurementIds, String key);

    MeasurementsExt getMeasurementsExtByMeasurementIdAndKeyVal(Integer measurementId, String keyVal);

    Integer getMeasurementIdByKeyValue(String key, String value);

    public Integer getMeasurementIdByLabNoAndTestName(String labNo, String testName); //new

    List<MeasurementsExt> findByKeyValue(String key, String value);

    List<Integer> findUnmappedMeasuremntIds(List<String> excludeList);

    /**
     * The observation codes of stored readings that have no flowsheet type and whose source feed
     * still has no single flowsheet destination for them, for mapping administration.
     *
     * @param matchName whether a mapping must also match the observation name
     *                  ({@code MAP_BY_IDENTIFIER_AND_NAME})
     * @return distinct {@code [feed, identifier, name]} rows (name empty when none was stored),
     *         ordered by feed, identifier and name
     */
    List<String[]> findUnmappedLabCodes(boolean matchName);
}
