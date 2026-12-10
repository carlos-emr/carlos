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
import io.github.carlos_emr.carlos.casemgmt.web.CaseManagementView2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Optional;
import java.util.function.BiFunction;

/**
 * {@code POST encounter/chartspace/noteSearch}: the patient's encounter notes that contain the
 * chart search's words (#4349), as JSON {@code {total, hits: [{anchor, date, provider, snippet}]}}.
 *
 * <p>A read sent as a POST so the words, which can be clinical text, stay out of the URL and the
 * access logs; CSRFGuard checks its token. It makes the legacy note list's checks: ChartSpace's
 * patient checks ({@link ChartSpaceRequestValidator}: {@code _eChart}, {@code _demographic}, record
 * access, and the program domain whatever {@code program_domain.show_echart} says) and
 * {@code _casemgmt.notes r}, as {@code CaseManagementView2Action.viewNotesOpt} does, and filters the notes by the same live active roles and provider number. The
 * words are never logged or echoed. {@code fresh=1} (sent by the page when a
 * new search starts) reloads the notes rather than using the ones kept from the last search.</p>
 *
 * @since 2026-12-04
 */
@Component(ChartSpaceNoteSearch2Action.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceNoteSearch2Action extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceNoteSearch2Action";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient ChartSpaceRequestValidator validator;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceNoteSearchLoader loader;
    private final transient BiFunction<HttpServletRequest, LoggedInInfo, String> programs;

    public ChartSpaceNoteSearch2Action() {
        this(SpringUtils.getBean(ChartSpaceRequestValidator.class), SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(ChartSpaceNoteSearchLoader.class));
    }

    @Autowired
    public ChartSpaceNoteSearch2Action(ChartSpaceRequestValidator validator, SecurityInfoManager securityInfoManager,
                                       ChartSpaceNoteSearchLoader loader) {
        this(validator, securityInfoManager, loader, ChartProgramContext::resolveForPrint);
    }

    /** Test seam: {@code programs} replaces the chart program lookup, which reads the database. */
    ChartSpaceNoteSearch2Action(ChartSpaceRequestValidator validator, SecurityInfoManager securityInfoManager,
                                ChartSpaceNoteSearchLoader loader,
                                BiFunction<HttpServletRequest, LoggedInInfo, String> programs) {
        this.validator = validator;
        this.securityInfoManager = securityInfoManager;
        this.loader = loader;
        this.programs = programs;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        Optional<ChartSpaceRequestValidator.Validated> validated = validator.validatePostedRead(request, response);
        if (validated.isEmpty()) {
            return NONE;
        }
        // The notes are refused outside the program domain even where program_domain.show_echart
        // lets the chart open, as the legacy note list refuses them.
        validator.requireNotesInProgramDomain(validated.get());
        String patient = String.valueOf(validated.get().demographicNo());
        PatientRecordAccess.require(securityInfoManager, validated.get().loggedInInfo(), patient,
                "_casemgmt.notes", "r");

        // As the legacy note list: a session without sign-in roles has expired, and the notes are
        // filtered by the login's live active roles and provider number, not the names the session
        // stored at sign-in (#6958).
        HttpSession session = request.getSession(false);
        String user = validated.get().loggedInInfo().getLoggedInProviderNo();
        if (session == null || session.getAttribute("userrole") == null || user == null || user.isBlank()) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
            return NONE;
        }
        String role = CaseManagementView2Action.resolveLiveRoleCsv(securityInfoManager, validated.get().loggedInInfo());

        Optional<String> query = ChartSpaceNoteSearchLoader.normalize(request.getParameter("q"));
        if (query.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        // The chart's program, read as the block endpoint reads it; never issued or widened here.
        String programId = programs.apply(request, validated.get().loggedInInfo());
        if ("1".equals(request.getParameter("fresh"))) {
            loader.forget(validated.get().demographicNo());
        }
        ChartSpaceNoteSearchLoader.Result result = loader.search(validated.get().loggedInInfo(),
                validated.get().demographicNo(), role, user, programId, query.get());
        return write(response, result);
    }

    private String write(HttpServletResponse response, ChartSpaceNoteSearchLoader.Result result) throws IOException {
        // Serialize before touching the response so a failure still yields a clean error, not half a body.
        byte[] body = JSON.writeValueAsBytes(result);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json body serialized by Jackson
        return NONE;
    }
}
