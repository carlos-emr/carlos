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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.common;

/**
 * Immutable page model for {@code common/OntarioMDRedirect.jsp}.
 *
 * @param outcome      Outcome classification of the OntarioMD authentication request
 * @param jsessionId   String OntarioMD session ID when authenticated
 * @param ptLoginToken String OntarioMD login token when authenticated
 * @param keyword      String requested OntarioMD keyword
 * @param params       String requested OntarioMD parameter string
 * @param requestor    String configured incoming requestor identifier
 * @param username     String clinic OntarioMD username
 * @since 2027-01-01
 */
public record OntarioMdRedirectViewModel(
        Outcome outcome,
        String jsessionId,
        String ptLoginToken,
        String keyword,
        String params,
        String requestor,
        String username) {

    /** Possible display outcomes for the OntarioMD redirect page. */
    public enum Outcome {
        REDIRECT,
        UNAVAILABLE,
        INVALID_CREDENTIALS,
        INVALID_REQUESTOR
    }

    /** Creates the unavailable view model. */
    public static OntarioMdRedirectViewModel unavailable() {
        return new OntarioMdRedirectViewModel(Outcome.UNAVAILABLE, "", "", "", "", "", "");
    }

    /** Creates the invalid-credentials view model. */
    public static OntarioMdRedirectViewModel invalidCredentials() {
        return new OntarioMdRedirectViewModel(Outcome.INVALID_CREDENTIALS, "", "", "", "", "", "");
    }

    /** Creates the invalid-requestor view model. */
    public static OntarioMdRedirectViewModel invalidRequestor() {
        return new OntarioMdRedirectViewModel(Outcome.INVALID_REQUESTOR, "", "", "", "", "", "");
    }

    /** Creates the authenticated auto-submit redirect view model. */
    public static OntarioMdRedirectViewModel redirect(
            String jsessionId,
            String ptLoginToken,
            String keyword,
            String params,
            String requestor,
            String username) {
        return new OntarioMdRedirectViewModel(
                Outcome.REDIRECT,
                jsessionId,
                ptLoginToken,
                keyword,
                params,
                requestor,
                username);
    }
}
