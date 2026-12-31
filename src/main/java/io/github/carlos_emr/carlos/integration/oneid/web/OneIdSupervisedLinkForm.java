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
package io.github.carlos_emr.carlos.integration.oneid.web;

/**
 * What an administrator sends to confirm the first ONE ID link of another person.
 *
 * @param attemptId         the waiting request
 * @param checkCode         the code that the other person read out from their page
 * @param notificationEmail where that person gets the security notices
 * @param ownOneIdSeen      whether the administrator saw that the person used their own ONE ID
 * @since 2026-12-31
 */
public record OneIdSupervisedLinkForm(Long attemptId, String checkCode, String notificationEmail,
        boolean ownOneIdSeen) {
}
