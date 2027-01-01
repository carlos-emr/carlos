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
 * Modifications by CARLOS Contributors, 2026: derived from dxResearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.QuickList;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.DiagnosisRow;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.QuickListItem;
import io.github.carlos_emr.carlos.dxresearch.pageUtil.DxResearchViewModel.QuickListOption;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Builds {@link DxResearchViewModel} instances for {@code dxResearch.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class DxResearchViewModelAssembler {

    private static final String RESOLVED_DELETE_CONFIRM = "Are you sure you would like to delete this?";

    private final DxresearchDAO dxresearchDao;
    private final QuickListDao quickListDao;
    private final DemographicManager demographicManager;
    private final SecurityInfoManager securityInfoManager;

    /**
     * Creates the Disease Registry view model assembler.
     *
     * @param dxresearchDao       DxresearchDAO used to read the patient's diagnoses
     * @param quickListDao        QuickListDao used to read quick list names and items
     * @param demographicManager  DemographicManager used to read the patient header label
     * @param securityInfoManager SecurityInfoManager used to compute code and quick-list write flags
     */
    public DxResearchViewModelAssembler(DxresearchDAO dxresearchDao, QuickListDao quickListDao,
            DemographicManager demographicManager, SecurityInfoManager securityInfoManager) {
        this.dxresearchDao = dxresearchDao;
        this.quickListDao = quickListDao;
        this.demographicManager = demographicManager;
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Assembles the complete view model for {@code dxResearch.jsp}.
     *
     * @param user          LoggedInInfo authenticated caller
     * @param demographicNo int patient demographic number
     * @param providerNo    String provider number preserved verbatim as a string
     * @param quickList     String requested quick list name, or {@code null}/empty to use the default list
     * @param locale        Locale request locale used for patient age formatting
     * @return DxResearchViewModel immutable view model for rendering
     */
    public DxResearchViewModel assemble(LoggedInInfo user, int demographicNo, String providerNo,
            String quickList, Locale locale) {
        boolean disable = !OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_dxresearch", "_dx.code", SecurityInfoManager.WRITE, null);
        boolean showQuicklist = OscarRoleObjectPrivilege.hasPrivilegeWithOptionalOverride(
                securityInfoManager, user, "_dxresearch", "_dx.quicklist", SecurityInfoManager.WRITE, null);

        String[] codingSystems = new dxResearchCodingSystem().getCodingSystems();
        List<DiagnosisRow> diagnoses = loadDiagnoses(String.valueOf(demographicNo), codingSystems);
        String defaultQuickList = CarlosProperties.getInstance().getProperty("DX_QUICK_LIST_DEFAULT");
        List<QuickList> storedLists = quickListDao.findByCodingSystem(null);
        List<String> listNames = new ArrayList<>();
        String fallbackQuickList = null;
        if (storedLists != null) {
            for (QuickList entry : storedLists) {
                if (entry == null || entry.getQuickListName() == null) {
                    continue;
                }
                String name = entry.getQuickListName();
                listNames.add(name);
                if (name.equals(defaultQuickList) || fallbackQuickList == null) {
                    fallbackQuickList = name;
                }
            }
        }
        String offered = StringUtils.defaultString(StringUtils.defaultIfEmpty(quickList, fallbackQuickList));
        List<QuickListOption> quickListOptions = new ArrayList<>(listNames.size());
        for (String name : listNames) {
            quickListOptions.add(new QuickListOption(name, name.equals(offered)));
        }
        List<QuickListItem> quickListItems = offered.isEmpty()
                ? List.of()
                : loadQuickListItems(offered, codingSystems);

        return new DxResearchViewModel(
                demographicNo,
                StringUtils.defaultString(providerNo),
                patientNameAge(user, demographicNo, locale),
                disable,
                showQuicklist,
                List.of(codingSystems),
                diagnoses,
                quickListOptions,
                quickListItems,
                offered);
    }

    private List<DiagnosisRow> loadDiagnoses(String demographicNo, String[] codingSystems) {
        List<DiagnosisRow> diagnoses = new ArrayList<>();
        for (String codingSystem : codingSystems) {
            List<Object[]> rows = dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(
                    codingSystem, demographicNo);
            if (rows == null) {
                continue;
            }
            for (Object[] row : rows) {
                String startDate = String.valueOf(row[0]);
                String updateDate = String.valueOf(row[1]);
                String description = String.valueOf(row[2]);
                String code = String.valueOf(row[3]);
                String dxResearchNo = String.valueOf(row[4]);
                String status = String.valueOf(row[5]);
                String lastChanged = updateDate.length() >= 10 ? updateDate.substring(0, 10) : updateDate;
                String confirmMessage = "A".equals(status)
                        ? "Are you sure you would like to delete: " + description + " ?"
                        : RESOLVED_DELETE_CONFIRM;
                diagnoses.add(new DiagnosisRow(
                        dxResearchNo, codingSystem, code, description, startDate, lastChanged, status, confirmMessage));
            }
        }
        return diagnoses;
    }

    private List<QuickListItem> loadQuickListItems(String quickListName, String[] codingSystems) {
        List<QuickListItem> items = new ArrayList<>();
        for (String codingSystem : codingSystems) {
            List<Object[]> rows = quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(
                    codingSystem, quickListName);
            if (rows == null) {
                continue;
            }
            for (Object[] row : rows) {
                items.add(new QuickListItem(codingSystem, String.valueOf(row[0]), String.valueOf(row[1])));
            }
        }
        return items;
    }

    private String patientNameAge(LoggedInInfo user, int demographicNo, Locale locale) {
        Demographic demographic = demographicManager.getDemographic(user, String.valueOf(demographicNo));
        if (demographic == null) {
            return "";
        }
        Locale effectiveLocale = locale != null ? locale
                : (user != null && user.getLocale() != null ? user.getLocale() : Locale.getDefault());
        String age = UtilDateUtilities.calcAge(
                UtilDateUtilities.calcDate(demographic.getYearOfBirth(), demographic.getMonthOfBirth(),
                        demographic.getDateOfBirth()),
                effectiveLocale);
        if (age == null) {
            age = "";
        }
        return demographic.getLastName() + ", " + demographic.getFirstName() + " " + demographic.getSex() + " " + age;
    }
}
