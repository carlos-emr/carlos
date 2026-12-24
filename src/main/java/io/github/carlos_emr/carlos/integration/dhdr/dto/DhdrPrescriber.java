/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

/**
 * The prescriber of a dispense (DHDR04.01 l to n, DHDR06.01 e and f).
 *
 * @param firstName        String the given names joined by a space, or {@code null}
 * @param lastName         String the family name, or {@code null}
 * @param phone            String the phone number, or {@code null}
 * @param identifier       String the licence number, or {@code null}
 * @param identifierSystem String the naming system of that number, which tells the regulatory body, or {@code null}
 * @since 2026-12-08
 */
public record DhdrPrescriber(String firstName, String lastName, String phone, String identifier, String identifierSystem) {

    /**
     * @return boolean whether nothing at all is known of the prescriber
     */
    public boolean isEmpty() {
        return firstName == null && lastName == null && phone == null && identifier == null
                && identifierSystem == null;
    }
}
