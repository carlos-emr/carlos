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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.util.StringUtils;

/**
 * Assembles {@link DisplayLabValueViewModel} for {@code lab/DisplayLabValue.jsp}.
 *
 * <p>Reads each history entry strictly as {@code Map<String, Serializable>} so Hashtable-backed BCP results
 * never fail with a {@code ClassCastException}.</p>
 *
 * @since 2027-01-01
 */
@Service
public class DisplayLabValueViewModelAssembler {

    private static final Pattern BR_MARKER = Pattern.compile("(?i)<br\\s*/?>");
    private static final AtomicLong SECTION_SEQUENCE = new AtomicLong();

    /**
     * Assembles one cumulative lab value history fragment.
     *
     * @param labType String lab source type
     * @param demographicNo String validated positive demographic number
     * @param testName String test name
     * @param identCode String test identifier code
     * @param providerNo String signed-in provider number
     * @param contextPath String servlet context path
     * @return DisplayLabValueViewModel immutable fragment model
     */
    public DisplayLabValueViewModel assemble(
            String labType,
            String demographicNo,
            String testName,
            String identCode,
            String providerNo,
            String contextPath) {
        CommonLabTestValues.TestHistory history =
                CommonLabTestValues.findTestHistory(labType, Integer.valueOf(demographicNo), testName, identCode);
        List<Map<String, Serializable>> list = history.values();
        String suffix = String.valueOf(SECTION_SEQUENCE.incrementAndGet());
        String ctx = contextPath == null ? "" : contextPath;
        String safeLabType = Objects.toString(labType, "");
        String safeProviderNo = Objects.toString(providerNo, "");

        List<DisplayLabValueViewModel.ValueRow> rows = new ArrayList<>(list.size());
        for (int index = 0; index < list.size(); index++) {
            Map<String, Serializable> entry = list.get(index);
            Object sourceFlag = entry.get("abn");
            Object measurementFlag = entry.get("measurementFlag");
            String labNo = String.valueOf(entry.get("lab_no"));
            String reportUrl = reportUrl(ctx, safeLabType, labNo, safeProviderNo);
            String result = String.valueOf(entry.get("result"));
            String tooltipHeader = BR_MARKER.matcher(result).replaceAll("\n");
            String tooltipBody = String.valueOf(entry.get("units")) + " " + String.valueOf(entry.get("range"));
            rows.add(new DisplayLabValueViewModel.ValueRow(
                    index + "-" + suffix,
                    tooltipHeader,
                    tooltipBody,
                    reportUrl,
                    highlightClass(sourceFlag, measurementFlag),
                    result,
                    "U".equals(measurementFlag),
                    Objects.toString(entry.get("collDate"), "")));
        }

        return new DisplayLabValueViewModel(
                suffix,
                Objects.toString(testName, ""),
                StringUtils.maxLenString(Objects.toString(testName, ""), 10, 8, "..."),
                history.hasUnmatchedResults(),
                rows.isEmpty(),
                rows);
    }

    private static String reportUrl(String ctx, String labType, String labNo, String providerNo) {
        String path;
        if (LabResultData.MDS.equals(labType)) {
            path = "/oscarMDS/ViewSegmentDisplay";
        } else if (LabResultData.CML.equals(labType)) {
            path = "/lab/CA/ON/ViewCMLDisplay";
        } else if (LabResultData.HL7TEXT.equals(labType)) {
            path = "/lab/CA/ALL/ViewLabDisplay";
        } else if (LabResultData.EXCELLERIS.equals(labType)) {
            path = "/lab/CA/BC/ViewLabDisplay";
        } else {
            return "";
        }
        return LocalAddress.of(ctx + path)
                .with("segmentID", labNo)
                .with("providerNo", providerNo)
                .toString();
    }

    private static String highlightClass(Object sourceFlag, Object measurementFlag) {
        if ("A".equals(measurementFlag) || "L".equals(measurementFlag)
                || (measurementFlag == null && "A".equals(sourceFlag))) {
            return "carlos-lab-row-abn";
        }
        if (measurementFlag == null && "2".equals(sourceFlag)) {
            return "carlos-lab-row-warn";
        }
        return "";
    }
}
