/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.DxRegistedPTInfo;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.dxresearch.bean.dxCodeSearchBean;

/**
 * Disease Registry entries. The CDS export reads a patient's entries through
 * {@link CdsExportPatientTableReadSupport.Plan#DISEASE_REGISTRY} and the public code-table
 * descriptions they name through {@link CdsExportDiagnosisCodeReadSupport}.
 */
public interface DxresearchDAO extends AbstractDao<Dxresearch>, CdsExportPatientTableReadDao {

    /** The allowlisted code-table rows this patient's current entries and episodes name. */
    List<io.github.carlos_emr.carlos.commn.dto.CdsExportDiagnosisCodeReferenceDto>
            readCdsExportDiagnosisCodeReferences(int patient);

    record CdmPatientRow(String demographicNo, String providerNo, String diagnosisCode) { }

    List<CdmPatientRow> findActiveCdmPatients(List<String> codes);
    List<DxRegistedPTInfo> getPatientRegisted(List<Dxresearch> dList, List<String> doctorList);

    List<DxRegistedPTInfo> patientRegistedDistincted(List<dxCodeSearchBean> searchItems, List<String> doctorList);

    List<DxRegistedPTInfo> patientRegistedAll(List<dxCodeSearchBean> searchItems, List<String> doctorList);

    List<DxRegistedPTInfo> patientRegistedActive(List<dxCodeSearchBean> searchItems, List<String> doctorList);

    List<DxRegistedPTInfo> patientRegistedResolve(List<dxCodeSearchBean> searchItems, List<String> doctorList);

    List<DxRegistedPTInfo> patientRegistedDeleted(List<dxCodeSearchBean> searchItems, List<String> doctorList);

    List<Dxresearch> getDxResearchItemsByPatient(Integer demographicNo);

    void save(Dxresearch d);

    List<Dxresearch> getByDemographicNo(int demographicNo);

    List<Dxresearch> find(int demographicNo, String codeType, String code);

    List<Dxresearch> findActive(String codeType, String code);

    boolean entryExists(int demographicNo, String codeType, String code);

    /**
     * Reuses a matching entry through commit, promoting a generated entry for an explicit add.
     * The caller must run at read committed and insert the requested entry if this returns false.
     */
    boolean reuseEntry(Dxresearch requested);

    boolean activeEntryExists(int demographicNo, String codeType, String code);

    /** Atomically inserts an active diagnosis, returning null for an existing diagnosis or missing patient. */
    Integer persistActiveIfAbsent(Dxresearch diagnosis);

    void removeAllAssociationEntries();

    /** The ids of the registry entries an issue association added ({@code association = 1}). */
    List<Integer> findAssociationEntryIds();

    /** A registry entry an issue association added: its id, patient, diagnosis code and coding system. */
    record AssociationEntry(Integer id, Integer demographicNo, String code, String codingSystem) {
    }

    /**
     * The registry entries an issue association added ({@code association = 1}), with the patient and diagnosis of
     * each, so the association rebuild can tell whose entries it deletes and does not add again.
     */
    List<AssociationEntry> findAssociationEntries();

    /**
     * Deletes the entries with these ids that an issue association added ({@code association = 1}); an entry that
     * is no longer one is left alone.
     *
     * @param ids entry ids, as {@link #findAssociationEntryIds()} returned them; nothing is done when empty
     */
    void removeAssociationEntries(Collection<Integer> ids);

    List<Object[]> findResearchAndCodingSystemByDemographicAndCondingSystem(String codingSystem, String demographicNo);

    List<Dxresearch> getByDemographicNoSince(int demographicNo, Date lastUpdateDate);

    List<Integer> getByDemographicNoSince(Date lastUpdateDate);

    List<Dxresearch> findNonDeletedByDemographicNo(Integer demographicNo);

    String getDescription(String codingSystem, String code);

    public List<Dxresearch> findByDemographicNoResearchCodeAndCodingSystem(Integer demographicNo, String dxresearchCode, String codingSystem);

    /**
     * The entry as it is stored now, locked until the end of the transaction. Whoever changes an entry and stores the
     * whole row takes it from here, so that the change of somebody else is kept.
     *
     * @return {@code null} if there is no such entry
     */
    Dxresearch findForUpdate(Integer id);

    public List<dxCodeSearchBean> getQuickListItems(String quickListName);

    public List<Object[]> getDataForInrReport(Date fromDate, Date toDate);

    Integer countResearches(String researchCode, Date sdate, Date edate);

    Integer countBillingResearches(String researchCode, String diagCode, String creator, Date sdate, Date edate);
}
