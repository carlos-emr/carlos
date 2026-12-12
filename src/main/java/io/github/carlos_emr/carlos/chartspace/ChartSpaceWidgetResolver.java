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

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Finds the widget definition a widget box was built from, for the block endpoint (#4349, and the
 * #6446 review). A request names the box's widget id and the {@link ChartSpaceWidgetKey} the page
 * was given with its definition; the definition itself never comes from the request. It is one the
 * server checked and issued to this session ({@link ChartSpaceIssuedWidgets}), checked again here,
 * else the widget of the provider's saved layout ({@link ChartSpaceLayoutService#resolve}) with that
 * key. A box therefore never shows another widget's data under its heading: the template editor
 * reuses a free widget id for a new widget, and another window may save a different widget under
 * the id a box shows.
 *
 * @since 2026-12-03
 */
@Service
public class ChartSpaceWidgetResolver {

    /**
     * A widget and its registered type.
     *
     * @param widget the widget: the type and settings the page that built the box was given
     * @param type   its type
     */
    public record Found(ChartSpaceWidget widget, ChartSpaceWidgetType type) {
    }

    private final ChartSpaceLayoutService layouts;
    private final ChartSpaceLayoutValidator validator;

    @Autowired
    public ChartSpaceWidgetResolver(ChartSpaceLayoutService layouts, ChartSpaceLayoutValidator validator) {
        this.layouts = layouts;
        this.validator = validator;
    }

    /**
     * @param id a box id from a request; may be {@code null}
     * @return whether it has the form of a widget id ({@code w1}, {@code w2}...)
     */
    public static boolean isWidgetId(String id) {
        return id != null && ChartSpaceLayoutValidator.WIDGET_ID.matcher(id).matches();
    }

    /**
     * Looks up the widgets of one request, as a batch block request asks for several: the provider's
     * saved layout is resolved, and so validated with its lookups, at most once, and only for a key
     * the session does not hold.
     *
     * @param providerNo the signed-in provider
     * @param issued     the definitions issued to this session, or {@code null} for none
     * @return a lookup of widget id and key (as sent; either may be {@code null}) to the widget the
     *         key names, or empty when the id is not a widget id or the key names no definition
     *         this session or the provider's saved layout has
     */
    public BiFunction<String, String, Optional<Found>> finder(String providerNo, ChartSpaceIssuedWidgets issued) {
        return new BiFunction<>() {
            // The provider's saved widgets by key, read once, when a key the session lacks is asked for.
            private Map<String, ChartSpaceWidget> saved;

            @Override
            public Optional<Found> apply(String widgetId, String key) {
                if (!isWidgetId(widgetId) || !ChartSpaceWidgetKey.isWellFormed(key)) {
                    return Optional.empty();
                }
                Optional<ChartSpaceWidget> widget = issued == null ? Optional.empty()
                        : issued.definition(key).flatMap(validator::widget)
                        // Checked again: a definition the session holds counts only while it still
                        // validates to the very same type and settings.
                        .filter(checked -> key.equals(ChartSpaceWidgetKey.of(checked)));
                if (widget.isEmpty()) {
                    widget = Optional.ofNullable(savedByKey().get(key));
                }
                return widget.flatMap(found -> validator.widgetType(found.type()).map(type -> new Found(found, type)));
            }

            private Map<String, ChartSpaceWidget> savedByKey() {
                if (saved == null) {
                    saved = new HashMap<>();
                    layouts.resolve(providerNo).layout().widgets().values()
                            .forEach(widget -> saved.put(ChartSpaceWidgetKey.of(widget), widget));
                }
                return saved;
            }
        };
    }
}
