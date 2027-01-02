/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.DrugReason;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Assembles {@link SelectReasonViewModel} for the Rx indication popup without JSP scriptlets or bean lookups.
 *
 * @since 2027-01-01
 */
@Service
public class SelectReasonViewModelAssembler {

    private final DxresearchDAO dxResearchDao;
    private final Icd9Dao icd9Dao;
    private final DrugReasonDao drugReasonDao;
    private final CodingSystemManager codingSystemManager;

    /**
     * Creates a new assembler with constructor-injected dependencies.
     *
     * @param dxResearchDao DxresearchDAO for patient diagnosis registry entries
     * @param icd9Dao Icd9Dao for ICD-9 description lookups
     * @param drugReasonDao DrugReasonDao for active drug indication lookups
     * @param codingSystemManager CodingSystemManager for code descriptions
     */
    public SelectReasonViewModelAssembler(DxresearchDAO dxResearchDao, Icd9Dao icd9Dao,
            DrugReasonDao drugReasonDao, CodingSystemManager codingSystemManager) {
        this.dxResearchDao = dxResearchDao;
        this.icd9Dao = icd9Dao;
        this.drugReasonDao = drugReasonDao;
        this.codingSystemManager = codingSystemManager;
    }

    /**
     * Builds the view model for the SelectReason popup.
     *
     * @param drugId Integer medication identifier
     * @param demographicNo int patient demographic number
     * @param message String optional validation or status message
     * @param contextPath String servlet context path
     * @return SelectReasonViewModel ready for JSTL rendering
     */
    public SelectReasonViewModel assemble(Integer drugId, int demographicNo, String message, String contextPath) {
        List<SelectReasonViewModel.DxEntry> dxEntries = new ArrayList<>();
        List<Dxresearch> dxList = dxResearchDao.getByDemographicNo(demographicNo);
        if (dxList != null) {
            for (Dxresearch dx : dxList) {
                String code = dx.getDxresearchCode();
                String description = resolveIcd9Description(code);
                dxEntries.add(new SelectReasonViewModel.DxEntry(
                        code,
                        description,
                        StringUtils.maxLenString(description, 10, 6, StringUtils.ELLIPSIS),
                        code + " - " + description));
            }
        }

        List<SelectReasonViewModel.ReasonEntry> reasonEntries = new ArrayList<>();
        List<DrugReason> drugReasons = drugId == null ? List.of() : drugReasonDao.getReasonsForDrugID(drugId, true);
        if (drugReasons != null) {
            for (DrugReason reason : drugReasons) {
                String descr = org.apache.commons.lang3.StringUtils.trimToEmpty(
                        codingSystemManager.getCodeDescription(reason.getCodingSystem(), reason.getCode()));
                reasonEntries.add(new SelectReasonViewModel.ReasonEntry(
                        reason.getId(),
                        reason.getCodingSystem(),
                        reason.getCode(),
                        descr,
                        reason.getComments(),
                        Boolean.TRUE.equals(reason.getPrimaryReasonFlag()),
                        reason.getProviderNo(),
                        Objects.toString(reason.getDateCoded(), ""),
                        "archive" + reason.getId()));
            }
        }

        return new SelectReasonViewModel(
                String.valueOf(demographicNo),
                Objects.toString(drugId, ""),
                message,
                new SelectReasonViewModel.Settings(Objects.toString(contextPath, "")),
                dxEntries,
                reasonEntries);
    }

    private String resolveIcd9Description(String code) {
        try {
            List<Icd9> matches = icd9Dao.getIcd9Code(code);
            if (matches != null && !matches.isEmpty() && matches.get(0).getDescription() != null) {
                return matches.get(0).getDescription();
            }
        } catch (Exception dxException) {
            MiscUtils.getLogger().error("ICD9 Code not found: {}", LogSafe.exceptionTrace(dxException));
        }
        return "N/A";
    }
}
