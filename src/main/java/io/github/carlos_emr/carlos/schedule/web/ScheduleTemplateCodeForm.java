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
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.carlos.app.mvc.form.Label;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** A template code as the administrator types it. */
public record ScheduleTemplateCodeForm(
        @Label("schedule.scheduletemplatecodesetting.formCode")
        @NotEmpty(message = "errors.required")
        @Size(max = 1, message = "errors.invalid")
        @Pattern(regexp = "[^\\x00-\\x1F\\x7F-\\x9F]", message = "errors.invalid")
        String code,

        String description,

        String duration,

        // Matches ScheduleTemplateCodeColour.validColour: empty, CSS/bare hex (3 or 6 digits), or 3-10 ASCII letters.
        @Label("schedule.scheduletemplatecodesetting.formColor")
        @NotNull(message = "schedule.scheduletemplatecodesetting.msgColor")
        @Pattern(regexp = "(?:[a-zA-Z]{3,10}|#?(?:[a-fA-F0-9]{3}|[a-fA-F0-9]{6}))?",
                message = "schedule.scheduletemplatecodesetting.msgColor")
        String color,

        String confirm,

        @Label("schedule.scheduletemplatecodesetting.formBookingLimit")
        @NotNull(message = "errors.required")
        @Min(value = 0, message = "errors.invalid")
        Integer bookinglimit) {
}
