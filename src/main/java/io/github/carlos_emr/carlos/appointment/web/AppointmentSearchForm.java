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
 */
/*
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
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.util.Objects;

/**
 * What the search for a free time asks for. A field that is not sent has the value with which the window opens.
 *
 * @param provider_no     empty for every active provider
 * @param dayOfWeek       {@code daily} for the days from Monday to Friday, a day of {@link java.util.Calendar}, or empty for
 *                        every day
 * @param startTime       first hour
 * @param endTime         the hour before which the time begins
 * @param code            letter of a template code, or empty for each
 * @param numberOfResults how many times are shown
 * @since 2026-12-31
 */
public record AppointmentSearchForm(String provider_no, String dayOfWeek, Integer startTime, Integer endTime, String code,
                                    Integer numberOfResults) {
    public AppointmentSearchForm {
        provider_no = Objects.requireNonNullElse(provider_no, "");
        dayOfWeek = Objects.requireNonNullElse(dayOfWeek, "daily");
        startTime = Objects.requireNonNullElse(startTime, 9);
        endTime = Objects.requireNonNullElse(endTime, 17);
        code = Objects.requireNonNullElse(code, "");
        numberOfResults = Objects.requireNonNullElse(numberOfResults, 3);
    }
}
