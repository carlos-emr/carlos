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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

/**
 * One dosage instruction of a dispense. The pharmacy's own wording is kept beside the structured
 * dose and frequency because the two can disagree, and the page shows both.
 *
 * @param dose      String the dose with its unit, or {@code null}
 * @param frequency DhdrFrequency the structured frequency, or {@code null}
 * @param text      String the pharmacy's wording of the instruction, or {@code null}
 * @since 2026-12-08
 */
public record DhdrDosage(String dose, DhdrFrequency frequency, String text) {
}
