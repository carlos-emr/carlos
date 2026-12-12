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
import java.util.Set;

/**
 * A kind of widget a ChartSpace layout may contain (#4349), such as "Latest result" or "Ocean".
 * Each type is a Spring bean; {@link ChartSpaceLayoutValidator} keeps a stored widget only when its
 * type is registered and the type accepts its settings, so a layout can never carry a type or a
 * setting the server does not know.
 *
 * <p>A type decides its own settings, and must accept only values from a fixed or server-side
 * list (a measurement type that exists, an eForm the clinic has), never free text that is later
 * used as markup, a URL or a query. It makes its own privilege checks when it loads, as a block
 * does.</p>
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

    /**
     * @return headings this type used by default before it was renamed: a stored widget titled one of
     *         them takes {@link #defaultTitle} instead, as if the provider had given none
     */
    default Set<String> formerDefaultTitles() {
        return Set.of();
    }

    /** @return {@code true} when a layout may hold at most one widget of this type (Ocean) */
    default boolean onePerLayout() {
        return false;
    }

    /**
     * Loads the widget for a patient. The endpoint only calls this with settings this type accepted,
     * taken from the signed-in provider's own resolved layout, never from the request.
     *
     * @param context  the user and patient; the program when {@link #needsProgram()}
     * @param settings settings this type accepted
     * @return the widget's rows, or its NO_ACCESS or EMPTY answer; never {@code null}
     */
    ChartSpaceBlockData load(ChartSpaceBlockContext context, Map<String, Object> settings);

    /** @return {@code true} when the widget filters by the chart's CAISI program, as a block may */
    default boolean needsProgram() {
        return false;
    }

    /**
     * The block whose records this widget shows. The legacy navbar gate of that block's box
     * ({@link LegacyNavbarCommands#gateObject}) applies to the widget too, so a role the clinic
     * denied the Measurements box, say, does not read the same measurements through a widget.
     *
     * @return the block id, or empty for a widget that shows no patient records
     */
    default Optional<String> recordBlockId() {
        return Optional.empty();
    }
}
