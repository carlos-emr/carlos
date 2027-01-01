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
 * Modifications by CARLOS Contributors, 2026: derived from quickCodeList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.gate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.QuickListDao;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;

/**
 * Builds {@link QuickCodeListViewModel} instances for {@code quickCodeList.jsp}.
 *
 * @since 2026-12-31
 */
@Service
public class QuickCodeListViewModelAssembler {

    private final QuickListDao quickListDao;
    private final DxresearchDAO dxresearchDao;

    /**
     * Creates the quick code list view model assembler.
     *
     * @param quickListDao  QuickListDao used to read quick list names and items
     * @param dxresearchDao DxresearchDAO used to read the patient's existing diagnoses
     */
    public QuickCodeListViewModelAssembler(QuickListDao quickListDao, DxresearchDAO dxresearchDao) {
        this.quickListDao = quickListDao;
        this.dxresearchDao = dxresearchDao;
    }

    /**
     * Assembles all non-empty quick lists with items already in the patient's Dx filtered out.
     *
     * @param demographicNo String patient demographic number
     * @return QuickCodeListViewModel assembled quick code list model
     */
    public QuickCodeListViewModel assemble(String demographicNo) {
        List<Object> distinctNames = quickListDao.findDistinct();
        if (distinctNames == null || distinctNames.isEmpty()) {
            return QuickCodeListViewModel.empty();
        }
        String[] codingSystems = new dxResearchCodingSystem().getCodingSystems();
        Set<String> patientDxCodes = loadPatientDxCodes(demographicNo, codingSystems);

        List<String> sortedNames = new ArrayList<>(distinctNames.size());
        for (Object name : distinctNames) {
            sortedNames.add((String) name);
        }
        sortedNames.sort(Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER));

        List<QuickCodeListViewModel.QuickList> quickLists = new ArrayList<>();
        for (String quickListName : sortedNames) {
            List<QuickCodeListViewModel.CodeItem> allItems = loadQuickListItems(quickListName, codingSystems);
            if (allItems.isEmpty()) {
                continue;
            }
            List<QuickCodeListViewModel.CodeItem> remaining = new ArrayList<>();
            for (QuickCodeListViewModel.CodeItem item : allItems) {
                if (!patientDxCodes.contains(item.dxSearchCode())) {
                    remaining.add(item);
                }
            }
            remaining.sort(Comparator.comparing(QuickCodeListViewModel.CodeItem::description,
                    String.CASE_INSENSITIVE_ORDER));
            quickLists.add(new QuickCodeListViewModel.QuickList(
                    quickListName, remaining.isEmpty(), List.copyOf(remaining)));
        }
        return new QuickCodeListViewModel(List.copyOf(quickLists));
    }

    private Set<String> loadPatientDxCodes(String demographicNo, String[] codingSystems) {
        Set<String> codes = new HashSet<>();
        for (String codingSystem : codingSystems) {
            List<Object[]> rows = dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(
                    codingSystem, demographicNo);
            if (rows == null) {
                continue;
            }
            for (Object[] row : rows) {
                codes.add(String.valueOf(row[3]));
            }
        }
        return codes;
    }

    private List<QuickCodeListViewModel.CodeItem> loadQuickListItems(String quickListName, String[] codingSystems) {
        List<QuickCodeListViewModel.CodeItem> items = new ArrayList<>();
        for (String codingSystem : codingSystems) {
            List<Object[]> rows = quickListDao.findResearchCodeAndCodingSystemDescriptionByCodingSystem(
                    codingSystem, quickListName);
            if (rows == null) {
                continue;
            }
            for (Object[] row : rows) {
                items.add(new QuickCodeListViewModel.CodeItem(
                        codingSystem, String.valueOf(row[0]), String.valueOf(row[1])));
            }
        }
        return items;
    }
}
