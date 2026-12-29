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
package io.github.carlos_emr.carlos.programs.web;

/**
 * The fields of a request to {@link ProgramReportController}.
 *
 * @since 2026-12-29
 */
public class ProgramReportForm {

    private String method;
    private String startDate;
    private String endDate;
    private Integer programId;

    public void setMethod(String method) {
        this.method = method;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public void setEndDate(String endDate) {
        this.endDate = endDate;
    }

    public void setProgramId(Integer programId) {
        this.programId = programId;
    }

    public String getEndDate() {
        return endDate;
    }

    public String getMethod() {
        return method;
    }

    public Integer getProgramId() {
        return programId;
    }

    public String getStartDate() {
        return startDate;
    }
}
