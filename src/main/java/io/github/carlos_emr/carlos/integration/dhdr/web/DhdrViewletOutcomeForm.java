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
 * How the consent viewlet ended, as text: {@code DhdrConsentStepValidator} reads it.
 *
 * @param overrideRef the decision that the viewlet was opened for
 * @param successCode the codes of the message that the viewlet sent, as {@code errorCode} and {@code utilityCode}
 * @param dropped     how many codes the page left out because there were too many
 */
public record DhdrViewletOutcomeForm(String overrideRef, String ending, String[] successCode, String[] errorCode,
        String[] utilityCode, String dropped) {
}
