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
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpSession;

import java.io.Serial;
import java.io.Serializable;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The widget definitions this server has given the signed-in user's windows in this session, by
 * {@link ChartSpaceWidgetKey}, so that a widget box reads the definition it was built from and no
 * other (#6446 review).
 *
 * <p>A chart page is given its layout's widgets ({@link ViewChartSpaceController}), and a chart's
 * template editor is given each layout it checks for that chart only ({@link ChartSpaceLayoutController},
 * {@code method=check}), each widget with its key. The page sends the key back with every read of a
 * widget box; {@link ChartSpaceWidgetResolver} answers the definition held under that key. So a box
 * built from a layout kept for one chart reads that layout's widget, and a window opened before
 * another window saved a change reads what it shows, whatever widget the provider's saved layout
 * now has under the same id.</p>
 *
 * <p>Nothing here comes from a request: only definitions the server itself checked are held, and
 * each is checked again when it is read. The session holds at most {@link #MAX_DEFINITIONS}, the
 * least recently used given up first, as plain JSON text so the session stays serializable. A key
 * that is not held is answered from the provider's saved layout, else as
 * {@link BlockStatus#CHANGED}.</p>
 *
 * @since 2026-12-11
 */
public final class ChartSpaceIssuedWidgets implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** The session attribute holding this session's definitions. */
    static final String SESSION_ATTRIBUTE = ChartSpaceIssuedWidgets.class.getName();
    /** The most definitions one session holds: five full layouts of distinct widgets. */
    static final int MAX_DEFINITIONS = 5 * ChartSpaceLayoutValidator.MAX_WIDGETS;

    private static final ObjectMapper JSON = new ObjectMapper();
    // Creating the session's holder is the only step two requests could race on.
    private static final Object CREATE_LOCK = new Object();

    // Key -> the widget as {"type": ..., "settings": ...}; least recently used first.
    private final LinkedHashMap<String, String> definitions = new LinkedHashMap<>(16, 0.75f, true);

    private ChartSpaceIssuedWidgets() {
    }

    /**
     * Records that this session's page is given {@code layout}, and gives the keys to send with it.
     *
     * @param session the signed-in user's session
     * @param layout  a validated layout about to be sent to a page
     * @return each of the layout's widget ids, in layout order, with its key
     */
    public static Map<String, String> issue(HttpSession session, ChartSpaceLayout layout) {
        Map<String, String> keys = new LinkedHashMap<>();
        if (layout.widgets().isEmpty()) {
            return keys;
        }
        ChartSpaceIssuedWidgets issued;
        synchronized (CREATE_LOCK) {
            Object held = session.getAttribute(SESSION_ATTRIBUTE);
            if (held instanceof ChartSpaceIssuedWidgets existing) {
                issued = existing;
            } else {
                issued = new ChartSpaceIssuedWidgets();
                session.setAttribute(SESSION_ATTRIBUTE, issued);
            }
        }
        layout.widgets().forEach((id, widget) -> {
            String key = ChartSpaceWidgetKey.of(widget);
            issued.remember(key, definition(widget));
            keys.put(id, key);
        });
        // Set again, not only changed in place, so a session store that saves on change sees it.
        session.setAttribute(SESSION_ATTRIBUTE, issued);
        return keys;
    }

    /**
     * @param session the request's session; may be {@code null}
     * @return the definitions held for that session, or empty when none were issued
     */
    static Optional<ChartSpaceIssuedWidgets> of(HttpSession session) {
        if (session == null) {
            return Optional.empty();
        }
        try {
            Object held = session.getAttribute(SESSION_ATTRIBUTE);
            return held instanceof ChartSpaceIssuedWidgets issued ? Optional.of(issued) : Optional.empty();
        } catch (IllegalStateException invalidated) {
            // The session ended while the request ran: nothing is held for it.
            return Optional.empty();
        }
    }

    /**
     * @param key a well-formed key
     * @return the definition issued under it, as JSON for {@link ChartSpaceLayoutValidator}, or empty
     */
    synchronized Optional<String> definition(String key) {
        return Optional.ofNullable(definitions.get(key));
    }

    /** @return how many definitions are held */
    synchronized int size() {
        return definitions.size();
    }

    private synchronized void remember(String key, String json) {
        definitions.put(key, json);
        // One definition is added at a time, so at most the one least recently used has to go.
        if (definitions.size() > MAX_DEFINITIONS) {
            Iterator<String> eldest = definitions.keySet().iterator();
            eldest.next();
            eldest.remove();
        }
    }

    private static String definition(ChartSpaceWidget widget) {
        Map<String, Object> definition = new LinkedHashMap<>();
        definition.put("type", widget.type());
        definition.put("settings", widget.settings());
        // Validated settings are strings, numbers, booleans, lists and maps, so the tree always builds.
        return JSON.valueToTree(definition).toString();
    }
}
