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

import io.github.carlos_emr.carlos.app.mvc.form.Label;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * How often an appointment is repeated.
 *
 * @param everyNum  the number of days, weeks, months or years between two appointments (1 to 11)
 * @param everyUnit {@code day}, {@code week}, {@code month} or {@code year}
 * @param endDate   the last possible date, {@code dd/MM/yyyy}
 * @since 2026-12-31
 */
public record RecurrenceForm(
        @Label("appointment.appointmenteditrepeatbooking.every")
        @NotNull(message = "errors.required")
        @Min(value = 1, message = "errors.invalid")
        @Max(value = 11, message = "errors.invalid")
        Integer everyNum,

        @Label("appointment.appointmenteditrepeatbooking.howoften")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = "day|week|month|year", message = "errors.invalid")
        String everyUnit,

        @Label("appointment.appointmenteditrepeatbooking.endon")
        @NotBlank(message = "errors.required")
        @Pattern(regexp = "\\d{2}/\\d{2}/\\d{4}", message = "errors.invalidDate")
        String endDate) { }
