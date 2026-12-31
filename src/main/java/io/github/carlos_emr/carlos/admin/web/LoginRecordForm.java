/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
