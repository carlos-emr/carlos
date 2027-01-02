/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decisionSupport.web;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Component;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;

/**
 * Assembles {@link CarlosGuidelineListViewModel} for {@code encounter/decisionSupport/guidelineList.jsp}.
 *
 * @since 2027-01-01
 */
@Component
public class CarlosGuidelineListViewModelAssembler {

    private static final String DATE_PATTERN = "MMM d, yyyy";

    /**
     * Builds the view model for the guideline list page.
     *
     * @param guidelines    List of DSGuideline entries for the provider
     * @param results       Map of guideline ID to evaluation result
     * @param demographicNo String canonical demographic number, or null when no patient is evaluated
     * @param providerNo    String optional provider number for detail links
     * @param locale        Locale used to format guideline dates
     * @return CarlosGuidelineListViewModel ready for rendering
     */
    public CarlosGuidelineListViewModel assemble(
            List<DSGuideline> guidelines,
            Map<Integer, Boolean> results,
            String demographicNo,
            String providerNo,
            Locale locale) {
        List<CarlosGuidelineListViewModel.GuidelineRow> rows = new ArrayList<>();
        if (guidelines != null) {
            for (int i = 0; i < guidelines.size(); i++) {
                DSGuideline guideline = guidelines.get(i);
                Integer id = guideline.getId();
                char status = guideline.getStatus();
                boolean passed = results != null && id != null && Boolean.TRUE.equals(results.get(id));
                String detailUrl = LocalAddress.of("/encounter/decisionSupport/guidelineDetail")
                        .withOptional("guidelineId", id)
                        .withOptional("provider_no", providerNo)
                        .withOptional("demographic_no", demographicNo)
                        .toString();
                rows.add(new CarlosGuidelineListViewModel.GuidelineRow(
                        Objects.toString(guideline.getVersion(), ""),
                        Objects.toString(guideline.getTitle(), ""),
                        Objects.toString(guideline.getAuthor(), ""),
                        formatDate(guideline.getDateStart(), locale),
                        status == 'A',
                        status == 'F',
                        formatDate(guideline.getDateDecomissioned(), locale),
                        passed,
                        detailUrl,
                        i % 2 == 0 ? "even" : "odd"));
            }
        }
        return new CarlosGuidelineListViewModel(demographicNo, demographicNo != null, List.copyOf(rows));
    }

    private static String formatDate(Date date, Locale locale) {
        if (date == null) {
            return "";
        }
        Locale effectiveLocale = locale == null ? Locale.ENGLISH : locale;
        return DateTimeFormatter.ofPattern(DATE_PATTERN, effectiveLocale)
                .format(Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate());
    }
}
