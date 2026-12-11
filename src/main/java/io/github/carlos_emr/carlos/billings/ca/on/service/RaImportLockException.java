/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.billings.ca.on.service;

/** An RA import was refused before commit because its payment-date locks could not be held. */
public final class RaImportLockException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final boolean busy;

    private RaImportLockException(boolean busy, String message, Throwable cause) {
        super(message, cause);
        this.busy = busy;
    }

    public static RaImportLockException busy() {
        return new RaImportLockException(true, "Timed out waiting for an RA payment-date lock.", null);
    }

    public static RaImportLockException unavailable(String message) {
        return unavailable(message, null);
    }

    public static RaImportLockException unavailable(String message, Throwable cause) {
        return new RaImportLockException(false, message, cause);
    }

    public boolean isBusy() {
        return busy;
    }
}
