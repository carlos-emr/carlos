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

/**
 * Flat non-entity DTOs, among them the form classes of administration pages ({@code *FormDto}).
 *
 * <p>A form class holds exactly the fields a form may fill in. A form is never bound to a JPA
 * {@code @Entity}: a sender could set every column, such as lifecycle, ownership or relationship
 * properties. The managed entity is loaded by its validated identifier, and the fields are copied
 * onto it.</p>
 *
 * @since 2026-12-06
 */
package io.github.carlos_emr.carlos.commn.dto;
