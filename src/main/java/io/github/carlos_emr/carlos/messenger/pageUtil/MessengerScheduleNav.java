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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

/**
 * Schedule navigation state shared by Messenger pages.
 *
 * @param showScheduleNav  {@code true} when Messenger is rendered inside the schedule shell ({@code scheduleNav=1})
 * @param showExitButton   {@code true} unless focused same-tab schedule navigation hides the popup Exit button
 * @param querySuffix      {@code "&scheduleNav=1"} when active, otherwise empty
 * @param firstQuerySuffix {@code "?scheduleNav=1"} when active, otherwise empty
 * @since 2026-12-31
 */
public record MessengerScheduleNav(
        boolean showScheduleNav,
        boolean showExitButton,
        String querySuffix,
        String firstQuerySuffix) {

    /** Default state when Messenger runs as its own popup window. */
    public static final MessengerScheduleNav POPUP = new MessengerScheduleNav(false, true, "", "");
}
