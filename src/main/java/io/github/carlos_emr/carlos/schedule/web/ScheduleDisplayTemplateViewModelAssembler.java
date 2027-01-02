/*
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
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduleDisplayTemplate.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplateCode;

/**
 * Builds {@link ScheduleDisplayTemplateViewModel} for the day template preview fragment.
 *
 * @since 2026-12-31
 */
@Service
public class ScheduleDisplayTemplateViewModelAssembler {

    private static final String DEFAULT_BACKGROUND = "#486ebd";
    private static final int MINUTES_PER_DAY = 1440;
    private static final int MINUTES_PER_HOUR = 60;

    private final ScheduleTemplateDao scheduleTemplateDao;
    private final ScheduleTemplateCodeDao scheduleTemplateCodeDao;

    /**
     * Creates the assembler with template and template-code repositories.
     *
     * @param scheduleTemplateDao     ScheduleTemplateDao lookup for provider and Public templates
     * @param scheduleTemplateCodeDao ScheduleTemplateCodeDao lookup for template code metadata
     */
    public ScheduleDisplayTemplateViewModelAssembler(ScheduleTemplateDao scheduleTemplateDao,
                                                     ScheduleTemplateCodeDao scheduleTemplateCodeDao) {
        this.scheduleTemplateDao = scheduleTemplateDao;
        this.scheduleTemplateCodeDao = scheduleTemplateCodeDao;
    }

    /**
     * Assembles the preview table for the requested template and display hour bounds.
     *
     * @param providerId String provider number owning the template
     * @param name       String template name
     * @param startHour  int first visible hour (inclusive)
     * @param endHour    int last visible hour (inclusive)
     * @return Result HTTP status (200, 404 when absent, 422 when timecode length does not divide 1440) and view model
     */
    public Result assemble(String providerId, String name, int startHour, int endHour) {
        List<ScheduleTemplate> templates = scheduleTemplateDao.findByProviderNoAndName(providerId, name);
        if (templates == null || templates.isEmpty()) {
            templates = scheduleTemplateDao.findByProviderNoAndName("Public", name);
        }
        if (templates == null || templates.isEmpty()) {
            return new Result(HttpServletResponse.SC_NOT_FOUND, null);
        }
        String hourCode = templates.get(0).getTimecode();
        if (hourCode == null || hourCode.isEmpty() || MINUTES_PER_DAY % hourCode.length() != 0) {
            return new Result(422, null);
        }

        // Each character encodes one slot, starting at midnight.
        int depth = MINUTES_PER_DAY / hourCode.length();

        List<ScheduleTemplateCode> codes = new ArrayList<>(scheduleTemplateCodeDao.findAll());
        codes.sort(ScheduleTemplateCode.CodeComparator);
        Map<String, String> descriptions = new HashMap<>();
        Map<String, String> colors = new HashMap<>();
        for (ScheduleTemplateCode code : codes) {
            String key = String.valueOf(code.getCode());
            descriptions.put(key, Objects.toString(code.getDescription(), ""));
            String color = code.getColor();
            colors.put(key, color == null || color.isEmpty() ? DEFAULT_BACKGROUND : color);
        }

        int firstMinute = Math.max(0, startHour) * MINUTES_PER_HOUR;
        int lastMinute = (Math.min(23, endHour) + 1) * MINUTES_PER_HOUR;
        List<ScheduleDisplayTemplateViewModel.Slot> slots = new ArrayList<>();
        for (int slot = (firstMinute + depth - 1) / depth; slot * depth < lastMinute; slot++) {
            int hourCursor = slot * depth / MINUTES_PER_HOUR;
            int minuteCursor = slot * depth % MINUTES_PER_HOUR;
            String code = hourCode.substring(slot, slot + 1);
            boolean hourRow = minuteCursor == 0;
            String slotColor = colors.get(code);
            String textColor = slotColor == null || DEFAULT_BACKGROUND.equals(slotColor) ? "white" : "black";
            String backgroundColor = Objects.toString(slotColor, DEFAULT_BACKGROUND);
            String description = Objects.toString(descriptions.get(code), "");
            String timeLabel = (hourCursor < 10 ? "0" : "") + hourCursor + ":"
                    + (minuteCursor < 10 ? "0" : "") + minuteCursor;
            slots.add(new ScheduleDisplayTemplateViewModel.Slot(
                    timeLabel, hourRow, backgroundColor, textColor, description, code));
        }
        return new Result(HttpServletResponse.SC_OK, new ScheduleDisplayTemplateViewModel(slots));
    }

    /**
     * Assembly result pairing HTTP status with the rendered view model.
     *
     * @param status    HTTP status code (200, 404, or 422)
     * @param viewModel assembled model when {@code status == 200}, otherwise {@code null}
     */
    public record Result(int status, ScheduleDisplayTemplateViewModel viewModel) {
    }
}
