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
 */

package io.github.carlos_emr.carlos.encounter.data;

import java.util.Vector;

import io.github.carlos_emr.carlos.commn.dao.EChartDao;
import io.github.carlos_emr.carlos.commn.model.EChart;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Reads split-chart revisions for an encounter patient.
 */
public class EctSplitChart {

    private final EChartDao eChartDao;

    /**
     * Creates a split-chart reader backed by the given chart DAO.
     *
     * @param eChartDao EChartDao used to query split-chart revisions
     */
    public EctSplitChart(EChartDao eChartDao) {
        this.eChartDao = eChartDao;
    }

    /**
     * Returns the split-chart revision IDs and dates for a patient.
     *
     * @param demographicNo String the patient demographic number
     * @return Vector of two-element String arrays containing revision ID and formatted date
     */
    public Vector<String[]> getSplitCharts(String demographicNo) {
        Vector<String[]> vec = new Vector<String[]>();

        for (EChart ec : eChartDao.findByDemoIdAndSubject(ConversionUtils.fromIntString(demographicNo), "SPLIT CHART")) {
            String[] s = new String[2];
            s[0] = ec.getId().toString();
            s[1] = ConversionUtils.toDateString(ec.getTimestamp());

            vec.add(s);
        }
        return vec;
    }
}
