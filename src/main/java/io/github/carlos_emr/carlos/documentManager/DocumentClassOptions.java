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
 *
 * Modifications by CARLOS Contributors, 2026: extracted from documentManager add/edit/report JSPs.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.CtlDocClassDao;

/**
 * Loads report class options and report subclass autocomplete entries for document forms.
 *
 * @param reportClasses collapsed report class options for {@code docClass} selects
 * @param subClasses    flattened subclass suggestions for {@code docSubClass} autocomplete
 * @since 2027-01-01
 */
record DocumentClassOptions(List<String> reportClasses, List<String> subClasses) {

    DocumentClassOptions {
        reportClasses = reportClasses == null ? List.of() : List.copyOf(reportClasses);
        subClasses = subClasses == null ? List.of() : List.copyOf(subClasses);
    }

    static DocumentClassOptions load(CtlDocClassDao docClassDao) {
        if (docClassDao == null) {
            return new DocumentClassOptions(List.of(), List.of());
        }
        List<String> rawClasses = docClassDao.findUniqueReportClasses();
        if (rawClasses == null || rawClasses.isEmpty()) {
            return new DocumentClassOptions(List.of(), List.of());
        }
        List<String> reportClasses = new ArrayList<>();
        List<String> subClasses = new ArrayList<>();
        List<String> consultA = new ArrayList<>();
        List<String> consultB = new ArrayList<>();
        boolean consultShown = false;
        for (String reportClass : rawClasses) {
            if (reportClass == null) {
                continue;
            }
            if (reportClass.startsWith("Consultant Report")) {
                if (!consultShown) {
                    reportClasses.add("Consultant Report");
                    consultShown = true;
                }
            } else {
                reportClasses.add(reportClass);
            }
            List<String> subClassList = docClassDao.findSubClassesByReportClass(reportClass);
            if (subClassList != null) {
                if ("Consultant ReportA".equals(reportClass)) {
                    consultA.addAll(subClassList);
                } else if ("Consultant ReportB".equals(reportClass)) {
                    consultB.addAll(subClassList);
                } else {
                    subClasses.addAll(subClassList);
                }
            }
            if (!consultA.isEmpty() && !consultB.isEmpty()) {
                for (String partA : consultA) {
                    for (String partB : consultB) {
                        subClasses.add(partA + " " + partB);
                    }
                }
            }
        }
        return new DocumentClassOptions(reportClasses, subClasses);
    }
}
