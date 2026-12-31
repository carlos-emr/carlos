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
 */
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * What a provider can choose from in "Add a widget" (#4349): the clinic's measurement types and its
 * active eForms. Both are clinic configuration, never patient data, as JSON
 * {@code [{"value": ..., "label": ...}]}.
 *
 * <p>Offered to the providers who may change their own layout, so it requires {@code _pref w}, like
 * saving one. The widget types check every chosen value again when a layout is saved.</p>
 *
 * @since 2026-12-03
 */
@Controller
@RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
public class ChartSpaceWidgetOptionsController {

    /** Measurement codes are strings and form IDs are integers on the wire. */
    private record OptionDto<T>(T value, String label) { }

    private final MeasurementReadingLoader measurements;
    private final LinksWidgetType links;

    public ChartSpaceWidgetOptionsController(MeasurementReadingLoader measurements, LinksWidgetType links) {
        this.measurements = measurements;
        this.links = links;
    }

    @GetMapping("/encounter/chartspace/widgetOptionsMeasurements")
    public void measurementTypes(HttpServletResponse response) throws IOException {
        JsonResponseWriter.write(response, measurements.types().stream()
                .map(type -> new OptionDto<>(type.code(), type.displayName())).toList());
    }

    @GetMapping("/encounter/chartspace/widgetOptionsEforms")
    public void forms(HttpServletResponse response) throws IOException {
        List<OptionDto<Integer>> forms = links.activeForms().stream().filter(form -> form.getId() != null)
                .map(form -> new OptionDto<>(form.getId(), Objects.requireNonNullElse(form.getFormName(), ""))).toList();
        JsonResponseWriter.write(response, forms);
    }
}
