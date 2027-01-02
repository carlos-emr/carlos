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
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.phone.PhoneFormResult;

/**
 * A master record was not saved, and nothing of it was stored. The message holds nothing of the patient.
 *
 * @since 2026-12-31
 */
final class MasterRecordRefusedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** Why it was refused. */
    sealed interface Reason {
    }

    /** The patient has no row (any more). */
    record Missing() implements Reason {
    }

    /**
     * Somebody has saved the patient since the form was opened.
     *
     * @param currentVersion the version of the record now
     * @param differences    what the form and the record have now, where they differ
     */
    record Stale(String currentVersion, List<DemographicEditVersion.Difference> differences) implements Reason {
    }

    /** A phone number cannot be stored. */
    record Phones(PhoneFormResult result) implements Reason {
    }

    /** Values do not fit their columns; one message for each, without the value. */
    record TooLong(List<String> problems) implements Reason {
    }

    // Only the controller reads it, in the same request.
    private final transient Reason reason;

    MasterRecordRefusedException(Reason reason) {
        super("The master record was not saved: " + reason.getClass().getSimpleName());
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }
}
