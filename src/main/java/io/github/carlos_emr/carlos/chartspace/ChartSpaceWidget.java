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

import java.util.Map;

/**
 * A widget a provider or clinic added to a ChartSpace layout (#4349): a widget type plus its
 * settings, so one type makes many boxes ("Latest result" for ECG, for Holter, ...). It sits in the
 * layout's regions under its own id ({@code w1}, {@code w2}, ...) like a built-in box.
 *
 * <p>Built only by {@link ChartSpaceLayoutValidator}: the type is a registered
 * {@link ChartSpaceWidgetType}, the title is plain text of at most
 * {@link ChartSpaceLayoutValidator#MAX_TITLE_LENGTH} characters, and the settings are what that
 * type accepted. The page renders the title as text, never as markup.</p>
 *
 * @param type     the widget type id
 * @param title    the box heading
 * @param settings the type's settings, as cleaned by the type
 * @since 2026-12-03
 */
public record ChartSpaceWidget(String type, String title, Map<String, Object> settings) {

    public ChartSpaceWidget {
        settings = settings == null ? Map.of() : Map.copyOf(settings);
    }
}
