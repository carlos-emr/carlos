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

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;
import java.util.Optional;

/**
 * A kind of widget a ChartSpace layout may contain (#4349), such as "Latest result" or "Ocean".
 * Each type is a Spring bean; {@link ChartSpaceLayoutValidator} keeps a stored widget only when its
 * type is registered and the type accepts its settings, so a layout can never carry a type or a
 * setting the server does not know.
 *
 * <p>A type decides its own settings, and must accept only values from a fixed or server-side
 * list (a measurement type that exists, an eForm the clinic has), never free text that is later
 * used as markup, a URL or a query.</p>
 *
 * @since 2026-12-03
 */
public interface ChartSpaceWidgetType {

    /**
     * @return the stored type id: lower camel case ASCII matching the block id rule, never changed
     *         once released
     */
    String typeId();

    /**
     * @param settings the submitted settings, possibly {@code null} or not an object
     * @return the settings to store, or empty when they are not acceptable, in which case the
     *         widget is dropped
     */
    Optional<Map<String, Object>> cleanSettings(JsonNode settings);

    /**
     * @param settings settings this type accepted
     * @return the heading used when the provider gave none
     */
    String defaultTitle(Map<String, Object> settings);

    /** @return {@code true} when a layout may hold at most one widget of this type (Ocean) */
    default boolean onePerLayout() {
        return false;
    }
}
