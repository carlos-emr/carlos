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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Saves or resets a ChartSpace layout from the page (#4349): {@code encounter/chartspace/layout}.
 *
 * <p>Parameters: {@code method} is {@code save}, {@code reset} or {@code preset}; {@code scope} is
 * {@code provider} (the signed-in provider's own layout, a personal preference, so {@code _pref w})
 * or {@code clinic} (the clinic default, {@code _admin w}); {@code layout} is the layout document
 * for a save. {@code preset} switches the provider to a built-in preset (the {@code preset}
 * parameter, a {@link ChartSpacePreset} id), dropping their customised layout; it has no clinic
 * scope, which is chosen on the administration page. {@code check} (provider scope only) answers
 * what a save of {@code layout}, or a switch to {@code preset}, would give, and stores nothing: the
 * template editor opened from a chart uses it to change that chart's layout until the provider
 * saves. A provider can only ever save their own layout: the owner comes from the session, never
 * from the request.</p>
 *
 * <p>Check order is the contract: POST only (405 otherwise, before anything else), signed in,
 * known method and scope (400), privilege for the scope, then the work. A layout the validator
 * refuses is a 400 and nothing is stored. The answer is the layout the provider now sees, as JSON:
 * {@code {"layout": ..., "source": "PROVIDER", "customised": true, "version": ..., "clinicVersion": ...}},
 * the versions being those of the provider's and the clinic's stored layouts, read with that layout
 * ({@link ChartSpaceLayoutService.Resolved#versions}). Every write ({@code save}, {@code reset},
 * {@code preset}) sends {@code basedOn}, the version of the layout its page showed (the provider's,
 * or the clinic's for the clinic scope); a provider save also sends {@code clinicBasedOn}, which
 * counts while the page showed the inherited clinic layout. When another window has written since,
 * or {@code basedOn} is missing (a page from before versions, which would otherwise overwrite newer
 * layouts unseen), the write is refused with 409 and the same answer, with {@code "conflict": true},
 * holding what is now stored, so neither window silently undoes the other. The check and the write
 * are one atomic step in {@link ChartSpaceLayoutService}. For {@code check}, the checked
 * layout, with {@code "checked": true}, its widgets' keys ({@code "widgetKeys"}: widget id to
 * {@link ChartSpaceWidgetKey}, issued to this session by {@link ChartSpaceIssuedWidgets} so that the
 * chart reads those widgets as checked) and the provider's stored layout unchanged. It never
 * contains patient data, and the request is not about a patient.</p>
 *
 * @since 2026-12-03
 */
@Component(ChartSpaceLayoutAction.SPRING_BEAN_NAME)
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class ChartSpaceLayoutAction extends ActionSupport {

    public static final String SPRING_BEAN_NAME = "chartSpaceLayoutAction";

    private static final ObjectMapper JSON = new ObjectMapper();

    private static final Logger LOGGER = MiscUtils.getLogger();

    /** MariaDB/MySQL {@code ER_DUP_ENTRY}: an insert refused by a unique key. */
    private static final int MYSQL_DUPLICATE_ENTRY = 1062;

    /** The SQL standard's unique-violation state, as H2 reports it. */
    private static final String SQLSTATE_UNIQUE_VIOLATION = "23505";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient ChartSpaceLayoutService layoutService;

    private record SavedLayout(ChartSpaceLayout layout, ChartSpaceLayoutService.Source source, boolean customised,
                               String version, String clinicVersion, boolean conflict) { }

    private record CheckedLayout(ChartSpaceLayout layout, boolean checked, Map<String, String> widgetKeys) { }

    /** Each operation fixes its scope before the action checks permissions or delegates a write. */
    private enum Operation {
        SAVE_PROVIDER, SAVE_CLINIC, RESET_PROVIDER, RESET_CLINIC, PRESET, CHECK;

        static Optional<Operation> parse(String method, String scope) {
            boolean clinic = "clinic".equals(scope);
            if (!clinic && !"provider".equals(scope)) {
                return Optional.empty();
            }
            return switch (method) {
                case "save" -> Optional.of(clinic ? SAVE_CLINIC : SAVE_PROVIDER);
                case "reset" -> Optional.of(clinic ? RESET_CLINIC : RESET_PROVIDER);
                case "preset" -> clinic ? Optional.empty() : Optional.of(PRESET);
                case "check" -> clinic ? Optional.empty() : Optional.of(CHECK);
                case null, default -> Optional.empty();
            };
        }

        boolean clinic() {
            return this == SAVE_CLINIC || this == RESET_CLINIC;
        }
    }

    public ChartSpaceLayoutAction(SecurityInfoManager securityInfoManager, ChartSpaceLayoutService layoutService) {
        this.securityInfoManager = securityInfoManager;
        this.layoutService = layoutService;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

        // A write: refuse every other method before any other work, GET and HEAD included.
        // HTTP method names are case-sensitive tokens (RFC 9110), so an exact match is the right test.
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        var requested = Operation.parse(request.getParameter("method"), request.getParameter("scope"));
        if (requested.isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        Operation operation = requested.get();
        String privilege = operation.clinic() ? "_admin" : "_pref";
        if (!securityInfoManager.hasPrivilege(loggedInInfo, privilege, "w", null)) {
            throw new SecurityException("missing required sec object (" + privilege + ")");
        }

        String providerNo = loggedInInfo.getLoggedInProviderNo();
        // The page sends the version of the layout it showed; another window may have written since.
        // Last write wins would drop that window's change without a word, so the service refuses the
        // write (409) with what is now stored, which the page shows instead.
        String basedOn = request.getParameter("basedOn");
        String submitted = request.getParameter("layout");
        return switch (operation) {
            case CHECK -> writeChecked(request, response, submitted, request.getParameter("preset"));
            case PRESET -> {
                Optional<ChartSpacePreset> preset = ChartSpacePreset.fromId(request.getParameter("preset"));
                if (preset.isEmpty()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    yield NONE;
                }
                yield answer(response, providerNo,
                        () -> layoutService.applyProviderPreset(providerNo, preset.get(), basedOn));
            }
            case SAVE_PROVIDER -> answer(response, providerNo, () -> layoutService.saveProviderLayout(providerNo,
                    submitted, basedOn, request.getParameter("clinicBasedOn")));
            case SAVE_CLINIC -> answer(response, providerNo,
                    () -> layoutService.saveClinicLayout(submitted, providerNo, basedOn));
            case RESET_PROVIDER -> answer(response, providerNo,
                    () -> layoutService.resetProviderLayout(providerNo, basedOn));
            case RESET_CLINIC -> answer(response, providerNo,
                    () -> layoutService.resetClinicLayout(providerNo, basedOn));
        };
    }

    /**
     * Runs one guarded write and answers its outcome: 400 when refused, 409 with what is now stored
     * when the write was stale or lost a first-save race, 500 when storage failed otherwise, else 200.
     */
    private String answer(HttpServletResponse response, String providerNo,
                          Supplier<ChartSpaceLayoutService.Written> write) throws IOException {
        ChartSpaceLayoutService.Written written;
        try {
            written = write.get();
        } catch (DataIntegrityViolationException | PersistenceException e) {
            if (!isDuplicateKey(e)) {
                // Any other storage failure does not show that another window wrote: answering 409
                // would make the page drop its draft for the stored layout. A plain error keeps the
                // draft, so the provider can retry. Logged by type only; the message could carry the layout.
                LOGGER.warn("ChartSpace layout write failed in storage: {}", e.getClass().getSimpleName());
                response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return NONE;
            }
            // Two first saves of one layout at once: the unique owner key refused the second insert,
            // so this write lost the race to another window's and nothing of it was stored.
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            return writeResolved(response, layoutService.resolve(providerNo), true);
        }
        return switch (written.status()) {
            case REFUSED -> {
                // The submitted document is not echoed: it is caller-controlled text.
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                yield NONE;
            }
            case CONFLICT -> {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                yield writeResolved(response, written.now(), true);
            }
            case STORED -> writeResolved(response, written.now(), false);
        };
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
    private String writeResolved(HttpServletResponse response, ChartSpaceLayoutService.Resolved now, boolean conflict)
            throws IOException {
        return write(response, new SavedLayout(now.layout(), now.source(), now.customised(),
                now.versions().provider(), now.versions().clinic(), conflict));
    }

    /**
     * Answers a check: the layout a save of {@code submitted}, or a switch to {@code presetId}, would
     * give. Nothing is stored. Exactly one of the two must be sent, and be valid, else 400.
     */
    private String writeChecked(HttpServletRequest request, HttpServletResponse response, String submitted,
                                String presetId) throws IOException {
        Optional<ChartSpaceLayout> checked;
        if (presetId != null && submitted == null) {
            checked = ChartSpacePreset.fromId(presetId).map(layoutService::presetLayout);
        } else if (submitted != null && presetId == null) {
            checked = layoutService.checkLayout(submitted);
        } else {
            checked = Optional.empty();
        }
        if (checked.isEmpty()) {
            // The submitted document is not echoed: it is caller-controlled text.
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        var keys = ChartSpaceIssuedWidgets.issue(request.getSession(), checked.get());
        return write(response, new CheckedLayout(checked.get(), true, keys));
    }

    private static String write(HttpServletResponse response, Object answer) throws IOException {
        byte[] body = JSON.writeValueAsBytes(answer);
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getOutputStream().write(body); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/json body serialized by Jackson from the validator's canonical layout; nothing submitted is echoed raw
        return NONE;
    }
}
