/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.login;

/**
 * The fields of a request to {@link Login2Action}.
 *
 * @param username the user name as typed
 * @param password the password in plain text, never to be logged or kept
 * @param pin the PIN as typed; {@link Login2Action#loginPinOrBlank} decides whether it goes to the credential check
 * @param propname name of a user property (an old field)
 * @param oldPassword the present password, on the page of a forced password reset
 * @param newPassword the new password, on that page
 * @param confirmPassword the new password again, on that page
 * @param code six-digit code of the authenticator app (RFC 6238)
 * @param mfaRegistrationFlow a hint only: the pending challenge on the server decides whether this is a registration,
 *         so that a client cannot choose the security branch
 * @since 2026-12-29
 */
public record LoginForm(String username, String password, String pin, String propname, String oldPassword,
        String newPassword, String confirmPassword, String code, boolean mfaRegistrationFlow) {

    /** Names no value: it carries passwords and codes. */
    @Override
    public String toString() {
        return "LoginForm";
    }
}
