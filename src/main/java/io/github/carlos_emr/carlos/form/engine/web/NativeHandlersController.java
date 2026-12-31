/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.form.engine.availability.AvailabilityReportLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * {@code form/nativeHandlers}: the administration report on installed forms and saved records, as a page or, at its own
 * address, as a CSV file. It changes nothing. The rights are those of its link in the administration menu.
 */
@Controller
public class NativeHandlersController {
    private final AvailabilityReportLoader reports;

    public NativeHandlersController(AvailabilityReportLoader reports) {
        this.reports = reports;
    }

    @GetMapping(value = "/form/nativeHandlers", params = "!format")
    @RequiresPrivilege({"_admin", "_admin.eform"})
    public String show(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Model model) {
        PageHeaders.send(response);
        model.addAttribute("page", page(request, "true".equals(request.getParameter("again")), PageTexts.locale(user, request)));
        return "form/engine/handlers";
    }

    @GetMapping("/form/nativeHandlersExport")
    @RequiresPrivilege({"_admin", "_admin.eform"})
    public void export(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user) throws IOException {
        Locale locale = PageTexts.locale(user, request);
        AvailabilityPage page = page(request, false, locale);
        byte[] file = page.csv(PageTexts.bundle(locale)).getBytes(StandardCharsets.UTF_8);
        JsonReply.noStore(response);
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=\"forms-" + page.report().created().toLocalDate() + ".csv\"");
        response.setContentLength(file.length);
        response.getOutputStream().write(file);
    }

    private AvailabilityPage page(HttpServletRequest request, boolean again, Locale locale) {
        return AvailabilityPage.of(reports.load(again), AvailabilityPage.Choice.of(request), locale);
    }
}
