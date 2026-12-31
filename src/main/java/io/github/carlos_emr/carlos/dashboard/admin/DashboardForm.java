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
package io.github.carlos_emr.carlos.dashboard.admin;

import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.Dashboard;

/**
 * What the Dashboard Manager sends for a new dashboard or, with {@code dashboardId}, for a change of one.
 *
 * @param dashboardRevision the version of the dashboard that the form shows
 */
public record DashboardForm(Integer dashboardId, String dashboardRevision, String name, String description) {

    private static final int LONGEST_TEXT = 255;

    public DashboardForm {
        name = Objects.toString(name, "").trim();
        // A browser sends a line break as two characters but counts it as one for the length of the field.
        description = Objects.toString(description, "").trim().replace("\r\n", "\n").replace('\r', '\n');
    }

    boolean isValid() {
        return !name.isEmpty() && fits(name) && fits(description);
    }

    /** Has the fields of the form alone, so that nothing else of a stored dashboard can be changed with it. */
    Dashboard toDashboard() {
        Dashboard dashboard = new Dashboard();
        dashboard.setId(dashboardId);
        dashboard.setName(name);
        dashboard.setDescription(description);
        return dashboard;
    }

    private static boolean fits(String text) {
        return text.codePointCount(0, text.length()) <= LONGEST_TEXT;
    }
}
