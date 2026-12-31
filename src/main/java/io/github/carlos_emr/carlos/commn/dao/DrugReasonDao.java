/**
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

import java.util.Collection;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.DrugReason;

/**
 * Indications (reasons) of a prescription. The CDS export reads a patient's reasons through
 * {@link CdsExportPatientTableReadSupport.Plan#DRUG_REASONS}, after proving that every reason it
 * could miss agrees with its drug's owner
 * ({@link CdsExportPatientTableReadSupport#requireLocalDrugReasonAssociations}).
 */
public interface DrugReasonDao extends AbstractDao<DrugReason>, CdsExportPatientTableReadDao {

    boolean addNewDrugReason(DrugReason d);

    Boolean hasReason(Integer drugId, String codingSystem, String code, boolean onlyActive);

    List<DrugReason> getReasonsForDrugID(Integer drugId, boolean onlyActive);

    /**
     * Load non-archived reasons in reason ID order for each requested drug.
     * Drugs with no active reasons have no map entry.
     *
     * @param drugIds drug IDs from an authorized medication list
     * @return active reasons grouped by drug ID
     */
    Map<Integer, List<DrugReason>> findActiveReasonsByDrugIds(Collection<Integer> drugIds);

    List<DrugReason> getReasonsByIcd9CodeAndDemographicNo(String icd9Code, Integer demographicNo);
}
