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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicprintdemographic.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Assembles {@link DemographicPrintLabelSheetViewModel} from the posted label print settings form.
 *
 * @since 2027-01-01
 */
@Service
public class DemographicPrintLabelSheetViewModelAssembler {

    private static final int MAX_LABELS_PER_KIND = 100;

    /**
     * Parses label counts and positions from the POST request and produces positioned label blocks.
     *
     * @param request HttpServletRequest posted by {@code demographiclabelprintsetting.jsp}
     * @return DemographicPrintLabelSheetViewModel ready for rendering
     */
    public DemographicPrintLabelSheetViewModel assemble(HttpServletRequest request) {
        int left = parseIntOrZero(request.getParameter("left"));
        int top = parseIntOrZero(request.getParameter("top"));
        int height = parseIntOrZero(request.getParameter("height"));
        int gap = parseIntOrZero(request.getParameter("gap"));

        int[] counts = new int[5];
        for (int index = 0; index < 5; index++) {
            int labelNo = index + 1;
            if ("checked".equals(request.getParameter("label" + labelNo + "checkbox"))) {
                counts[index] = Math.clamp(parseIntOrZero(request.getParameter("label" + labelNo + "no")),
                        0, MAX_LABELS_PER_KIND);
            }
        }

        List<DemographicPrintLabelSheetViewModel.LabelBlock> blocks = new ArrayList<>();
        int prior = 0;
        for (int index = 0; index < 5; index++) {
            int kind = index + 1;
            for (int i = 0; i < counts[index]; i++) {
                blocks.add(new DemographicPrintLabelSheetViewModel.LabelBlock(
                        kind, left, top + (prior + i) * (height + gap)));
            }
            prior += counts[index];
        }

        return new DemographicPrintLabelSheetViewModel(
                StringUtils.defaultString(request.getParameter("last_name")),
                StringUtils.defaultString(request.getParameter("first_name")),
                StringUtils.defaultString(request.getParameter("chart_no")),
                StringUtils.defaultString(request.getParameter("address")),
                StringUtils.defaultString(request.getParameter("city")),
                StringUtils.defaultString(request.getParameter("province")),
                StringUtils.defaultString(request.getParameter("postal")),
                StringUtils.defaultString(request.getParameter("phone")),
                StringUtils.defaultString(request.getParameter("phone2")),
                StringUtils.defaultString(request.getParameter("dob")),
                StringUtils.defaultString(request.getParameter("age")),
                StringUtils.defaultString(request.getParameter("sex")),
                StringUtils.defaultString(request.getParameter("hin")),
                StringUtils.defaultString(request.getParameter("providername")),
                blocks);
    }

    private static int parseIntOrZero(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
