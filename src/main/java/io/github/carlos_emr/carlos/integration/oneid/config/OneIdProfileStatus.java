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
package io.github.carlos_emr.carlos.integration.oneid.config;

/**
 * Lifecycle state of a clinic's Ontario ONE ID registration profile.
 *
 * @since 2026-12-05
 */
public enum OneIdProfileStatus {
    /** Profile is being edited or still contains unresolved onboarding provisional fields. */
    DRAFT,
    /** Profile passed structural, trust-root, schema, keystore, and discovery/JWKS validation. */
    VALIDATED,
    /** Profile is active for Ontario deployments; mode switches remain independently gated. */
    ACTIVE,
    /** Profile was explicitly disabled; active grants are invalidated on mode/profile generation advance. */
    DISABLED
}
