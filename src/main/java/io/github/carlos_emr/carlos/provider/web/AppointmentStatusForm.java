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
package io.github.carlos_emr.carlos.provider.web;

import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.providers.gate.ProviderAddStatusValidator;
import io.github.carlos_emr.carlos.schedule.workspace.ScheduleViewRoute;

/**
 * What a click on the status of an appointment sends: the status, and the view of the sheet it was clicked on.
 *
 * @param status        what the next status starts with, mostly nothing
 * @param statusch      the letters of the next status
 * @param currentstatus the status that the sheet shows
 * @param view          1 for the sheet of one provider, otherwise 0
 * @param viewWeek      sent by the sheet of a week
 * @param x             the scroll position
 * @param y             the scroll position
 */
public record AppointmentStatusForm(String status, String statusch, String currentstatus,
                                    String year, String month, String day, String view, String viewall, String viewWeek,
                                    String curProvider, String curProviderName, String scheduleView, String x, String y) {

    private static final String ALL_PROVIDERS = "0";
    private static final String ONE_PROVIDER = "1";

    boolean isReadable() {
        return nextStatus() != null && currentstatus != null
                && (view == null || ALL_PROVIDERS.equals(view) || ONE_PROVIDER.equals(view));
    }

    /** @return null if the two texts are no status */
    String nextStatus() {
        return ProviderAddStatusValidator.buildValidatedAppointmentStatus(status, statusch);
    }

    /**
     * The sheet with the same day, view and scroll position as before the change.
     *
     * @param provider the provider of the appointment, whose week is shown again
     */
    LocalAddress refreshedSheet(String provider) {
        LocalAddress sheet = LocalAddress.of(ScheduleViewRoute.LEGACY_PATH)
                .with("year", year).with("month", month).with("day", day)
                .with("view", view == null ? ALL_PROVIDERS : view);
        if (ONE_PROVIDER.equals(view)) {
            sheet.with("curProvider", curProvider).with("curProviderName", curProviderName);
        }
        sheet.with("displaymode", "day").with("dboperation", "searchappointmentday")
                .with("viewall", viewall == null ? "0" : viewall).with("x", x).with("y", y);
        if ("legacy".equals(scheduleView)) {
            sheet.with("scheduleView", scheduleView);
        }
        if (viewWeek != null) {
            sheet.with("weekView", "true").with("provider_no", provider);
        }
        return sheet;
    }
}
