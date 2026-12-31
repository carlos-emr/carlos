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

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Read-only JSON endpoint shared by every ChartSpace block
 * ({@code encounter/chartspace/block?id=<blockId>&demographicNo=<n>}).
 *
 * <p>Response shape: the block's {@link ChartSpaceBlockData} record, for example
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}} for {@link AllergyBlockDto}. The shared
 * {@link ChartSpaceRequestValidator} runs first (400, then {@code _eChart} read for the patient);
 * a missing {@code id}, or one that is neither a block nor a widget id, is then a 404. The block's own privilege and its data
 * belong to its {@link ChartSpaceBlockLoader}.</p>
 *
 * <p>{@code encounter/chartspace/blocks?ids=a,b,c} asks for several boxes at once, each answered as
 * it would be alone; the page's first load uses it.</p>
 *
 * <p>A widget box ({@code w1}, {@code w2}...) also sends {@code keys=w1:<key>,w2:<key>}: the
 * {@link ChartSpaceWidgetKey} the page was given with the definition it built the box from. The box
 * is answered from that definition ({@link ChartSpaceWidgetResolver}), never from whatever widget
 * now has its id, and the answer carries the type and settings it was read for ({@code "widget"}),
 * which the page checks against the box. A widget box whose key names no definition this session or
 * the provider's saved layout has is answered {@link BlockStatus#CHANGED}, and nothing is read.</p>
 *
 * @since 2026-10-09 (as the Allergies endpoint; shared by every block since 2026-11-30)
 */
@Controller
public class ChartSpaceBlockController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    /** The most boxes one request may ask for: every box a layout can place, with room to spare. */
    static final int MAX_BATCH = 64;

    private final ChartSpaceRequestValidator validator;
    private final ChartSpaceBlockResolver blocks;
    private final ChartSpaceWidgetResolver widgets;
    private final ChartSpaceRoleChecks roles;
    private final ChartSpaceAddActions additions;

    public ChartSpaceBlockController(ChartSpaceRequestValidator validator, ChartSpaceBlockResolver blocks,
            ChartSpaceWidgetResolver widgets, ChartSpaceRoleChecks roles, ChartSpaceAddActions additions) {
        this.validator = validator;
        this.blocks = blocks;
        this.widgets = widgets;
        this.roles = roles;
        this.additions = additions;
    }

    @GetMapping(path = "/encounter/chartspace/block", params = "!ids")
    @RequiresSignIn("checks _eChart and _demographic for the patient")
    public void block(@ModelAttribute ChartSpaceBoxForm form, @RequestParam(required = false) String id, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        BoxReader reader = new BoxReader(validator.validate(user, form.demographicNo()), form, request);
        // The requested id is not echoed: it is caller-controlled text.
        JsonResponseWriter.write(response,
                reader.read(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
    }

    /**
     * Several boxes in one answer ({@code ids=a,b,c}, at most {@link #MAX_BATCH}): the page asks for
     * its boxes in a few requests rather than one each, so they do not queue for the browser's few
     * connections, and the patient checks run once. Each box still has its own gate, privileges
     * and data, exactly as when asked for alone. The answer is {@code {"blocks": {id: data}}}; an
     * id that is neither a block nor a widget id is left out, and a box whose load fails is {@code {"status":"ERROR"}} without
     * failing the others. The ids are not echoed for anything not found.
     */
    @GetMapping("/encounter/chartspace/blocks")
    @RequiresSignIn("checks _eChart and _demographic for the patient")
    public void blocks(@ModelAttribute ChartSpaceBoxForm form, @RequestParam(defaultValue = "") String ids, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        BoxReader reader = new BoxReader(validator.validate(user, form.demographicNo()), form, request);
        Set<String> requested = new LinkedHashSet<>(Arrays.asList(ids.split(",", -1)));
        requested.remove("");
        if (requested.isEmpty() || requested.size() > MAX_BATCH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Map<String, BlockDto> answer = new LinkedHashMap<>();
        for (String id : requested) {
            try {
                reader.read(id).ifPresent(data -> answer.put(id, data));
            } catch (RuntimeException failure) {
                // As a failed single request: this box shows its error state.
                LOGGER.warn("ChartSpace box {} could not be loaded in a batch: {}", LogSafe.sanitize(id),
                        LogSafe.exceptionTrace(failure));
                answer.put(id, new BlockDto(null, new FailureDto(BlockStatus.ERROR)));
            }
        }
        JsonResponseWriter.write(response, new BatchDto(answer));
    }

    /**
     * Reads the boxes that one request asks for. The widgets that the page was given are looked up once for all of
     * them, and only when the request names one.
     */
    private final class BoxReader {
        private final ChartSpaceRequestValidator.Validated patient;
        private final HttpServletRequest request;
        private final Map<String, String> widgetKeys;
        private final Integer visit;
        private BiFunction<String, String, Optional<ChartSpaceWidgetResolver.Found>> widgetFinder;

        BoxReader(ChartSpaceRequestValidator.Validated patient, ChartSpaceBoxForm form, HttpServletRequest request) {
            this.patient = patient;
            this.request = request;
            this.widgetKeys = widgetKeys(form.keys());
            int appointment = NumberUtils.toInt(form.appointmentNo());
            this.visit = appointment > 0 ? appointment : null;
        }

        /**
         * One box's data: a block, else the widget its box was built from; empty for an id that is
         * neither a block nor a widget id.
         */
        Optional<BlockDto> read(String id) {
            Optional<ChartSpaceBlockLoader> loader = blocks.find(id);
            if (loader.isPresent()) {
                return Optional.of(block(id, loader.get()));
            }
            return ChartSpaceWidgetResolver.isWidgetId(id) ? Optional.of(widget(id)) : Optional.empty();
        }

        private BlockDto block(String id, ChartSpaceBlockLoader loader) {
            // The legacy page's gate on every navbar box (LegacyNavbarCommands): a role denied the box's
            // object sees "no access", whatever the box's own privileges, and nothing is read.
            if (isDeniedByNavbar(LegacyNavbarCommands.gateObject(loader.blockId()))) {
                return without(BlockStatus.NO_ACCESS);
            }
            if (loader instanceof CppNoteBlockLoader) {
                validator.requireNotesInProgramDomain(patient);
            }
            ChartSpaceBlockContext context = context(loader.needsProgram());
            ChartSpaceBlockData data = loader.load(context);
            if (data.status() == BlockStatus.OK || data.status() == BlockStatus.EMPTY) {
                try {
                    return new BlockDto(null, data, additions.forBlock(loader, context, data));
                } catch (RuntimeException failure) {
                    // A menu or permission lookup failure must not hide a readable clinical summary.
                    LOGGER.warn("ChartSpace add action unavailable for {}: {}", LogSafe.sanitize(id),
                            LogSafe.exceptionTrace(failure));
                }
            }
            return new BlockDto(null, data);
        }

        /**
         * A widget box (w1, w2...): read by the key of the definition it was built from. Its settings
         * never come from the request.
         */
        private BlockDto widget(String id) {
            if (widgetFinder == null) {
                widgetFinder = widgets.finder(patient.loggedInInfo().getLoggedInProviderNo(),
                        ChartSpaceIssuedWidgets.of(request.getSession(false)).orElse(null));
            }
            Optional<ChartSpaceWidgetResolver.Found> found = widgetFinder.apply(id, widgetKeys.get(id));
            if (found.isEmpty()) {
                // The widget the box shows is not one this session has: the id may name another
                // widget now, so nothing is read, and the page offers a reload.
                return without(BlockStatus.CHANGED);
            }
            ChartSpaceWidgetType type = found.get().type();
            // The legacy gate of the box whose records the widget shows: a role denied that box
            // reads nothing through a widget either.
            if (isDeniedByNavbar(type.recordBlockId().flatMap(LegacyNavbarCommands::gateObject))) {
                return without(BlockStatus.NO_ACCESS);
            }
            // The answer names the type and settings this read used, and the page checks them against
            // the box before it shows anything: a second guard behind the key.
            ChartSpaceWidget read = found.get().widget();
            return new BlockDto(new ReadWidgetDto(read.type(), read.settings()),
                    type.load(context(type.needsProgram()), read.settings()));
        }

        private boolean isDeniedByNavbar(Optional<String> gate) {
            return gate.isPresent()
                    && !roles.canReadNavbarModule(patient.loggedInInfo(), gate.get(), patient.demographicNo());
        }

        /**
         * With the chart's program, as the legacy chart window would use it: the program captured for this
         * patient in this session, else the provider's default available program. Read only; this
         * never issues a chart context or widens what the program filter lets through.
         */
        private ChartSpaceBlockContext context(boolean needsProgram) {
            return new ChartSpaceBlockContext(patient.loggedInInfo(), patient.demographicNo(),
                    needsProgram ? ChartProgramContext.resolveForPrint(request, patient.loggedInInfo()) : null, visit);
        }

        private static BlockDto without(BlockStatus status) {
            return new BlockDto(null, new RowBlockDto(status, List.of()));
        }
    }

    /**
     * The {@code keys} parameter, {@code w1:<key>,w2:<key>}: at most {@link #MAX_BATCH} entries are
     * read, and an entry that is not a widget id with a well-formed key is passed over.
     */
    static Map<String, String> widgetKeys(String parameter) {
        Map<String, String> keys = new HashMap<>();
        if (parameter == null) {
            return keys;
        }
        String[] entries = parameter.split(",", MAX_BATCH + 1);
        for (int at = 0; at < entries.length && at < MAX_BATCH; at++) {
            int colon = entries[at].indexOf(':');
            if (colon > 0) {
                String id = entries[at].substring(0, colon);
                String key = entries[at].substring(colon + 1);
                if (ChartSpaceWidgetResolver.isWidgetId(id) && ChartSpaceWidgetKey.isWellFormed(key)) {
                    keys.put(id, key);
                }
            }
        }
        return keys;
    }

    /**
     * A widget box's answer: its data, with the type and settings the read used, so the page can
     * check them against the widget the box shows before it shows anything (chartspace.js).
     *
     * @param widget the definition the data was read for: its type and settings, which its key covers
     * @param data   the data, written at the top level as for any other box
     * @param add    authorized actions for this patient, omitted for read-only boxes
     */
    private record BlockDto(@JsonInclude(JsonInclude.Include.NON_NULL) ReadWidgetDto widget,
                            @JsonUnwrapped ChartSpaceBlockData data,
                            @JsonInclude(JsonInclude.Include.NON_EMPTY) List<ChartSpaceAddActions.Choice> add) {
        BlockDto(ReadWidgetDto widget, ChartSpaceBlockData data) {
            this(widget, data, List.of());
        }
    }

    private record FailureDto(BlockStatus status) implements ChartSpaceBlockData { }

    private record BatchDto(Map<String, BlockDto> blocks) { }

    /**
     * What a widget read was for. The title is left out: it does not change what is read, and a
     * definition kept in the session carries its type's default title, not the box's own.
     *
     * @param type     the widget type
     * @param settings its settings
     */
    private record ReadWidgetDto(String type, Map<String, Object> settings) {
    }
}
