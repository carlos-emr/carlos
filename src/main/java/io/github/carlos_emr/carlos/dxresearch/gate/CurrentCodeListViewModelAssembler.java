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
 * Modifications by CARLOS Contributors, 2026: derived from currentCodeList.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.gate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.dxresearch.util.dxResearchCodingSystem;

/**
 * Builds {@link CurrentCodeListViewModel} instances for {@code currentCodeList.jsp}.
 *
 * @since 2027-01-01
 */
@Service
public class CurrentCodeListViewModelAssembler {

    private final DxresearchDAO dxresearchDao;

    /**
     * Creates the current code list view model assembler.
     *
     * @param dxresearchDao DxresearchDAO used to read the patient's diagnoses
     */
    public CurrentCodeListViewModelAssembler(DxresearchDAO dxresearchDao) {
        this.dxresearchDao = dxresearchDao;
    }

    /**
     * Assembles the patient's diagnosis descriptions sorted case-insensitively.
     *
     * @param demographicNo String patient demographic number
     * @param maxlen        String optional maximum description length; non-numeric values disable truncation
     * @return CurrentCodeListViewModel assembled model of descriptions
     */
    public CurrentCodeListViewModel assemble(String demographicNo, String maxlen) {
        int maxLength = parseMaxLength(maxlen);
        String[] codingSystems = new dxResearchCodingSystem().getCodingSystems();
        List<String> descriptions = new ArrayList<>();
        for (String codingSystem : codingSystems) {
            List<Object[]> rows = dxresearchDao.findResearchAndCodingSystemByDemographicAndCondingSystem(
                    codingSystem, demographicNo);
            if (rows == null) {
                continue;
            }
            for (Object[] row : rows) {
                descriptions.add(String.valueOf(row[2]));
            }
        }
        descriptions.sort(Comparator.nullsFirst(String.CASE_INSENSITIVE_ORDER));
        if (maxLength != -1) {
            List<String> abbreviated = new ArrayList<>(descriptions.size());
            for (String description : descriptions) {
                abbreviated.add(StringUtils.abbreviate(description, maxLength));
            }
            return new CurrentCodeListViewModel(abbreviated);
        }
        return new CurrentCodeListViewModel(descriptions);
    }

    private static int parseMaxLength(String maxlen) {
        if (maxlen == null) {
            return -1;
        }
        try {
            return Integer.parseInt(maxlen);
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }
}
