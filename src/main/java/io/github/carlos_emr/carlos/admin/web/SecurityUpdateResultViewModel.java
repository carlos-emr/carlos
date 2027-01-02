/*
 * SPDX-License-Identifier: GPL-3.0-or-later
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
package io.github.carlos_emr.carlos.admin.web;

/**
 * Outcome view model rendered by {@code admin/securityupdate.jsp}.
 *
 * @param outcome           String name of the {@link SecurityUpdateOutcome}
 * @param providerNo        String submitted provider number for status display
 * @param passwordError     String resource key for a rejected password, or {@code null}
 * @param maxPasswordLength int maximum password character length for message formatting
 * @param conflictNo        String login identifier to reopen on edit conflict, or {@code null}
 * @since 2027-01-01
 */
public record SecurityUpdateResultViewModel(
        String outcome,
        String providerNo,
        String passwordError,
        int maxPasswordLength,
        String conflictNo) {
}
