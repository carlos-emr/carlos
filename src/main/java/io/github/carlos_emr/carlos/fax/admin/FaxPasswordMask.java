/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2017-2024. Juno EMR. All Rights Reserved.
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
 * Originally written for the Department of Family Medicine, McMaster University.
 * Portions contributed by Juno EMR.
 * Now maintained by the CARLOS EMR Project.
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.fax.admin;

/**
 * What the fax account form shows in place of a password that is already stored.
 *
 * @since 2026-12-29
 */
public final class FaxPasswordMask {

    /** Sentinel value sent by the UI to indicate a stored password should not be overwritten. */
    public static final String PASSWORD_MASK_SENTINEL = "**********";

    private FaxPasswordMask() {
    }

    /**
     * Returns {@link #PASSWORD_MASK_SENTINEL} when the stored password is non-empty,
     * or an empty string when no password has been stored yet.
     *
     * <p>Use this helper in view templates to populate password input fields without
     * revealing the actual credential to the browser.</p>
     *
     * @param storedPassword the stored (encrypted) password value read from the database
     * @return mask sentinel string or empty string
     */
    public static String maskPasswordForDisplay(String storedPassword) {
        return (storedPassword != null && !storedPassword.isEmpty()) ? PASSWORD_MASK_SENTINEL : "";
    }
}
