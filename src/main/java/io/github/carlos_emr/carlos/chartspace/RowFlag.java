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
package io.github.carlos_emr.carlos.chartspace;

/**
 * A marker on a {@link RowBlockDto.Row}. The page shows each as a text label or hidden text as well
 * as any styling, so no marker depends on colour alone.
 *
 * @since 2026-11-30
 */
public enum RowFlag {
    /** Abnormal result (labs, documents). */
    ABNORMAL,
    /** Flagged urgent (documents). */
    URGENT,
    /** Not yet opened by the signed-in provider (labs). */
    UNREAD,
    /** Past its date: a tickler past its service date, a consultation past the warning period. */
    OVERDUE,
    /** High priority (ticklers). */
    HIGH_PRIORITY,
    /** A lab requisition with no report linked yet (the legacy {@code *name*} on Forms). */
    NO_REPORT,
    /** Nobody knows whether a report is linked to this requisition: it could not be read, or the user may not read it. */
    REPORT_UNKNOWN,
    /** This installation cannot open the record, for example because its form is not installed. */
    UNAVAILABLE
}
