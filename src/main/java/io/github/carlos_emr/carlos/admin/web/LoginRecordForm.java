/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * Modifications by CARLOS Contributors, 2026.
 * The fields come from securityupdatesecurity.jsp and SecurityUpdate2Action.java.
 */
package io.github.carlos_emr.carlos.admin.web;

/**
 * The fields of the page that changes a login. A box that is not ticked or cannot be ticked sends nothing.
 *
 * @param b_ExpireSet       1 if the login expires on {@code date_ExpireDate}
 * @param password          the new password in plain text, or stars that keep the stored one
 * @param lockFlagsEditable "1" if the page offered the two lock boxes: they are disabled while MFA is ticked, and
 *                          absent without the legacy PIN section (#4503)
 * @param pin               the new PIN in plain text, or stars that keep the stored one
 * @param securityVersion   the state of the login that the page showed
 * @since 2026-12-29
 */
public record LoginRecordForm(String security_no, String user_name, String password, String conPassword,
        String provider_no, Integer b_ExpireSet, String date_ExpireDate, String lockFlagsEditable,
        Integer b_LocalLockSet, Integer b_RemoteLockSet, String pin, String forcePasswordReset, String enableMfa,
        String securityVersion) {

    /** Names no value: it carries a password and a PIN. */
    @Override
    public String toString() {
        return "LoginRecordForm";
    }
}
