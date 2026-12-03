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
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Read-only JSON endpoint shared by every ChartSpace block
 * ({@code encounter/chartspace/block?id=<blockId>&demographicNo=<n>}).
 *
 * <p>Response shape: the block's {@link ChartSpaceBlockData} record, for example
 * {@code {"status":"OK"|"EMPTY"|"NO_ACCESS","items":[...]}} for {@link AllergyBlockDto}. The shared
 * {@link ChartSpaceRequestValidator} runs first (405, session, 400, {@code _eChart} read for the
 * patient); an unknown or missing {@code id} is then a 404. The block's own privilege and its data
 * belong to its {@link ChartSpaceBlockLoader}.</p>
 *
 * <p>GET/HEAD only: the endpoint is a pure read, so it is not a mutator and needs no CSRF token. The
 * body carries PHI, hence {@code Cache-Control: no-store}. Failures before the body is written use
 * {@code sendError} or a {@link SecurityException}; this action always ends with {@code NONE} so
 * Struts never appends an HTML result to the JSON.</p>
 *
 * @since 2026-10-09 (as the Allergies endpoint; shared by every block since 2026-11-30)
 */
@Component(ChartSpaceBlock2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceBlock2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceBlock2Action";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ChartSpaceRequestValidator validator;
    private final transient ChartSpaceBlockResolver blocks;
    private final transient ChartSpaceWidgetResolver widgets;
    private final transient ChartSpaceRoleChecks roles;

    public ChartSpaceBlock2Action() {
        this(SpringUtils.getBean(ChartSpaceRequestValidator.class),
                SpringUtils.getBean(ChartSpaceBlockResolver.class), SpringUtils.getBean(ChartSpaceWidgetResolver.class));
    }

    @Autowired
    public ChartSpaceBlock2Action(ChartSpaceRequestValidator validator, ChartSpaceBlockResolver blocks,
                                  ChartSpaceWidgetResolver widgets) {
        this(validator, blocks, widgets, ChartSpaceRoleChecks.legacy());
    }

    /** Test seam: {@code roles} replaces the legacy role checks of the navbar gate. */
    ChartSpaceBlock2Action(ChartSpaceRequestValidator validator, ChartSpaceBlockResolver blocks,
                           ChartSpaceWidgetResolver widgets, ChartSpaceRoleChecks roles) {
        this.validator = validator;
        this.blocks = blocks;
        this.widgets = widgets;
        this.roles = roles;
    }

    /**
     * The role names the legacy eChart passes to its role-based checks
     * ({@code EctDisplayAction.getRoleNames}): the session's {@code userrole}, a comma, then
     * {@code user}. Both are set at sign-in from the authenticated account.
     */
    static String roleNames(HttpServletRequest request) {
        jakarta.servlet.http.HttpSession session = request.getSession(false);
        if (session == null) {
            return "";
        }
        return session.getAttribute("userrole") + "," + session.getAttribute("user");
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validate(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }

        Optional<ChartSpaceBlockLoader> loader = blocks.find(request.getParameter("id"));
        if (loader.isEmpty()) {
            // A widget of the provider's own layout (w1, w2...): its settings come from that layout.
            Optional<ChartSpaceWidgetResolver.Found> widget = widgets.find(
                    validated.get().loggedInInfo().getLoggedInProviderNo(), request.getParameter("id"));
            if (widget.isPresent()) {
                String program = widget.get().type().needsProgram()
                        ? ChartProgramContext.resolveForPrint(request, validated.get().loggedInInfo()) : null;
                return write(response, widget.get().type().load(new ChartSpaceBlockContext(validated.get().loggedInInfo(),
                        validated.get().demographicNo(), roleNames(request), program), widget.get().widget().settings()));
            }
            // The requested id is not echoed: it is caller-controlled text.
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        // The legacy page's gate on every navbar box (LegacyNavbarCommands): a role denied the box's
        // object sees "no access", whatever the box's own privileges, and nothing is read.
        Optional<String> gate = LegacyNavbarCommands.gateObject(loader.get().blockId());
        if (gate.isPresent() && !roles.hasReadAccess(gate.get(), roleNames(request))) {
            return write(response, new RowBlockDto(BlockStatus.NO_ACCESS, List.of()));
        }

        // The chart's program, as the legacy chart window would use it: the program captured for this
        // patient in this session, else the provider's default available program. Read only; this
        // never issues a chart context or widens what the program filter lets through.
        String programId = loader.get().needsProgram()
                ? ChartProgramContext.resolveForPrint(request, validated.get().loggedInInfo()) : null;
        ChartSpaceBlockData data = loader.get().load(new ChartSpaceBlockContext(validated.get().loggedInInfo(),
                validated.get().demographicNo(), roleNames(request), programId));
        return write(response, data);
    }

    private String write(HttpServletResponse response, ChartSpaceBlockData data) throws IOException {
        // Serialize before touching the response so a failure still yields a clean error, not half a body.
        byte[] body = JSON.writeValueAsBytes(data);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body);
        return NONE;
    }
}
