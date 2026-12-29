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
package io.github.carlos_emr.carlos.schedule.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Gate action for the schedule template setting entry page.
 * Enforces schedule admin read privilege before forwarding to the JSP view.
 *
 * @since 2026-04-05
 */
@PageController
public final class ScheduleTemplateSettingController extends PageSupport {

    /**
     * Validates schedule admin read privilege for the template setting page.
     *
     * @return String {@link #SUCCESS} when access is allowed
     * @since 2026-04-05
     */
    @GetOrPostMapping("/schedule/TemplateSetting")
    @RequiresPrivilege("_admin.schedule")
    @Outcome(view = "/WEB-INF/jsp/schedule/scheduletemplatesetting.jsp")
    public String execute() {
        return SUCCESS;
    }
}
