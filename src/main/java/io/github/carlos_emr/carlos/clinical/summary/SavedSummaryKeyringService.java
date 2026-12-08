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
package io.github.carlos_emr.carlos.clinical.summary;

/**
 * Supplies the saved-summary keyring. Reading the file, its permission checks and any caching belong to the
 * implementation; the service asks for it each time it seals or opens, so a rotated keyring is picked up.
 *
 * @since 2026-12-03
 */
@FunctionalInterface
public interface SavedSummaryKeyringService {
    /**
     * @return the keyring
     * @throws IllegalStateException when no valid keyring is configured; saving and showing saved summaries then stop,
     *     and the on-demand summary still works
     */
    SavedSummaryKeyring keyring();
}
