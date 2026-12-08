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
/**
 * Trust and print boundary for patient letter templates (AUTH-CRIT-01).
 *
 * <p>A patient letter template is HTML data, never executable code. Nothing uploaded by a user
 * and nothing stored in {@code report_letters} is compiled or handed to JasperReports. This
 * package is the only boundary through which a patient letter template reaches a print engine.</p>
 *
 * @since 2026-12-04
 */
package io.github.carlos_emr.carlos.report.letter;
