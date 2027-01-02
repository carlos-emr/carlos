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
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.commn.dao.ConfigImmunizationDao;
import io.github.carlos_emr.carlos.commn.model.ConfigImmunization;
import io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.CarlosImmunizationSetDisplayViewModel.SetCell;
import io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.CarlosImmunizationSetDisplayViewModel.SetRow;
import io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil.CarlosImmunizationSetListViewModel.SetSummary;
import io.github.carlos_emr.carlos.util.UtilXML;

/**
 * Assembles view models for the clinic immunization set configuration and preview pages.
 *
 * @since 2026-12-31
 */
@Component
public class ImmunizationSetViewModelAssembler {

    private final ConfigImmunizationDao configImmunizationDao;

    /**
     * Creates the assembler with its required DAO.
     *
     * @param configImmunizationDao ConfigImmunizationDao clinic immunization set template lookup
     */
    public ImmunizationSetViewModelAssembler(ConfigImmunizationDao configImmunizationDao) {
        this.configImmunizationDao = configImmunizationDao;
    }

    /**
     * Assembles the list view model for active or deleted clinic immunization sets.
     *
     * @param stat        int archived status ({@code 0} for active, {@code 2} for deleted)
     * @param contextPath String servlet context path
     * @return CarlosImmunizationSetListViewModel populated with summarized rows and action URLs
     */
    public CarlosImmunizationSetListViewModel assembleList(int stat, String contextPath) {
        boolean deletedList = stat != 0;
        String base = contextPath == null ? "" : contextPath;
        String changeAction = base + (deletedList
                ? "/encounter/immunization/config/restoreImmunizationSet"
                : "/encounter/immunization/config/deleteImmunizationSet");
        String addNewUrl = base + "/encounter/immunization/config/ViewCreateImmunizationSetInit";
        String toggleListUrl = base + (deletedList
                ? "/encounter/immunization/config/initConfig"
                : LocalAddress.of("/encounter/immunization/config/initConfig").with("stat", 2).toString());

        SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");
        List<ConfigImmunization> found = configImmunizationDao.findByArchived(stat, true);
        List<SetSummary> summaries = new ArrayList<>();
        if (found != null) {
            for (ConfigImmunization set : found) {
                String formattedDate = set.getCreateDate() == null ? "" : dateFormat.format(set.getCreateDate());
                String displayUrl = base + LocalAddress.of("/encounter/immunization/config/ImmunizationSetDisplay")
                        .with("setId", set.getId());
                summaries.add(new SetSummary(String.valueOf(set.getId()), set.getName(), displayUrl, formattedDate));
            }
        }
        return new CarlosImmunizationSetListViewModel(deletedList, changeAction, summaries, addNewUrl, toggleListUrl);
    }

    /**
     * Assembles the preview view model for one immunization set template.
     *
     * @param setId       int clinic immunization set ID
     * @param contextPath String servlet context path
     * @return CarlosImmunizationSetDisplayViewModel populated from the stored XML document
     */
    public CarlosImmunizationSetDisplayViewModel assembleDisplay(int setId, String contextPath) {
        ConfigImmunization set = configImmunizationDao.find(setId);
        if (set == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Document doc = UtilXML.parseXML(set.getXmlDoc());
        if (doc == null || doc.getDocumentElement() == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        Element root = doc.getDocumentElement();
        String setName = root.getAttribute("name");
        boolean showHeaders = "true".equalsIgnoreCase(root.getAttribute("headers"));
        int colCount = -1;
        List<String> columnNames = new ArrayList<>();
        if (showHeaders) {
            Element columnList = (Element) root.getElementsByTagName("columnList").item(0);
            NodeList columns = columnList == null ? null : columnList.getElementsByTagName("column");
            if (columns != null) {
                for (int j = 0; j < columns.getLength(); j++) {
                    Element column = (Element) columns.item(j);
                    columnNames.add(column.getAttribute("name"));
                    colCount = j + 2;
                }
            }
        }

        Element rowList = (Element) root.getElementsByTagName("rowList").item(0);
        NodeList rowNodes = rowList == null ? null : rowList.getElementsByTagName("row");
        List<SetRow> rows = new ArrayList<>();
        if (rowNodes != null) {
            for (int j = 0; j < rowNodes.getLength(); j++) {
                rows.add(buildRow((Element) rowNodes.item(j), j, colCount));
            }
        }
        String base = contextPath == null ? "" : contextPath;
        return new CarlosImmunizationSetDisplayViewModel(
                setName, showHeaders, columnNames, rows, base + "/encounter/immunization/ViewScheduleEdit");
    }

    /**
     * Assembles the grid configuration view model for creating a new immunization set.
     *
     * @param setName String name entered on step 1
     * @param numRows int number of vaccine rows requested
     * @param numCols int number of date columns requested
     * @return CarlosImmunizationSetConfigViewModel including the heading row and label column
     */
    public CarlosImmunizationSetConfigViewModel assembleConfig(String setName, int numRows, int numCols) {
        if (numRows < 1 || numCols < 1 || numRows >= Integer.MAX_VALUE || numCols >= Integer.MAX_VALUE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        int rows = numRows + 1;
        int cols = numCols + 1;
        return new CarlosImmunizationSetConfigViewModel(
                setName == null ? "" : setName,
                cols,
                rows,
                IntStream.range(0, rows).boxed().toList(),
                IntStream.range(0, cols).boxed().toList());
    }

    private static SetRow buildRow(Element row, int rowIndex, int colCount) {
        String sName = row.getAttribute("name");
        boolean editableName = sName.length() < 1;
        String nameFieldId = "tdSet0_Row" + rowIndex + "_name";

        List<SetCell> cells = new ArrayList<>();
        NodeList cellNodes = row.getElementsByTagName("cell");
        if (colCount > 0) {
            int n = 0;
            for (int k = 1; k < colCount; k++) {
                Element cell = (Element) cellNodes.item(n);
                if (cell != null && String.valueOf(k).equals(cell.getAttribute("index"))) {
                    String fieldId = "tdSet0_Row" + rowIndex + "_Col" + k;
                    cells.add(buildCell(cell, fieldId));
                    n++;
                } else {
                    cells.add(emptyCell());
                }
            }
        } else {
            for (int k = 0; k < cellNodes.getLength(); k++) {
                Element cell = (Element) cellNodes.item(k);
                if (String.valueOf(k + 1).equals(cell.getAttribute("index"))) {
                    String fieldId = "tdSet0_Row" + rowIndex + "_Col" + (k + 1);
                    cells.add(buildCell(cell, fieldId));
                } else {
                    cells.add(emptyCell());
                }
            }
        }

        String commentsFieldId = "tdSet0_Row" + rowIndex + "_comments";
        return new SetRow(sName, nameFieldId, editableName, cells, commentsFieldId);
    }

    private static SetCell buildCell(Element cell, String fieldId) {
        String givenDate = cell.getAttribute("givenDate");
        String refusedDate = cell.getAttribute("refusedDate");
        String lot = cell.getAttribute("lot");
        // A schedule saved before a namespace rename has "provider"; one saved during it has "providers".
        String provider = cell.getAttribute("providers").isEmpty() ? cell.getAttribute("provider") : cell.getAttribute("providers");
        String comments = cell.getAttribute("comments");
        return new SetCell(true, fieldId, givenDate, refusedDate, lot, provider, comments);
    }

    private static SetCell emptyCell() {
        return new SetCell(false, "", "", "", "", "", "");
    }
}
