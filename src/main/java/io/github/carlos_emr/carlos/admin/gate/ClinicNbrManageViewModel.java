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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.gate;

import java.util.List;

/**
 * Immutable view model for {@code /WEB-INF/jsp/admin/clinicNbrManage.jsp}.
 *
 * @param serverStartTime String formatted server start timestamp from {@code CarlosProperties}
 * @param clinicNbrOptions List&lt;ClinicNbrOptionDto&gt; immutable snapshot of active clinic NBR codes
 * @since 2026-12-19
 */
public record ClinicNbrManageViewModel(
        String serverStartTime,
        List<ClinicNbrOptionDto> clinicNbrOptions) {

    /**
     * Normalizes nullable values and defensively copies the option list.
     */
    public ClinicNbrManageViewModel {
        serverStartTime = serverStartTime == null ? "" : serverStartTime;
        clinicNbrOptions = clinicNbrOptions == null ? List.of() : List.copyOf(clinicNbrOptions);
    }

    /**
     * Returns the server start timestamp for JSP EL access.
     *
     * @return String non-null server start time
     */
    public String getServerStartTime() {
        return serverStartTime;
    }

    /**
     * Returns the immutable list of clinic NBR option DTOs for JSP EL access.
     *
     * @return List&lt;ClinicNbrOptionDto&gt; immutable clinic NBR options
     */
    public List<ClinicNbrOptionDto> getClinicNbrOptions() {
        return clinicNbrOptions;
    }

    /**
     * Immutable projection of a single active clinic NBR code for the administration dropdown.
     *
     * @param id int database row identifier ({@code nbr_id})
     * @param nbrValue String RMA NBR code value
     * @param nbrString String human-readable description
     * @since 2026-12-19
     */
    public record ClinicNbrOptionDto(int id, String nbrValue, String nbrString) {

        /**
         * Coalesces nullable text fields to empty strings.
         */
        public ClinicNbrOptionDto {
            nbrValue = nbrValue == null ? "" : nbrValue;
            nbrString = nbrString == null ? "" : nbrString;
        }

        /**
         * Returns the row identifier for JSP EL access.
         *
         * @return int clinic NBR row identifier
         */
        public int getId() {
            return id;
        }

        /**
         * Returns the NBR code value for JSP EL access.
         *
         * @return String non-null NBR code value
         */
        public String getNbrValue() {
            return nbrValue;
        }

        /**
         * Returns the NBR description for JSP EL access.
         *
         * @return String non-null NBR description
         */
        public String getNbrString() {
            return nbrString;
        }
    }
}
