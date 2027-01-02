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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/schedule/scheduledatepopup.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.schedule.web;

import java.util.List;

/**
 * View model for the single-date schedule editor popup ({@code scheduledatepopup.jsp}).
 *
 * @param providerNo            target provider number
 * @param year                  year component displayed and submitted
 * @param month                 zero-padded month component displayed and submitted
 * @param day                   zero-padded day component displayed and submitted
 * @param dateValue             combined {@code yyyy-MM-dd} hidden field value
 * @param available             {@code true} when Available=Yes is selected
 * @param creatorSelf           {@code true} when no stored override exists and the page shows the localized "Me" label
 * @param creator               stored creator name when an override exists
 * @param templates             available Public and provider-specific templates
 * @param showLocation          {@code true} when multisite or {@code scheduleSiteID} locations are enabled
 * @param multisites            {@code true} when multisite coloring is active
 * @param locations             selectable clinic/location entries
 * @param selectedLocationColor background color matching the initially selected site in multisite mode
 * @since 2026-12-31
 */
public record ScheduleDatePopupViewModel(
        String providerNo,
        String year,
        String month,
        String day,
        String dateValue,
        boolean available,
        boolean creatorSelf,
        String creator,
        List<TemplateOption> templates,
        boolean showLocation,
        boolean multisites,
        List<SiteOption> locations,
        String selectedLocationColor) {

    /** Creates a view model with immutable copies of template and location option lists. */
    public ScheduleDatePopupViewModel {
        templates = List.copyOf(templates);
        locations = List.copyOf(locations);
    }

    /**
     * Selectable day template option.
     *
     * @param name     template name posted as {@code hour}
     * @param label    display label ({@code name |summary})
     * @param selected {@code true} when this template matches the active day
     */
    public record TemplateOption(String name, String label, boolean selected) {
    }

    /**
     * Selectable location or clinic site option.
     *
     * @param name     site name posted as {@code reason}
     * @param color    validated CSS background color in multisite mode, empty otherwise
     * @param selected {@code true} when this site matches the active day
     */
    public record SiteOption(String name, String color, boolean selected) {
    }
}
