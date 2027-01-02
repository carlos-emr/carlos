/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.dao.ImmunizationsDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Immunizations;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.CarlosImmunizationScheduleConfigViewModel.ConfigOption;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.CarlosImmunizationScheduleEditViewModel.ProviderOption;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.CarlosImmunizationScheduleViewModel.ScheduleCell;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.CarlosImmunizationScheduleViewModel.ScheduleRow;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.CarlosImmunizationScheduleViewModel.ScheduleSet;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilXML;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Assembles view models for the immunization schedule pages ({@code Schedule.jsp},
 * {@code ScheduleConfig.jsp}, and {@code ScheduleEdit.jsp}).
 *
 * @since 2026-12-31
 */
@Component
public class ImmunizationScheduleViewModelAssembler {

    private final SecurityInfoManager security;
    private final DemographicManager demographicManager;
    private final ImmunizationsDao immunizationsDao;
    private final ConfigImmunizationDao configImmunizationDao;
    private final ProviderDao providerDao;

    /**
     * Creates the assembler with its required collaborators.
     *
     * @param security              SecurityInfoManager patient record access checks
     * @param demographicManager    DemographicManager patient record lookup
     * @param immunizationsDao      ImmunizationsDao patient schedule lookup
     * @param configImmunizationDao ConfigImmunizationDao clinic template lookup
     * @param providerDao           ProviderDao active provider dropdown lookup
     */
    public ImmunizationScheduleViewModelAssembler(
            SecurityInfoManager security,
            DemographicManager demographicManager,
            ImmunizationsDao immunizationsDao,
            ConfigImmunizationDao configImmunizationDao,
            ProviderDao providerDao) {
        this.security = security;
        this.demographicManager = demographicManager;
        this.immunizationsDao = immunizationsDao;
        this.configImmunizationDao = configImmunizationDao;
        this.providerDao = providerDao;
    }

    /**
     * Assembles the schedule view model for one patient, or returns empty when the patient has no schedule yet.
     *
     * @param user        LoggedInInfo authenticated user session
     * @param demoNo      String validated canonical patient demographic number
     * @param contextPath String servlet context path
     * @param showDeleted boolean whether deleted sets are displayed
     * @return Optional view model, or empty if the patient should be redirected to set configuration
     */
    public Optional<CarlosImmunizationScheduleViewModel> assembleSchedule(
            LoggedInInfo user, String demoNo, String contextPath, boolean showDeleted) {
        Demographic demographic = requirePatient(user, demoNo);
        Immunizations currentSchedule = immunizationsDao.findCurrentByDemographicNo(Integer.parseInt(demoNo)).stream()
                .max(Comparator.comparing(Immunizations::getId))
                .orElse(null);
        String xml = currentSchedule == null ? null : currentSchedule.getImmunizations();
        if (xml == null) {
            return Optional.empty();
        }
        Document doc = UtilXML.parseXML(xml);
        if (doc == null || doc.getDocumentElement() == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        NodeList setNodes = doc.getDocumentElement().getElementsByTagName("immunizationSet");
        List<ScheduleSet> sets = new ArrayList<>(setNodes.getLength());
        for (int i = 0; i < setNodes.getLength(); i++) {
            sets.add(buildSet((Element) setNodes.item(i), i, showDeleted));
        }
        String base = contextPath == null ? "" : contextPath;
        return Optional.of(new CarlosImmunizationScheduleViewModel(
                demoNo,
                demographic.getLastName(),
                demographic.getFirstName(),
                demographic.getSex(),
                demographic.getAge(),
                currentSchedule.getId(),
                showDeleted,
                base + LocalAddress.of("/encounter/immunization/loadConfig").with("demographic_no", demoNo),
                base + LocalAddress.of("/encounter/immunization/showAllSets").with("demographic_no", demoNo),
                base + "/encounter/immunization/ViewScheduleEdit",
                base + "/encounter/immunization/deleteScheduleSet",
                base + "/encounter/immunization/restoreScheduleSet",
                sets));
    }

    /**
     * Assembles the template selection view model for one patient.
     *
     * @param user        LoggedInInfo authenticated user session
     * @param demoNo      String validated canonical patient demographic number
     * @param contextPath String servlet context path
     * @return CarlosImmunizationScheduleConfigViewModel populated with patient info and clinic templates
     */
    public CarlosImmunizationScheduleConfigViewModel assembleScheduleConfig(
            LoggedInInfo user, String demoNo, String contextPath) {
        Demographic demographic = requirePatient(user, demoNo);
        List<ConfigImmunization> configs = configImmunizationDao.findAll();
        List<ConfigOption> options = new ArrayList<>();
        if (configs != null) {
            for (ConfigImmunization cfg : configs) {
                options.add(new ConfigOption(String.valueOf(cfg.getId()), cfg.getName()));
            }
        }
        String base = contextPath == null ? "" : contextPath;
        return new CarlosImmunizationScheduleConfigViewModel(
                demoNo,
                demographic.getLastName(),
                demographic.getFirstName(),
                demographic.getSex(),
                demographic.getAge(),
                base + LocalAddress.of("/encounter/immunization/loadSchedule").with("demographic_no", demoNo),
                base + "/encounter/immunization/config/initConfig",
                options);
    }

    /**
     * Assembles the dose editor popup view model.
     *
     * @param user            LoggedInInfo authenticated user session
     * @param headerPatientNo Integer optional validated patient number for the header bar
     * @param node            String target field prefix in the opener form
     * @param immName         String optional immunization label
     * @return CarlosImmunizationScheduleEditViewModel populated with optional header info and providers
     */
    public CarlosImmunizationScheduleEditViewModel assembleScheduleEdit(
            LoggedInInfo user, Integer headerPatientNo, String node, String immName) {
        boolean hasHeaderPatient = false;
        String lastName = "";
        String firstName = "";
        String sex = "";
        String age = "";
        if (headerPatientNo != null) {
            Demographic headerPatient = requirePatient(user, String.valueOf(headerPatientNo));
            hasHeaderPatient = true;
            lastName = headerPatient.getLastName();
            firstName = headerPatient.getFirstName();
            sex = headerPatient.getSex();
            age = headerPatient.getAge();
        }
        List<Provider> activeProviders = providerDao.getActiveProviders();
        List<ProviderOption> providers = new ArrayList<>();
        if (activeProviders != null) {
            for (Provider p : activeProviders) {
                providers.add(new ProviderOption(p.getProviderNo(), p.getLastName() + ", " + p.getFirstName()));
            }
        }
        String loggedInProviderNo = user == null || user.getLoggedInProviderNo() == null
                ? "" : user.getLoggedInProviderNo();
        return new CarlosImmunizationScheduleEditViewModel(
                hasHeaderPatient,
                lastName,
                firstName,
                sex,
                age,
                node == null ? "" : node,
                immName == null ? "" : immName,
                loggedInProviderNo,
                providers);
    }

    private Demographic requirePatient(LoggedInInfo user, String demoNo) {
        if (!security.isAllowedAccessToPatientRecord(user, Integer.valueOf(demoNo))) {
            throw new SecurityException("Patient record access denied");
        }
        Demographic demographic = demographicManager.getDemographic(user, demoNo);
        if (demographic == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return demographic;
    }

    private static ScheduleSet buildSet(Element set, int setIndex, boolean showDeleted) {
        String status = set.getAttribute("status");
        boolean deleted = "deleted".equals(status);
        boolean visible = !deleted || showDeleted;

        boolean showHeaders = "true".equalsIgnoreCase(set.getAttribute("headers"));
        int colCount = -1;
        Element columnList = (Element) set.getElementsByTagName("columnList").item(0);
        NodeList columns = columnList == null ? null : columnList.getElementsByTagName("column");
        List<String> columnNames = new ArrayList<>();
        if (showHeaders && columns != null) {
            for (int j = 0; j < columns.getLength(); j++) {
                Element column = (Element) columns.item(j);
                columnNames.add(column.getAttribute("name"));
                colCount = j + 2;
            }
        }

        Element rowList = (Element) set.getElementsByTagName("rowList").item(0);
        NodeList rowNodes = rowList == null ? null : rowList.getElementsByTagName("row");
        List<ScheduleRow> rows = new ArrayList<>();
        if (rowNodes != null) {
            for (int j = 0; j < rowNodes.getLength(); j++) {
                rows.add(buildRow((Element) rowNodes.item(j), setIndex, j, colCount, columns));
            }
        }
        return new ScheduleSet(setIndex, set.getAttribute("name"), deleted, visible, showHeaders, columnNames, rows);
    }

    private static ScheduleRow buildRow(Element row, int setIndex, int rowIndex, int colCount, NodeList columns) {
        String sName = row.getAttribute("name");
        boolean editableName = sName.length() < 1;
        String nameFieldId = "tdSet" + setIndex + "_Row" + rowIndex + "_name";

        List<ScheduleCell> rowCells = new ArrayList<>();
        NodeList cellNodes = row.getElementsByTagName("cell");
        if (colCount > 0) {
            int n = 0;
            for (int k = 1; k < colCount; k++) {
                Element cell = (Element) cellNodes.item(n);
                if (cell != null && String.valueOf(k).equals(cell.getAttribute("index"))) {
                    String fieldId = "tdSet" + setIndex + "_Row" + rowIndex + "_Col" + k;
                    String headerName = columns == null ? "" : ((Element) columns.item(k - 1)).getAttribute("name");
                    String colName = sName + " - " + headerName.replace("<br>", " ");
                    rowCells.add(buildCell(cell, fieldId, colName, "normal"));
                    n++;
                } else {
                    rowCells.add(emptyCell());
                }
            }
        } else {
            for (int k = 0; k < cellNodes.getLength(); k++) {
                Element cell = (Element) cellNodes.item(k);
                if (String.valueOf(k + 1).equals(cell.getAttribute("index"))) {
                    String fieldId = "tdSet" + setIndex + "_Row" + rowIndex + "_Col" + (k + 1);
                    rowCells.add(buildCell(cell, fieldId, "", ""));
                } else {
                    rowCells.add(emptyCell());
                }
            }
        }

        String commentsFieldId = "tdSet" + setIndex + "_Row" + rowIndex + "_comments";
        Node comment = row.getElementsByTagName("comments").item(0);
        Optional<String> editable = comment == null
                ? Optional.of("") : UtilXML.getEditableText(comment);
        boolean editableComments = editable.isPresent();
        String commentsText = editable.orElseGet(() -> comment == null ? "" : comment.getTextContent());

        return new ScheduleRow(sName, nameFieldId, editableName, rowCells, commentsFieldId, editableComments, commentsText);
    }

    private static ScheduleCell buildCell(Element cell, String fieldId, String colName, String cellClass) {
        String givenDate = cell.getAttribute("givenDate");
        String refusedDate = cell.getAttribute("refusedDate");
        String lot = cell.getAttribute("lot");
        // A schedule saved before a namespace rename has "provider"; one saved during it has "providers".
        String provider = cell.getAttribute("providers").isEmpty() ? cell.getAttribute("provider") : cell.getAttribute("providers");
        String comments = cell.getAttribute("comments");
        return new ScheduleCell(true, cellClass, fieldId, colName, givenDate, refusedDate, lot, provider, comments);
    }

    private static ScheduleCell emptyCell() {
        return new ScheduleCell(false, "grey", "", "", "", "", "", "", "");
    }
}
