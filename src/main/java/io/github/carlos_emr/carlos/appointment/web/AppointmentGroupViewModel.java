/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/appointment/appointmentgrouprecords.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.appointment.web;

import java.util.List;

/**
 * Display helpers prepared by {@link AppointmentGroupController} for {@code appointmentgrouprecords.jsp}.
 *
 * @param submissionParameter   form submission guard field name
 * @param submissionToken       one-time submission guard token issued for this rendering
 * @param versionParameterPrefix prefix for per-row optimistic-concurrency fields
 * @param slotName              capitalized appointment name shown in the summary bar
 * @param forwardedFields       request parameters carried forward as hidden inputs
 * @since 2027-01-01
 */
public record AppointmentGroupViewModel(String submissionParameter,
                                        String submissionToken,
                                        String versionParameterPrefix,
                                        String slotName,
                                        List<HiddenField> forwardedFields) {

    /** Copies the forwarded hidden fields into an unmodifiable list. */
    public AppointmentGroupViewModel {
        forwardedFields = forwardedFields == null ? List.of() : List.copyOf(forwardedFields);
    }

    /**
     * Hidden input forwarded from the opening appointment form.
     *
     * @param name  request parameter name
     * @param value request parameter value, never {@code null}
     */
    public record HiddenField(String name, String value) {
    }
}
