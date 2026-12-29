/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

/**
 * The fields of a request to {@link ViewEReferralAuditLogController}.
 *
 * @since 2026-12-29
 */
public class ViewEReferralAuditLogForm {

    private String demographicNo;
    private String after;

    /** @param demographicNo String the patient whose entries are wanted; blank for all */
    public void setDemographicNo(String demographicNo) {
        this.demographicNo = demographicNo;
    }

    /** @param after String id of the last entry of the page before */
    public void setAfter(String after) {
        this.after = after;
    }

    public String getAfter() {
        return after;
    }

    public String getDemographicNo() {
        return demographicNo;
    }
}
