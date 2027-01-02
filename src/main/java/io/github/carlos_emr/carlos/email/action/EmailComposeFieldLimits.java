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
package io.github.carlos_emr.carlos.email.action;

import io.github.carlos_emr.carlos.email.core.EmailFieldLengthValidator;

/**
 * Column limits exposed to {@code email/emailCompose.jsp} for client-side pre-submit checks.
 *
 * @param maxSubjectChars      int subject limit in characters
 * @param maxPasswordChars     int password limit in characters
 * @param maxPasswordClueChars int password clue limit in characters
 * @param maxBlobTextUtf8Bytes int body/encrypted message/comment limit in UTF-8 bytes
 * @since 2027-01-01
 */
public record EmailComposeFieldLimits(
        int maxSubjectChars,
        int maxPasswordChars,
        int maxPasswordClueChars,
        int maxBlobTextUtf8Bytes) {

    /** Returns the authoritative limits from {@link EmailFieldLengthValidator}. */
    public static EmailComposeFieldLimits defaults() {
        return new EmailComposeFieldLimits(
                EmailFieldLengthValidator.MAX_SUBJECT_CHARS,
                EmailFieldLengthValidator.MAX_PASSWORD_CHARS,
                EmailFieldLengthValidator.MAX_PASSWORD_CLUE_CHARS,
                EmailFieldLengthValidator.MAX_BLOB_TEXT_UTF8_BYTES);
    }
}
