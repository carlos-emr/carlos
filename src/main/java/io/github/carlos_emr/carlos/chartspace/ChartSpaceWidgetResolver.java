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

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * Finds a widget of the signed-in provider's layout for the block endpoint (#4349). The widget and
 * its settings come from the layout the provider sees ({@link ChartSpaceLayoutService#resolve}),
 * already validated, never from the request: a request only names the widget's id, so a caller can
 * never make a widget read something its layout does not say.
 *
 * @since 2026-12-03
 */
@Service
public class ChartSpaceWidgetResolver {

    /**
     * A widget and its registered type.
     *
     * @param widget the widget, as the provider's layout holds it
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
     * @param providerNo the signed-in provider
     * @param widgetId   the requested id, as sent; may be {@code null}
     * @return the widget of that id in the provider's layout, or empty
     */
    public Optional<Found> find(String providerNo, String widgetId) {
        return finder(providerNo).apply(widgetId);
    }

    /**
     * Finds several widgets of one provider's layout, resolving the layout once, on the first
     * widget id, rather than once per widget: a page asks for its widgets together, and resolving a
     * layout reads and validates it (#4349). For one request only; the layout is not kept beyond it.
     *
     * @param providerNo the signed-in provider
     * @return a lookup by widget id, as {@link #find}
     */
    public Function<String, Optional<Found>> finder(String providerNo) {
        return finder(providerNo, null);
    }

    /**
     * As {@link #finder(String)}, also finding a widget the provider's saved layout does not hold
     * yet in the widgets a chart sent: those of its unsaved, chart-only layout. They are checked
     * exactly as a layout is ({@link ChartSpaceLayoutValidator#parse}: a registered type, settings
     * the type accepts); a saved widget of the same id always wins, so a request can never change
     * what a saved widget shows.
     *
     * @param providerNo the signed-in provider
     * @param submitted  the page's widget definitions as JSON, by id; may be {@code null}
     * @return a lookup by widget id
     */
    public Function<String, Optional<Found>> finder(String providerNo, String submitted) {
        AtomicReference<Map<String, ChartSpaceWidget>> unsaved = new AtomicReference<>();
        Function<String, Optional<Found>> saved = savedFinder(providerNo);
        return widgetId -> {
            Optional<Found> found = saved.apply(widgetId);
            if (found.isPresent() || submitted == null || submitted.isBlank()
                    || widgetId == null || !ChartSpaceLayoutValidator.WIDGET_ID.matcher(widgetId).matches()) {
                return found;
            }
            if (unsaved.get() == null) {
                unsaved.set(submittedWidgets(submitted));
            }
            ChartSpaceWidget widget = unsaved.get().get(widgetId);
            return widget == null ? Optional.empty()
                    : validator.widgetType(widget.type()).map(type -> new Found(widget, type));
        };
    }

    /** The submitted widgets, checked as a layout's are; none when the text is not a widget map. */
    private Map<String, ChartSpaceWidget> submittedWidgets(String submitted) {
        if (submitted.length() > ChartSpaceLayoutValidator.MAX_JSON_LENGTH || !submitted.strip().startsWith("{")) {
            return Map.of();
        }
        return validator.parse("{\"version\":" + ChartSpaceLayout.CURRENT_VERSION + ",\"widgets\":" + submitted + "}")
                .map(ChartSpaceLayout::widgets).orElse(Map.of());
    }

    private Function<String, Optional<Found>> savedFinder(String providerNo) {
        AtomicReference<Map<String, ChartSpaceWidget>> resolved = new AtomicReference<>();
        return widgetId -> {
            if (widgetId == null || !ChartSpaceLayoutValidator.WIDGET_ID.matcher(widgetId).matches()) {
                return Optional.empty();
            }
            if (resolved.get() == null) {
                resolved.set(layouts.resolve(providerNo).layout().widgets());
            }
            ChartSpaceWidget widget = resolved.get().get(widgetId);
            if (widget == null) {
                return Optional.empty();
            }
            return validator.widgetType(widget.type()).map(type -> new Found(widget, type));
        };
    }
}
