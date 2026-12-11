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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * The key of a widget definition: what a widget box was built from, named so the box's reads can
 * ask for that definition and no other (#6446 review). A layout gives a widget id such as
 * {@code w1} to whatever widget sits in that place, and the template editor reuses a free id, so
 * an id alone can name a different widget in another window, or in a layout kept for one chart.
 *
 * <p>The key is the SHA-256 of the widget's type and settings, written as JSON with every map's
 * entries in key order, so equal definitions always have equal keys. The title is left out: it is
 * only the box's heading and changes nothing that is read. The server issues keys
 * ({@link ChartSpaceIssuedWidgets}); the page only sends them back, so it never has to compute one.</p>
 *
 * @since 2026-12-11
 */
public final class ChartSpaceWidgetKey {

    /** A key as issued and as accepted from a request: 64 lowercase hexadecimal digits. */
    static final Pattern PATTERN = Pattern.compile("[0-9a-f]{64}");

    // Every map, the settings' nested maps included, is written in key order.
    private static final ObjectMapper CANONICAL = JsonMapper.builder()
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();
    // Separates these hashes from any other SHA-256 of the same text; changed only with the format.
    private static final String DOMAIN = "carlos.chartspace.widget.v1\n";

    private ChartSpaceWidgetKey() {
    }

    /**
     * @param widget a widget as a validated layout holds it
     * @return its key
     */
    public static String of(ChartSpaceWidget widget) {
        Map<String, Object> definition = new TreeMap<>();
        definition.put("type", widget.type());
        definition.put("settings", widget.settings());
        // Validated settings are strings, numbers, booleans, lists and maps, so the tree always builds.
        byte[] text = (DOMAIN + CANONICAL.valueToTree(definition).toString()).getBytes(StandardCharsets.UTF_8);
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(text));
        } catch (NoSuchAlgorithmException e) {
            // Every Java platform must provide SHA-256.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * @param layout a validated layout
     * @return each of its widget ids, in layout order, with its widget's key
     */
    public static Map<String, String> of(ChartSpaceLayout layout) {
        Map<String, String> keys = new LinkedHashMap<>();
        layout.widgets().forEach((id, widget) -> keys.put(id, of(widget)));
        return keys;
    }

    /**
     * @param key text from a request; may be {@code null}
     * @return whether it has the form of a key
     */
    static boolean isWellFormed(String key) {
        return key != null && PATTERN.matcher(key).matches();
    }
}
