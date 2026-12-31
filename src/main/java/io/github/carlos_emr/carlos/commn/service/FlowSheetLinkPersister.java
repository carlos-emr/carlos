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
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: rewritten from FlowSheetDrug2Action.java.
 */
package io.github.carlos_emr.carlos.commn.service;

import java.time.Instant;
import java.util.Date;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.FlowSheetDrugDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetDxDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDrug;
import io.github.carlos_emr.carlos.commn.model.FlowSheetDx;

/**
 * Links the drugs and diagnoses of a patient to a flowsheet. Each is linked once.
 *
 * @since 2026-12-31
 */
@Service
public class FlowSheetLinkPersister {

    private final FlowSheetDrugDao drugs;
    private final FlowSheetDxDao diagnoses;

    public FlowSheetLinkPersister(FlowSheetDrugDao drugs, FlowSheetDxDao diagnoses) {
        this.drugs = drugs;
        this.diagnoses = diagnoses;
    }

    @Transactional
    public void linkDrug(String flowsheet, int patient, String atcCode, String userNo) {
        if (drugs.getFlowSheetDrugs(flowsheet, patient).stream().anyMatch(link -> atcCode.equals(link.getAtcCode()))) {
            return;
        }
        FlowSheetDrug link = new FlowSheetDrug();
        link.setFlowsheet(flowsheet);
        link.setAtcCode(atcCode);
        link.setProviderNo(userNo);
        link.setDemographicNo(patient);
        link.setCreateDate(Date.from(Instant.now()));
        drugs.persist(link);
    }

    @Transactional
    public void linkDiagnosis(String flowsheet, int patient, String codingSystem, String code, String userNo) {
        // The map has the coding system and the code in one text, as the page of the flowsheet reads it.
        if (diagnoses.getFlowSheetDxMap(flowsheet, patient).containsKey(codingSystem + code)) {
            return;
        }
        FlowSheetDx link = new FlowSheetDx();
        link.setFlowsheet(flowsheet);
        link.setDxCode(code);
        link.setDxCodeType(codingSystem);
        link.setProviderNo(userNo);
        link.setDemographicNo(patient);
        link.setCreateDate(Date.from(Instant.now()));
        diagnoses.persist(link);
    }
}
