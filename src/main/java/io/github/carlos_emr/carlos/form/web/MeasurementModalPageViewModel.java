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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.Map;

import org.apache.commons.lang3.StringUtils;

/**
 * Immutable view model for {@code demographicMeasurementModal.jsp} when rendered as a standalone form view.
 *
 * @param measurementModal client settings and localized labels read by {@code carlosMeasurementModal.js}
 * @since 2027-01-01
 */
public record MeasurementModalPageViewModel(MeasurementModalSettings measurementModal) {

    /**
     * Serialized configuration and localized labels consumed by {@code carlosMeasurementModal.js}.
     *
     * @param contextPath          application servlet context path
     * @param measurementByTypeUrl endpoint returning stored measurements by type
     * @param measurementSaveUrl   endpoint persisting a new measurement record
     * @param labels               localized UI strings keyed by short message name
     * @since 2027-01-01
     */
    public record MeasurementModalSettings(
            String contextPath,
            String measurementByTypeUrl,
            String measurementSaveUrl,
            Map<String, String> labels) {

        public MeasurementModalSettings {
            contextPath = StringUtils.defaultString(contextPath);
            measurementByTypeUrl = StringUtils.defaultString(measurementByTypeUrl);
            measurementSaveUrl = StringUtils.defaultString(measurementSaveUrl);
            labels = labels == null ? Map.of() : Map.copyOf(labels);
        }
    }
}
