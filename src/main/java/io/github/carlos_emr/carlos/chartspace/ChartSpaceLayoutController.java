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

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Stores or resets a ChartSpace layout for the editor of the page (#4349).
 *
 * <p>{@code layoutSave}, {@code layoutPreset} and {@code layoutReset} change the layout of the signed-in provider, a
 * personal preference ({@code _pref w}). Its owner comes from the session, never from the request.
 * {@code layoutClinicSave} and {@code layoutClinicReset} change the clinic default ({@code _admin w}).
 * {@code layoutCheck} answers what a save of {@code layout}, or a switch to {@code preset}, would give, and stores
 * nothing: the template editor that was opened from a chart changes that chart with it until the provider saves.</p>
 *
 * <p>A write answers the layout that the provider now sees:
 * {@code {"layout": ..., "source": "PROVIDER", "customised": true, "version": ..., "clinicVersion": ...}}, with the
 * versions of the stored layouts of the provider and of the clinic, read together with it
 * ({@link ChartSpaceLayoutService.Resolved#versions}). It sends {@code basedOn}, the version of the layout that its page
 * showed; a provider's save also sends {@code clinicBasedOn}, which counts while the page showed the inherited clinic
 * layout. When another window has written since, or {@code basedOn} is missing, nothing is stored: the answer is 409 with
 * what is stored now and {@code "conflict": true}, so that no window undoes the change of another one without a word. The
 * check and the write are one atomic step in {@link ChartSpaceLayoutService}. A layout that the validator refuses is
 * a 400.</p>
 *
 * <p>No answer contains patient data, and no request is about a patient.</p>
 *
 * @since 2026-12-03
 */
@Controller
public class ChartSpaceLayoutController {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** MariaDB/MySQL {@code ER_DUP_ENTRY}: an insert refused by a unique key. */
    private static final int MYSQL_DUPLICATE_ENTRY = 1062;

    /** The SQL standard's unique-violation state, as H2 reports it. */
    private static final String SQLSTATE_UNIQUE_VIOLATION = "23505";

    private final ChartSpaceLayoutService layoutService;

    private record SavedLayout(ChartSpaceLayout layout, ChartSpaceLayoutService.Source source, boolean customised,
                               String version, String clinicVersion, boolean conflict) { }

    private record CheckedLayout(ChartSpaceLayout layout, boolean checked, Map<String, String> widgetKeys) { }

    public ChartSpaceLayoutController(ChartSpaceLayoutService layoutService) {
        this.layoutService = layoutService;
    }

    @PostMapping("/encounter/chartspace/layoutSave")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void save(@RequestParam(required = false) String layout, @RequestParam(required = false) String basedOn,
            @RequestParam(required = false) String clinicBasedOn, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        String providerNo = user.getLoggedInProviderNo();
        answer(response, providerNo, () -> layoutService.saveProviderLayout(providerNo, layout, basedOn, clinicBasedOn));
    }

    /** Switches the provider to a preset of CARLOS, which drops the layout that they have changed. */
    @PostMapping("/encounter/chartspace/layoutPreset")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void switchToPreset(@RequestParam(required = false) String preset,
            @RequestParam(required = false) String basedOn, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        ChartSpacePreset chosen = ChartSpacePreset.fromId(preset).orElseThrow(ChartSpaceLayoutController::refused);
        String providerNo = user.getLoggedInProviderNo();
        answer(response, providerNo, () -> layoutService.applyProviderPreset(providerNo, chosen, basedOn));
    }

    @PostMapping("/encounter/chartspace/layoutReset")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void reset(@RequestParam(required = false) String basedOn, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        String providerNo = user.getLoggedInProviderNo();
        answer(response, providerNo, () -> layoutService.resetProviderLayout(providerNo, basedOn));
    }

    @PostMapping("/encounter/chartspace/layoutClinicSave")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void saveForClinic(@RequestParam(required = false) String layout,
            @RequestParam(required = false) String basedOn, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        String providerNo = user.getLoggedInProviderNo();
        answer(response, providerNo, () -> layoutService.saveClinicLayout(layout, providerNo, basedOn));
    }

    @PostMapping("/encounter/chartspace/layoutClinicReset")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    public void resetForClinic(@RequestParam(required = false) String basedOn, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        String providerNo = user.getLoggedInProviderNo();
        answer(response, providerNo, () -> layoutService.resetClinicLayout(providerNo, basedOn));
    }

    /**
     * Answers the checked layout with {@code "checked": true} and the keys of its widgets ({@link ChartSpaceWidgetKey}
     * by widget id). {@link ChartSpaceIssuedWidgets} notes them for this session, so that the chart reads those widgets
     * as they were checked.
     */
    @PostMapping("/encounter/chartspace/layoutCheck")
    @RequiresPrivilege(value = "_pref", level = SecurityInfoManager.WRITE)
    public void check(@RequestParam(required = false) String layout, @RequestParam(required = false) String preset,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if ((layout == null) == (preset == null)) {
            throw refused();
        }
        Optional<ChartSpaceLayout> found = layout != null
                ? layoutService.checkLayout(layout) : ChartSpacePreset.fromId(preset).map(layoutService::presetLayout);
        ChartSpaceLayout checked = found.orElseThrow(ChartSpaceLayoutController::refused);
        JsonResponseWriter.write(response,
                new CheckedLayout(checked, true, ChartSpaceIssuedWidgets.issue(request.getSession(), checked)));
    }

    private void answer(HttpServletResponse response, String providerNo, Supplier<ChartSpaceLayoutService.Written> write)
            throws IOException {
        ChartSpaceLayoutService.Written written;
        try {
            written = write.get();
        } catch (DataIntegrityViolationException | PersistenceException e) {
            if (!isDuplicateKey(e)) {
                // Any other storage failure does not show that another window wrote: answering 409
                // would make the page drop its draft for the stored layout. A plain error keeps the
                // draft, so the provider can retry. The text of the failure could carry the layout.
                LOGGER.warn("ChartSpace layout write failed in storage: {}", LogSafe.exceptionTrace(e));
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR);
            }
            // Two first saves of one layout at once: the unique owner key refused the second insert,
            // so this write lost the race to another window's and nothing of it was stored.
            writeResolved(response, layoutService.resolve(providerNo), true);
            return;
        }
        if (written.status() == ChartSpaceLayoutService.WriteStatus.REFUSED) {
            throw refused();
        }
        writeResolved(response, written.now(), written.status() == ChartSpaceLayoutService.WriteStatus.CONFLICT);
    }

    /** The submitted document is not named: it is text that the caller controls. */
    private static ResponseStatusException refused() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST);
    }

    /**
     * Whether a failed write was refused by a unique key: the only storage failure a guarded write
     * can meet because another window wrote first. The guarded writes insert only when their locked
     * read found no row, and the layout table's only unique key besides its generated id is the
     * owner key, so a duplicate means another window's first save of that layout won. Spring's
     * {@link DuplicateKeyException}, MariaDB/MySQL's duplicate-entry code or the SQL standard's
     * unique-violation state anywhere in the causes proves it; nothing else does (a check
     * constraint, a lost connection or a lock timeout share the integrity or persistence types).
     */
    static boolean isDuplicateKey(Throwable failure) {
        // Bounded: a cause chain can be made to loop.
        Throwable cause = failure;
        for (int depth = 0; cause != null && depth < 32; depth++, cause = cause.getCause()) {
            if (cause instanceof DuplicateKeyException) {
                return true;
            }
            if (cause instanceof SQLException sql && (sql.getErrorCode() == MYSQL_DUPLICATE_ENTRY
                    || SQLSTATE_UNIQUE_VIOLATION.equals(sql.getSQLState()))) {
                return true;
            }
        }
        return false;
    }

    /** The layout and its versions come from one read, so an older layout never gets a newer version. */
    private static void writeResolved(HttpServletResponse response, ChartSpaceLayoutService.Resolved now, boolean conflict)
            throws IOException {
        JsonResponseWriter.write(response, conflict ? HttpServletResponse.SC_CONFLICT : HttpServletResponse.SC_OK,
                new SavedLayout(now.layout(), now.source(), now.customised(), now.versions().provider(),
                        now.versions().clinic(), conflict));
    }
}
