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
package io.github.carlos_emr.carlos.integration.smart.web;

/**
 * What the last button did, as the address of the SMART administration names it.
 *
 * @param revoked how many grants were withdrawn
 * @since 2026-12-31
 */
public record SmartAdminDoneForm(String saved, String rotated, String withdrawn, String revoked) {

    /** @return key of the text that says it, {@code null} if the address names nothing the page knows */
    String messageKey() {
        if ("1".equals(saved)) {
            return "smart.admin.done.saved";
        }
        if ("1".equals(rotated)) {
            return "smart.admin.done.rotated";
        }
        if ("1".equals(withdrawn)) {
            return "smart.admin.done.withdrawn";
        }
        return revokedGrants() == null ? null : "smart.admin.done.revoked";
    }

    /** @return {@code null} unless the address holds a number of grants */
    Integer revokedGrants() {
        return revoked != null && revoked.matches("\\d{1,9}") ? Integer.valueOf(revoked) : null;
    }
}
