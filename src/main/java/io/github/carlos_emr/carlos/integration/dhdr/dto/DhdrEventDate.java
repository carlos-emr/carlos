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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.LocalDate;

/**
 * A date DHDR returned for an event, ready to show, filter and sort.
 *
 * @param date    LocalDate the day at the clinic; the first day of the month or year when the
 *                source gave no more than that
 * @param display String the value in the one DHDR date format, with the time when the source had one
 * @param sortKey long milliseconds since the epoch, for ordering events
 * @since 2026-12-08
 */
public record DhdrEventDate(LocalDate date, String display, long sortKey) {
}
