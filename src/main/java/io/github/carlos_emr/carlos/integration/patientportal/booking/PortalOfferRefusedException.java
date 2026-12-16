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
package io.github.carlos_emr.carlos.integration.patientportal.booking;

/**
 * New times were refused before anything was stored, because of how the clinic is set up now
 * rather than because the request is malformed (#6427 review). The staff dialog answers each
 * {@link #reason()} with its own message, and a retry of an operation that already has times never
 * gets one of these: it is answered with the times it was given.
 */
public class PortalOfferRefusedException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** Booking sync is off, so a time a patient picks would never become an appointment. */
    public static final String SYNC_OFF = "sync_off";
    /** The visit mode the dialog showed is not one the clinic lets staff choose now. */
    public static final String VISIT_MODE_UNAVAILABLE = "visit_mode_unavailable";

    private final String reason;

    public PortalOfferRefusedException(String reason) {
        super("offered times refused: " + reason);
        this.reason = reason;
    }

    /** One of the reason codes above, safe to send to the browser. */
    public String reason() {
        return reason;
    }
}
