/**
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.appt.web;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.apache.commons.lang3.StringUtils;

import io.github.carlos_emr.carlos.commn.model.AppointmentType;

/**
 * The form of an appointment type. Blanks around a text do not count.
 *
 * @param id       the stored type, or {@code null} for a new one
 * @param duration the length in minutes
 * @since 2026-12-29
 */
public record AppointmentTypeForm(
        Integer id,
        @NotBlank(message = "appointment.type.name.error")
        @Size(max = AppointmentTypeForm.NAME_MAX_LENGTH, message = "appointment.type.name.error")
        String name,
        @NotNull(message = "appointment.type.duration.error")
        @Min(value = 1, message = "appointment.type.duration.error")
        @Max(value = AppointmentTypeForm.DURATION_MAX_MINUTES, message = "appointment.type.duration.error")
        Integer duration,
        @Size(max = AppointmentTypeForm.TEXT_MAX_LENGTH, message = "appointment.type.reason.length.error")
        String reason,
        @Size(max = AppointmentTypeForm.TEXT_MAX_LENGTH, message = "appointment.type.notes.length.error")
        String notes,
        @Size(max = AppointmentTypeForm.LOCATION_MAX_LENGTH, message = "appointment.type.location.length.error")
        String location,
        @Size(max = AppointmentTypeForm.RESOURCES_MAX_LENGTH, message = "appointment.type.resources.length.error")
        String resources) {

    static final int NAME_MAX_LENGTH = 50;
    static final int TEXT_MAX_LENGTH = 80;
    static final int LOCATION_MAX_LENGTH = 255;
    static final int RESOURCES_MAX_LENGTH = 10;
    /** An appointment ends on the day on which it begins. */
    static final int DURATION_MAX_MINUTES = 1440;

    public AppointmentTypeForm {
        name = StringUtils.trim(name);
        reason = StringUtils.trim(reason);
        notes = StringUtils.trim(notes);
        location = StringUtils.trim(location);
        resources = StringUtils.trim(resources);
    }

    static AppointmentTypeForm of(AppointmentType type) {
        return new AppointmentTypeForm(type.getId(), type.getName(), type.getDuration(), type.getReason(), type.getNotes(),
                type.getLocation(), type.getResources());
    }
}
