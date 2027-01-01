/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.admin.web;

/**
 * Form fields submitted by {@code admin/securityaddarecord.jsp} to create a new login record.
 *
 * @param user_name          String login name
 * @param password           String new password in plain text
 * @param conPassword        String password confirmation
 * @param provider_no        String target provider identifier
 * @param role_name          String initial role chosen for the login
 * @param b_ExpireSet        Integer {@code 1} if an expiry date applies, or {@code null} when unchecked
 * @param date_ExpireDate    String expiry date ({@code yyyy-MM-dd})
 * @param b_RemoteLockSet    Integer {@code 1} if remote PIN locking is enabled, or {@code null}
 * @param b_LocalLockSet     Integer {@code 1} if local PIN locking is enabled, or {@code null}
 * @param pin                String optional numeric PIN
 * @param conPin             String PIN confirmation
 * @param forcePasswordReset String {@code "1"} to require a password change on first login
 * @param enableMfa          String {@code "1"} to enable MFA for the new login
 * @since 2027-01-01
 */
public record LoginRecordCreateForm(
        String user_name,
        String password,
        String conPassword,
        String provider_no,
        String role_name,
        Integer b_ExpireSet,
        String date_ExpireDate,
        Integer b_RemoteLockSet,
        Integer b_LocalLockSet,
        String pin,
        String conPin,
        String forcePasswordReset,
        String enableMfa) {

    /**
     * Omits all field values because this record carries plaintext credentials.
     *
     * @return String constant type label
     */
    @Override
    public String toString() {
        return "LoginRecordCreateForm";
    }
}
