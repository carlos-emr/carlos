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
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * Read-only JSON endpoint shared by every ChartSpace block
 * ({@code encounter/chartspace/block?id=<blockId>&demographicNo=<n>}).
 *
 * <p>Response shape: the block's {@link ChartSpaceBlockData} record, for example
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}} for {@link AllergyBlockDto}. The shared
 * {@link ChartSpaceRequestValidator} runs first (405, session, 400, {@code _eChart} read for the
 * patient); a missing {@code id}, or one that is neither a block nor a widget id, is then a 404. The block's own privilege and its data
 * belong to its {@link ChartSpaceBlockLoader}.</p>
 *
 * <p>{@code ids=a,b,c} asks for several boxes at once ({@link #writeBatch}), each answered as it
 * would be alone; the page's first load uses it.</p>
 *
 * <p>A widget box ({@code w1}, {@code w2}...) also sends {@code keys=w1:<key>,w2:<key>}: the
 * {@link ChartSpaceWidgetKey} the page was given with the definition it built the box from. The box
 * is answered from that definition ({@link ChartSpaceWidgetResolver}), never from whatever widget
 * now has its id, and the answer carries the type and settings it was read for ({@code "widget"}),
 * which the page checks against the box. A widget box whose key names no definition this session or
 * the provider's saved layout has is answered {@link BlockStatus#CHANGED}, and nothing is read.</p>
 *
 * <p>GET/HEAD only: the endpoint is a pure read, so it is not a mutator and needs no CSRF token. The
 * body carries PHI, hence {@code Cache-Control: no-store}. Failures before the body is written use
 * {@code sendError} or a {@link SecurityException}; this action always ends with {@code NONE} so
 * Struts never appends an HTML result to the JSON.</p>
 *
 * @since 2026-10-09 (as the Allergies endpoint; shared by every block since 2026-11-30)
 */
@Component(ChartSpaceBlockAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceBlockAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceBlockAction";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final org.apache.logging.log4j.Logger LOGGER = io.github.carlos_emr.carlos.utility.MiscUtils.getLogger();
    /** The most boxes one request may ask for: every box a layout can place, with room to spare. */
    static final int MAX_BATCH = 64;

    private final transient ChartSpaceRequestValidator validator;
    private final transient ChartSpaceBlockResolver blocks;
    private final transient ChartSpaceWidgetResolver widgets;
    private final transient ChartSpaceRoleChecks roles;
    private final transient ChartSpaceAddActions additions;
    // The widgets this request's boxes were built from, looked up once for it (the action is prototype-scoped).
    private transient BiFunction<String, String, Optional<ChartSpaceWidgetResolver.Found>> widgetFinder;
    // The request's keys parameter: widget id -> the key of the definition its box was built from.
    private transient Map<String, String> widgetKeys;

    @Autowired
    public ChartSpaceBlockAction(ChartSpaceRequestValidator validator, ChartSpaceBlockResolver blocks,
                                  ChartSpaceWidgetResolver widgets, SecurityInfoManager securityInfoManager,
                                  ChartSpaceAddActions additions) {
        this(validator, blocks, widgets, ChartSpaceRoleChecks.legacy(securityInfoManager), additions);
    }

    /** Test seam: {@code roles} replaces the legacy role checks of the navbar gate. */
    ChartSpaceBlockAction(ChartSpaceRequestValidator validator, ChartSpaceBlockResolver blocks,
                           ChartSpaceWidgetResolver widgets, ChartSpaceRoleChecks roles, ChartSpaceAddActions additions) {
        this.validator = validator;
        this.blocks = blocks;
        this.widgets = widgets;
        this.roles = roles;
        this.additions = additions;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validate(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }

        if (request.getParameter("ids") != null) {
            return writeBatch(request, response, validated.get());
        }
        Optional<BlockDto> data = load(request, validated.get(), request.getParameter("id"));
        if (data.isEmpty()) {
            // The requested id is not echoed: it is caller-controlled text.
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }
        return write(response, data.get());
    }

    /**
     * Several boxes in one answer ({@code ids=a,b,c}, at most {@link #MAX_BATCH}): the page asks for
     * its boxes in a few requests rather than one each, so they do not queue for the browser's few
     * connections, and the patient checks above run once. Each box still has its own gate, privileges
     * and data, exactly as when asked for alone. The answer is {@code {"blocks": {id: data}}}; an
     * id that is neither a block nor a widget id is left out, and a box whose load fails is {@code {"status":"ERROR"}} without
     * failing the others. The ids are not echoed for anything not found.
     */
    private String writeBatch(HttpServletRequest request, HttpServletResponse response,
                              ChartSpaceRequestValidator.Validated validated) throws IOException {
        java.util.Set<String> ids = new java.util.LinkedHashSet<>(java.util.Arrays.asList(request.getParameter("ids").split(",", -1)));
        ids.remove("");
        if (ids.isEmpty() || ids.size() > MAX_BATCH) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Map<String, BlockDto> answer = new java.util.LinkedHashMap<>();
        for (String id : ids) {
            try {
                load(request, validated, id).ifPresent(data -> answer.put(id, data));
            } catch (RuntimeException failure) {
                // As a failed single request: this box shows its error state. Logged by box id only.
                LOGGER.warn("ChartSpace box {} could not be loaded in a batch: {}", LogSafe.sanitize(id),
                        failure.getClass().getSimpleName());
                answer.put(id, new BlockDto(null, new FailureDto(BlockStatus.ERROR)));
            }
        }
        return write(response, new BatchDto(answer));
    }

    /**
     * One box's data, as the single request answers it: a block, else the widget its box was built
     * from; empty for an id that is neither a block nor a widget id.
     */
    private Optional<BlockDto> load(HttpServletRequest request, ChartSpaceRequestValidator.Validated validated,
                                  String id) {
        Optional<ChartSpaceBlockLoader> loader = blocks.find(id);
        if (loader.isEmpty()) {
            if (!ChartSpaceWidgetResolver.isWidgetId(id)) {
                return Optional.empty();
            }
            // A widget box (w1, w2...): read by the key of the definition it was built from, looked
            // up once however many widgets the request asks for. Its settings never come from the request.
            if (widgetFinder == null) {
                widgetFinder = widgets.finder(validated.loggedInInfo().getLoggedInProviderNo(),
                        ChartSpaceIssuedWidgets.of(request.getSession(false)).orElse(null));
                widgetKeys = widgetKeys(request.getParameter("keys"));
            }
            Optional<ChartSpaceWidgetResolver.Found> widget = widgetFinder.apply(id, widgetKeys.get(id));
            if (widget.isEmpty()) {
                // The widget the box shows is not one this session has: the id may name another
                // widget now, so nothing is read, and the page offers a reload.
                return Optional.of(new BlockDto(null, new RowBlockDto(BlockStatus.CHANGED, List.of())));
            }
            // The legacy gate of the box whose records the widget shows: a role denied that box
            // reads nothing through a widget either.
            Optional<String> widgetGate = widget.get().type().recordBlockId().flatMap(LegacyNavbarCommands::gateObject);
            if (widgetGate.isPresent() && !roles.canReadNavbarModule(validated.loggedInInfo(), widgetGate.get(),
                    validated.demographicNo())) {
                return Optional.of(new BlockDto(null, new RowBlockDto(BlockStatus.NO_ACCESS, List.of())));
            }
            String program = widget.get().type().needsProgram()
                    ? ChartProgramContext.resolveForPrint(request, validated.loggedInInfo()) : null;
            // The answer names the type and settings this read used, and the page checks them against
            // the box before it shows anything: a second guard behind the key.
            ChartSpaceWidget read = widget.get().widget();
            int visit = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("appointmentNo"));
            return Optional.of(new BlockDto(new ReadWidgetDto(read.type(), read.settings()),
                    widget.get().type().load(new ChartSpaceBlockContext(validated.loggedInInfo(),
                            validated.demographicNo(), program, visit > 0 ? visit : null), read.settings())));
        }

        // The legacy page's gate on every navbar box (LegacyNavbarCommands): a role denied the box's
        // object sees "no access", whatever the box's own privileges, and nothing is read.
        Optional<String> gate = LegacyNavbarCommands.gateObject(loader.get().blockId());
        if (gate.isPresent() && !roles.canReadNavbarModule(validated.loggedInInfo(), gate.get(),
                validated.demographicNo())) {
            return Optional.of(new BlockDto(null, new RowBlockDto(BlockStatus.NO_ACCESS, List.of())));
        }

        if (loader.get() instanceof CppNoteBlockLoader) {
            validator.requireNotesInProgramDomain(validated);
        }

        // The chart's program, as the legacy chart window would use it: the program captured for this
        // patient in this session, else the provider's default available program. Read only; this
        // never issues a chart context or widens what the program filter lets through.
        String programId = loader.get().needsProgram()
                ? ChartProgramContext.resolveForPrint(request, validated.loggedInInfo()) : null;
        int visit = org.apache.commons.lang3.math.NumberUtils.toInt(request.getParameter("appointmentNo"));
        ChartSpaceBlockContext context = new ChartSpaceBlockContext(validated.loggedInInfo(),
                validated.demographicNo(), programId, visit > 0 ? visit : null);
        ChartSpaceBlockData data = loader.get().load(context);
        if (data.status() == BlockStatus.OK || data.status() == BlockStatus.EMPTY) {
            try {
                return Optional.of(new BlockDto(null, data, additions.forBlock(loader.get(), context, data)));
            } catch (RuntimeException failure) {
                // A menu or permission lookup failure must not hide a readable clinical summary.
                LOGGER.warn("ChartSpace add action unavailable for {}: {}", LogSafe.sanitize(id),
                        failure.getClass().getSimpleName());
            }
        }
        return Optional.of(new BlockDto(null, data));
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

    private String write(HttpServletResponse response, Object data) throws IOException {
        // Serialize before touching the response so a failure still yields a clean error, not half a body.
        byte[] body = JSON.writeValueAsBytes(data);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json body serialized by Jackson
        return NONE;
    }
}
