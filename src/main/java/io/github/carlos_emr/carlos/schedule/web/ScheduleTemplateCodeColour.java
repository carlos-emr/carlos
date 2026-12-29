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
package io.github.carlos_emr.carlos.schedule.web;

/**
 * The colour of an appointment template code: which values are taken, and how they are stored.
 *
 * @since 2026-12-29
 */
public final class ScheduleTemplateCodeColour {

    private static final java.util.regex.Pattern HEX_COLOUR =
            java.util.regex.Pattern.compile("#?[a-fA-F0-9]{3}(?:[a-fA-F0-9]{3})?");
    /** CSS colour names are letters only; {@code scheduletemplatecode.color} is varchar(10). */
    private static final java.util.regex.Pattern NAMED_COLOUR = java.util.regex.Pattern.compile("[a-zA-Z]{3,10}");

    private ScheduleTemplateCodeColour() {
    }

    /**
     * Empty selects the default background. A colour is CSS hex ({@code #1b2c3d}), the bare hex
     * the Ontario seed stores ({@code EED2EE}), or a colour name ({@code green}, {@code ivory}),
     * which the form's own hint offers. Every accepted value is letters and digits after at most
     * one leading {@code #}, so it cannot leave the {@code background-color} declaration or the
     * {@code bgcolor} attribute the schedule pages write it into.
     *
     * @param value the posted or stored colour
     * @return whether the value may be stored and rendered
     */
    public static boolean validColour(String value) {
        return value != null && (value.isEmpty() || HEX_COLOUR.matcher(value).matches()
                || NAMED_COLOUR.matcher(value).matches());
    }

    /**
     * Gives bare hex its {@code #}. The schedule's {@code bgcolor} attribute reads either form,
     * but the editor's CSS preview reads only the prefixed one. A name that happens to be spelt
     * with hex letters ({@code fed}) is hex to a browser as well.
     *
     * @param value a colour {@link #validColour} accepts
     * @return the value to store and preview
     */
    public static String normalizedColour(String value) {
        return value != null && !value.startsWith("#") && HEX_COLOUR.matcher(value).matches() ? "#" + value : value;
    }
}
