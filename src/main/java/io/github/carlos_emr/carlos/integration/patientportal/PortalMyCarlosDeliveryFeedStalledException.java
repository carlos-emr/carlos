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
 * The myCarlos delivery feed did not move: a device removal the portal reported could not be written to the audit log,
 * so the page that carried it was rolled back whole and its events are collected again at the next check. It stays
 * stalled, for every patient of the clinic, until the audit log accepts the entry again.
 *
 * <p>An {@link IllegalStateException}, so the staff page answers it as "unavailable" (a 503), not an error page. The
 * cause is kept, so a lock conflict on the log table is still recognised and retried; the message names no patient,
 * device or provider.</p>
 *
 * @since 2026-12-15
 */
public final class PortalMyCarlosDeliveryFeedStalledException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    PortalMyCarlosDeliveryFeedStalledException(RuntimeException cause) {
        super("myCarlos delivery feed stalled: a portal device removal could not be written to the audit log", cause);
    }
}
