/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.chartspace;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Turns a submitted or stored ChartSpace layout into a valid {@link ChartSpaceLayout} (#4349). It is
 * the only way outside data becomes a layout: the save endpoint runs it before storing, and the
 * layout service runs it again on every read, so a row edited in the database is never trusted.
 *
 * <p>Nothing here is rejected for being unknown; it is dropped, so a layout saved by a later
 * release (a box or widget type this server does not have) still opens. What is kept:</p>
 * <ul>
 *   <li>box ids of registered blocks and of the layout's own valid widgets, each once (the first of
 *       top, left, right wins), with at most {@link #TOP_MAX} above the notes and the rest moved to the start
 *       of the right column, as the page does;</li>
 *   <li>per box: a known {@link ChartSpaceBoxMode}, rows from {@link #MIN_ROWS} to {@link #MAX_ROWS}
 *       or {@link #ROWS_NO_LIMIT},
 *       a {@code #rrggbb} heading colour, a text size from {@link #TEXT_SIZES} and a bold heading;
 *       anything else falls back to the default;</li>
 *   <li>at most {@link #MAX_WIDGETS} widgets with an id like {@code w12}, a registered type that
 *       accepts their settings, at most one of a one-per-layout type, and a plain-text title;</li>
 *   <li>the page's sizes ({@link ChartSpacePageSizes}) within their ranges;</li>
 *   <li>the patient bar's rows of {@link ChartSpaceHeaderItem header items}, always with the
 *       {@link ChartSpaceHeaderItem#REQUIRED required} ones ({@link #header}); a save without one is
 *       refused ({@link #parseSubmitted}).</li>
 * </ul>
 * <p>A registered block or widget the layout does not place is added to the end of the right column
 * in "More boxes", so a block added in a later release is found, not lost.</p>
 *
 * <p>Refused outright (empty result): no text, more than {@link #MAX_JSON_LENGTH} characters, not a
 * JSON object, a name given twice in one object or anything after the object (pasted text that
 * could be read two ways), or a {@code version} other than {@link ChartSpaceLayout#CURRENT_VERSION}.</p>
 *
 * @since 2026-12-03
 */
@Component
public class ChartSpaceLayoutValidator {

    /** Boxes allowed above the notes: the legacy eChart's four, and room for more once the area is made taller. */
    public static final int TOP_MAX = 12;
    /** Longest layout document accepted, in characters. A full layout is a few kilobytes. */
    public static final int MAX_JSON_LENGTH = 32_768;
    /** The most UTF-8 bytes a stored layout may take: {@code chartspace_layout.layout_json} is a TEXT column. */
    static final int MAX_STORED_BYTES = 65_535;
    /** Longest widget title, in characters. */
    public static final int MAX_TITLE_LENGTH = 40;
    /** Most widgets one layout may hold. */
    public static final int MAX_WIDGETS = 40;
    /** Fewest rows a box may be set to show. */
    public static final int MIN_ROWS = 1;
    /** Most rows a box may be set to show. */
    public static final int MAX_ROWS = 30;
    /** The rows setting of a box with no limit: it shows every row and never needs opening. */
    public static final int ROWS_NO_LIMIT = 0;
    /** Text sizes a box may use; the default size is stored as no setting. */
    public static final Set<String> TEXT_SIZES = Set.of("sm", "lg", "xl");

    static final Pattern WIDGET_ID = Pattern.compile("w[1-9][0-9]{0,5}");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");
    // Control characters and line or paragraph separators: each becomes a space.
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cc}\\p{Zl}\\p{Zp}]");
    // Invisible characters, removed: format characters (text-direction overrides that would show a
    // title back to front, zero-width spaces, a byte-order mark) but the zero-width joiner and
    // non-joiner some scripts and emoji need, and a half of a surrogate pair with no other half.
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}&&[^\\u200C\\u200D]]|\\p{Cs}");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    // Strict reading: a name given twice ({"version":2,"version":3}) or text after the object is
    // refused rather than read one of two ways. Layouts this class writes never have either.
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();

    private final ChartSpaceBlockResolver blocks;
    private final Map<String, ChartSpaceWidgetType> widgetTypes;

    /**
     * @param blocks      the registered blocks
     * @param widgetTypes the registered widget types, none until a widget type is built
     */
    @Autowired
    public ChartSpaceLayoutValidator(ChartSpaceBlockResolver blocks, ObjectProvider<ChartSpaceWidgetType> widgetTypes) {
        this(blocks, widgetTypes.orderedStream().toList());
    }

    /**
     * @param blocks      the registered blocks
     * @param widgetTypes the registered widget types
     * @throws IllegalStateException when a type id is invalid or used twice
     */
    public ChartSpaceLayoutValidator(ChartSpaceBlockResolver blocks, List<ChartSpaceWidgetType> widgetTypes) {
        this.blocks = blocks;
        Map<String, ChartSpaceWidgetType> byId = new LinkedHashMap<>();
        for (ChartSpaceWidgetType type : widgetTypes) {
            String id = type.typeId();
            if (id == null || !ChartSpaceBlockResolver.BLOCK_ID.matcher(id).matches()) {
                throw new IllegalStateException("Invalid ChartSpace widget type id from " + type.getClass().getName());
            }
            if (byId.putIfAbsent(id, type) != null) {
                throw new IllegalStateException("Duplicate ChartSpace widget type id: " + id);
            }
        }
        this.widgetTypes = Collections.unmodifiableMap(byId);
    }

    /** The same immutable registry drives validation, resolution and the editor's choices. */
    Map<String, ChartSpaceWidgetType> registeredWidgets() {
        return widgetTypes;
    }

    /**
     * @param typeId a widget type id
     * @return the registered type, or empty
     */
    public Optional<ChartSpaceWidgetType> widgetType(String typeId) {
        return typeId == null ? Optional.empty() : Optional.ofNullable(widgetTypes.get(typeId));
    }

    /**
     * @param json a layout document as submitted or stored; may be {@code null}
     * @return the valid layout, or empty when the document is refused outright
     */
    public Optional<ChartSpaceLayout> parse(String json) {
        return document(json).map(this::clean);
    }

    private static Optional<JsonNode> document(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) {
            return Optional.empty();
        }
        JsonNode root;
        try {
            root = JSON.readTree(json);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (root == null || !root.isObject()) {
            return Optional.empty();
        }
        JsonNode version = root.get("version");
        if (version == null || !version.isInt() || version.intValue() != ChartSpaceLayout.CURRENT_VERSION) {
            return Optional.empty();
        }
        return Optional.of(root);
    }

    /** A stored layout can still display its working boxes when a widget is unavailable. */
    record Inspection(Optional<ChartSpaceLayout> layout, boolean unavailable) { }

    Inspection inspect(String json) {
        return document(json).map(root -> {
            ChartSpaceLayout layout = clean(root);
            return new Inspection(Optional.of(layout), losesWidgets(root, layout));
        }).orElseGet(() -> new Inspection(Optional.empty(), true));
    }

    // Never serialize unknown settings back to the page or silently overwrite their stored copy.
    private static boolean losesWidgets(JsonNode root, ChartSpaceLayout layout) {
        JsonNode widgets = root.get("widgets");
        if (widgets == null) {
            return false;
        }
        if (!widgets.isObject() || widgets.size() != layout.widgets().size()) {
            return true;
        }
        for (var entry : layout.widgets().entrySet()) {
            JsonNode settings = widgets.get(entry.getKey()).get("settings");
            if (settings != null && !settings.equals(JSON.valueToTree(entry.getValue().settings()))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks a layout built in code (a preset) against the blocks this server has.
     *
     * @param layout a layout
     * @return the same layout without unknown boxes, and with every registered box placed
     */
    public ChartSpaceLayout normalise(ChartSpaceLayout layout) {
        return clean(JSON.valueToTree(layout));
    }

    /**
     * @param layout a valid layout
     * @return its JSON, as stored and as sent to the page
     */
    public static String toJson(ChartSpaceLayout layout) {
        try {
            return JSON.writeValueAsString(layout);
        } catch (JsonProcessingException e) {
            // Records of strings, numbers and maps always serialize; this would be a programming error.
            throw new IllegalStateException("ChartSpace layout could not be written as JSON", e);
        }
    }

    private ChartSpaceLayout clean(JsonNode root) {
        String preset = ChartSpacePreset.fromId(text(root.get("preset"))).orElse(ChartSpacePreset.DEFAULT).id();
        Map<String, ChartSpaceWidget> widgets = widgets(root.get("widgets"));

        Set<String> known = new LinkedHashSet<>(blocks.blockIds());
        known.addAll(widgets.keySet());
        Set<String> placed = new HashSet<>();
        List<String> top = ids(root.get("top"), known, placed);
        List<String> left = ids(root.get("left"), known, placed);
        List<String> right = ids(root.get("right"), known, placed);
        if (top.size() > TOP_MAX) {
            List<String> overflow = new ArrayList<>(top.subList(TOP_MAX, top.size()));
            overflow.addAll(right);
            right = overflow;
            top = new ArrayList<>(top.subList(0, TOP_MAX));
        }

        Map<String, ChartSpaceBoxSettings> boxes = new LinkedHashMap<>();
        JsonNode submittedBoxes = root.get("boxes");
        for (List<String> region : List.of(top, left, right)) {
            for (String id : region) {
                ChartSpaceBoxSettings settings = box(submittedBoxes == null ? null : submittedBoxes.get(id));
                if (!settings.isDefault()) {
                    boxes.put(id, settings);
                }
            }
        }
        // A registered box the layout does not place (a block added in a later release, or a
        // widget left out of every region) waits in "More boxes" instead of being lost.
        for (String id : known) {
            if (!placed.contains(id)) {
                right.add(id);
                boxes.put(id, ChartSpaceBoxSettings.of(ChartSpaceBoxMode.TUCK));
            }
        }
        return new ChartSpaceLayout(ChartSpaceLayout.CURRENT_VERSION, preset, top, left, right, boxes, widgets,
                sizes(root.get("sizes")), header(root.get("header")));
    }

    /**
     * Like {@link #parse}, for a layout a provider is saving: one whose header leaves out a
     * {@link ChartSpaceHeaderItem#REQUIRED required} item is refused: without "Edit layout" they
     * could not get back into the editor, and without the patient's name and date of birth whose
     * chart is open is easy to mistake. A layout without a header (an older page) has the default
     * one, which holds them.
     *
     * @param json the submitted document
     * @return the valid layout, or empty when it is refused
     */
    public Optional<ChartSpaceLayout> parseSubmitted(String json) {
        Optional<JsonNode> document = document(json);
        if (document.isEmpty()) {
            return Optional.empty();
        }
        JsonNode root = document.get();
        JsonNode header = root.get("header");
        // "header": null is no header, as parse reads it: the default one, which holds them.
        if (header != null && !header.isNull() && !containsRequired(header)) {
            return Optional.empty();
        }
        ChartSpaceLayout layout = clean(root);
        if (losesWidgets(root, layout)) {
            return Optional.empty();
        }
        // What is stored is the canonical form, which can be longer than what was sent (every
        // registered box is placed) and, in UTF-8, take more bytes than characters. A layout that
        // could not be read back, or would not fit its column, is refused now rather than saved
        // and then silently ignored on every read.
        String stored = toJson(layout);
        if (stored.length() > MAX_JSON_LENGTH || stored.getBytes(StandardCharsets.UTF_8).length > MAX_STORED_BYTES) {
            return Optional.empty();
        }
        return Optional.of(layout);
    }

    /** Whether a submitted header holds every {@link ChartSpaceHeaderItem#REQUIRED} item. */
    private static boolean containsRequired(JsonNode header) {
        if (!header.isArray()) {
            return false;
        }
        Set<String> found = new HashSet<>();
        for (JsonNode row : header) {
            if (row.isArray()) {
                for (JsonNode item : row) {
                    if (item.isTextual()) {
                        found.add(item.textValue());
                    }
                }
            }
        }
        return ChartSpaceHeaderItem.REQUIRED.stream().allMatch(item -> found.contains(item.id()));
    }

    /**
     * The patient bar's rows: at most {@link ChartSpaceHeaderItem#MAX_ROWS}, of known item ids, each
     * item once (the spacer once per row), empty rows dropped. No header, or one with nothing valid
     * in it, is the default. The {@link ChartSpaceHeaderItem#REQUIRED} items are always kept: where
     * missing, the patient's name is put back at the start of the first row, the date of birth after
     * the name (and the age, when it follows the name), and "Edit layout" at the end of the first row.
     */
    static List<List<String>> header(JsonNode node) {
        if (node == null || !node.isArray()) {
            return ChartSpaceHeaderItem.DEFAULT_ROWS;
        }
        Set<String> placed = new HashSet<>();
        List<List<String>> rows = new ArrayList<>();
        for (JsonNode rowNode : node) {
            if (rows.size() >= ChartSpaceHeaderItem.MAX_ROWS) {
                break;
            }
            if (!rowNode.isArray()) {
                continue;
            }
            List<String> row = new ArrayList<>();
            boolean spacer = false;
            for (JsonNode itemNode : rowNode) {
                Optional<ChartSpaceHeaderItem> item = ChartSpaceHeaderItem.fromId(text(itemNode));
                if (item.isEmpty()) {
                    continue;
                }
                if (item.get() == ChartSpaceHeaderItem.SPACER ? !spacer : placed.add(item.get().id())) {
                    spacer |= item.get() == ChartSpaceHeaderItem.SPACER;
                    row.add(item.get().id());
                }
            }
            // A row of nothing, or of a spacer alone, shows nothing.
            if (row.stream().anyMatch(id -> !ChartSpaceHeaderItem.SPACER.id().equals(id))) {
                rows.add(row);
            }
        }
        if (rows.isEmpty()) {
            return ChartSpaceHeaderItem.DEFAULT_ROWS;
        }
        putBackRequired(rows, placed);
        return rows;
    }

    /** Puts back each required item a stored header is missing (an older layout, or one edited by hand). */
    private static void putBackRequired(List<List<String>> rows, Set<String> placed) {
        String name = ChartSpaceHeaderItem.NAME.id();
        if (!placed.contains(name)) {
            rows.get(0).add(0, name);
        }
        if (!placed.contains(ChartSpaceHeaderItem.DATE_OF_BIRTH.id())) {
            for (List<String> row : rows) {
                int at = row.indexOf(name);
                if (at >= 0) {
                    int after = at + 1 < row.size() && ChartSpaceHeaderItem.AGE.id().equals(row.get(at + 1)) ? at + 2 : at + 1;
                    row.add(after, ChartSpaceHeaderItem.DATE_OF_BIRTH.id());
                    break;
                }
            }
        }
        if (!placed.contains(ChartSpaceHeaderItem.EDIT_LAYOUT.id())) {
            rows.get(0).add(ChartSpaceHeaderItem.EDIT_LAYOUT.id());
        }
    }

    /**
     * The page's sizes: a value out of range is the preset's own, and a right column that would leave
     * the notes less than {@link ChartSpacePageSizes#MIN_MAIN} percent is narrowed to leave it that.
     * A side column is switched off only by {@code false}; anything else leaves it on.
     */
    static ChartSpacePageSizes sizes(JsonNode node) {
        if (node == null || !node.isObject()) {
            return ChartSpacePageSizes.DEFAULT;
        }
        Integer left = whole(node.get("left"), ChartSpacePageSizes.MIN_WIDTH, ChartSpacePageSizes.MAX_WIDTH);
        Integer right = whole(node.get("right"), ChartSpacePageSizes.MIN_WIDTH, ChartSpacePageSizes.MAX_WIDTH);
        if (left != null && right != null && left + right > 100 - ChartSpacePageSizes.MIN_MAIN) {
            // MAX_WIDTH leaves this at least MIN_WIDTH: 100 - 30 - 40 = 30.
            right = 100 - ChartSpacePageSizes.MIN_MAIN - left;
        }
        return new ChartSpacePageSizes(left, right,
                whole(node.get("topRows"), ChartSpacePageSizes.MIN_TOP_ROWS, ChartSpacePageSizes.MAX_TOP_ROWS),
                whole(node.get("topColumns"), 1, ChartSpacePageSizes.MAX_TOP_COLUMNS),
                off(node.get("leftColumn")), off(node.get("rightColumn")));
    }

    /** {@code false} for a column switched off, else {@code null} (on, the default, is not stored). */
    private static Boolean off(JsonNode node) {
        return node != null && node.isBoolean() && !node.booleanValue() ? Boolean.FALSE : null;
    }

    private static Integer whole(JsonNode node, int min, int max) {
        return node != null && node.isIntegralNumber() && node.canConvertToInt()
                && node.intValue() >= min && node.intValue() <= max ? node.intValue() : null;
    }

    private static List<String> ids(JsonNode region, Set<String> known, Set<String> placed) {
        List<String> ids = new ArrayList<>();
        if (region == null || !region.isArray()) {
            return ids;
        }
        for (JsonNode item : region) {
            String id = item.isTextual() ? item.textValue() : null;
            if (id != null && known.contains(id) && placed.add(id)) {
                ids.add(id);
            }
        }
        return ids;
    }

    private static ChartSpaceBoxSettings box(JsonNode node) {
        if (node == null || !node.isObject()) {
            return ChartSpaceBoxSettings.DEFAULT;
        }
        ChartSpaceBoxMode mode = ChartSpaceBoxMode.fromId(text(node.get("mode"))).orElse(ChartSpaceBoxMode.AUTO);
        JsonNode rowsNode = node.get("rows");
        Integer rows = rowsNode != null && rowsNode.isIntegralNumber() && rowsNode.canConvertToInt()
                && (rowsNode.intValue() == ROWS_NO_LIMIT
                    || rowsNode.intValue() >= MIN_ROWS && rowsNode.intValue() <= MAX_ROWS) ? rowsNode.intValue() : null;
        String color = text(node.get("color"));
        color = color != null && COLOR.matcher(color).matches() ? color.toLowerCase(Locale.ROOT) : null;
        String text = text(node.get("text"));
        // Set.of rejects a null lookup, so test for it first.
        text = text != null && TEXT_SIZES.contains(text) ? text : null;
        JsonNode boldNode = node.get("bold");
        Boolean bold = boldNode != null && boldNode.isBoolean() && boldNode.booleanValue() ? Boolean.TRUE : null;
        return new ChartSpaceBoxSettings(mode, rows, color, text, bold);
    }

    private Map<String, ChartSpaceWidget> widgets(JsonNode node) {
        Map<String, ChartSpaceWidget> widgets = new LinkedHashMap<>();
        if (node == null || !node.isObject()) {
            return widgets;
        }
        Set<String> singles = new HashSet<>();
        for (Map.Entry<String, JsonNode> entry : node.properties()) {
            if (widgets.size() >= MAX_WIDGETS) {
                break;
            }
            String id = entry.getKey();
            JsonNode value = entry.getValue();
            // A widget id never shadows a block id, whatever blocks a later release adds.
            if (!WIDGET_ID.matcher(id).matches() || blocks.blockIds().contains(id) || !value.isObject()) {
                continue;
            }
            ChartSpaceWidgetType type = widgetTypes.get(text(value.get("type")));
            if (type == null || (type.onePerLayout() && singles.contains(type.typeId()))) {
                continue;
            }
            widget(type, value).ifPresent(widget -> {
                widgets.put(id, widget);
                if (type.onePerLayout()) {
                    singles.add(type.typeId());
                }
            });
        }
        return widgets;
    }

    /**
     * Checks one widget definition again, as a layout's widget is checked, for a definition this
     * server issued earlier ({@link ChartSpaceIssuedWidgets}): its type must still be registered and
     * its settings still acceptable.
     *
     * @param json a widget as {@code {"type": ..., "title": ..., "settings": ...}}; may be {@code null}
     * @return the widget as a layout would hold it, or empty when it is no longer valid
     */
    Optional<ChartSpaceWidget> widget(String json) {
        if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH) {
            return Optional.empty();
        }
        JsonNode value;
        try {
            value = JSON.readTree(json);
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
        if (!(value instanceof ObjectNode definition)) {
            return Optional.empty();
        }
        ChartSpaceWidgetType type = widgetTypes.get(text(definition.get("type")));
        return type == null ? Optional.empty() : widget(type, definition);
    }

    private static Optional<ChartSpaceWidget> widget(ChartSpaceWidgetType type, JsonNode value) {
        Optional<Map<String, Object>> settings = type.cleanSettings(value.get("settings"));
        if (settings.isEmpty()) {
            return Optional.empty();
        }
        String title = title(value.get("title"));
        // A title that is the type's former default (a renamed type) takes its new default.
        boolean byDefault = title.isEmpty() || type.formerDefaultTitles().contains(title);
        return Optional.of(new ChartSpaceWidget(type.typeId(),
                byDefault ? type.defaultTitle(settings.get()) : title, settings.get()));
    }

    /**
     * Plain text only: control characters and line separators made spaces, invisible characters
     * removed, white space collapsed, at most MAX_TITLE_LENGTH characters.
     */
    static String title(JsonNode node) {
        String raw = text(node);
        if (raw == null) {
            return "";
        }
        String visible = INVISIBLE.matcher(CONTROL.matcher(raw).replaceAll(" ")).replaceAll("");
        String title = SPACES.matcher(visible).replaceAll(" ").trim();
        if (title.codePointCount(0, title.length()) > MAX_TITLE_LENGTH) {
            title = title.substring(0, title.offsetByCodePoints(0, MAX_TITLE_LENGTH)).trim();
        }
        return title;
    }

    private static String text(JsonNode node) {
        return node != null && node.isTextual() ? node.textValue() : null;
    }
}
