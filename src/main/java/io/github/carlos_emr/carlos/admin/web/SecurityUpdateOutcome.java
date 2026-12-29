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
 */
package io.github.carlos_emr.carlos.admin.web;

/**
 * What {@link SecurityUpdateController} tells {@code securityupdate.jsp} about a save of a login record.
 *
 * @since 2026-12-29
 */
public final class SecurityUpdateOutcome {

    /** Request attribute naming the outcome {@code securityupdate.jsp} reports (one of the {@code OUTCOME_*} values). */
    public static final String OUTCOME_ATTRIBUTE = "securityUpdateOutcome";
    /** Request attribute: the message key of a refused password, set with {@link #OUTCOME_PASSWORD_INVALID}. */
    public static final String PASSWORD_ERROR_ATTRIBUTE = "securityUpdatePasswordError";

    public static final String OUTCOME_SAVED = "saved";
    public static final String OUTCOME_USER_NAME_INVALID = "userNameInvalid";
    public static final String OUTCOME_PASSWORD_INVALID = "passwordInvalid";
    public static final String OUTCOME_PIN_INVALID = "pinInvalid";
    public static final String OUTCOME_FAILED = "failed";
    /** The form was rendered before another save changed the login; answered with HTTP 409. */
    public static final String OUTCOME_EDIT_CONFLICT = "editConflict";
    /** Request attribute: the {@code security_no} the conflict page offers to reopen. */
    public static final String CONFLICT_NO_ATTRIBUTE = "securityUpdateConflictNo";

    private SecurityUpdateOutcome() {
    }
}
