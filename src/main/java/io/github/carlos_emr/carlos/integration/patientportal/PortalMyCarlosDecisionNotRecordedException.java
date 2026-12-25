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
package io.github.carlos_emr.carlos.integration.patientportal;

/**
 * A device approval or removal was not made because its audit entry could not be written. The entry is written in the
 * decision's own transaction, so throwing this rolls the whole decision back: nothing changed, and staff can try again.
 *
 * <p>The cause is kept, so a lock conflict on the log table is still recognised as one and the transaction retried.
 * Its message names no patient, device or provider.</p>
 *
 * @since 2026-12-15
 */
public final class PortalMyCarlosDecisionNotRecordedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public PortalMyCarlosDecisionNotRecordedException(RuntimeException cause) {
        super("myCarlos device decision not made: its audit entry could not be written", cause);
    }
}
