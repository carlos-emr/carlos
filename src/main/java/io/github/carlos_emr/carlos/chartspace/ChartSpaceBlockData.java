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
package io.github.carlos_emr.carlos.chartspace;

/**
 * What one ChartSpace block's endpoint returns: a {@link BlockStatus} and the block's own rows.
 *
 * <p>Each block defines its own record (for example {@link AllergyBlockDto}); the shared endpoint
 * serializes it as JSON as it is. Every record carries {@code status} so the page can tell "no data"
 * ({@link BlockStatus#EMPTY}) from "not allowed to see it" ({@link BlockStatus#NO_ACCESS}).</p>
 *
 * @since 2026-11-30
 */
public interface ChartSpaceBlockData {

    /** @return the block's load status; never {@code null} */
    BlockStatus status();
}
