/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.web;

/**
 * One attempt to load the consent viewlet, as text: {@code DhdrConsentStepValidator} reads it.
 *
 * @param overrideRef   the decision that the viewlet was opened for
 * @param attemptNo     1 to 3
 * @param status        {@code LOADED}, {@code FAILED} or {@code BLOCKED}
 * @param endpoint      origin and path of the viewlet; it is recorded and never called
 * @param blockedOrigin the origin that the browser refused to frame, for {@code BLOCKED}
 */
public record DhdrViewletAttemptForm(String overrideRef, String attemptNo, String status, String endpoint,
        String blockedOrigin) {
}
