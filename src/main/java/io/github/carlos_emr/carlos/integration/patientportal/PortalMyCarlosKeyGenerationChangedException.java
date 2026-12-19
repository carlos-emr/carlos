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
 * The clinic's key inventory is no longer at the generation the caller expected: another request changed it first.
 *
 * <p>Its own type so that a caller can tell this race from any other {@link IllegalStateException} a provisioning call
 * can end with, such as a missing transaction or a failing audit write; those are faults and are not reported as "the
 * key is already listed". It stays an {@code IllegalStateException}, as the generation check always threw.</p>
 *
 * @since 2026-12-15
 */
public final class PortalMyCarlosKeyGenerationChangedException extends IllegalStateException {
    private static final long serialVersionUID = 1L;

    PortalMyCarlosKeyGenerationChangedException() {
        super("clinic public key catalogue generation changed");
    }
}
