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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;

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
 * the versions being those of the provider's and the clinic's stored layouts
 * ({@link ChartSpaceLayoutService#versions}). A save may send {@code basedOn}, the version of the
 * layout its page showed (the provider's, or the clinic's for the clinic scope); when another window
 * has saved since, the save is refused with 409 and the same answer, with {@code "conflict": true},
 * holding what is now stored, so neither window silently undoes the other. A save without
 * {@code basedOn} (an older page) is stored as before. For {@code check}, the checked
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
        return switch (operation) {
            case CHECK -> writeChecked(request, response, request.getParameter("layout"), request.getParameter("preset"));
            case SAVE_PROVIDER, SAVE_CLINIC -> {
                // The page sends the version of the layout it showed; another window may have saved
                // since. Last save wins would drop that window's change without a word, so the save
                // is refused (409) with what is now stored, which the page shows instead.
                String basedOn = request.getParameter("basedOn");
                String current = operation.clinic() ? layoutService.clinicVersion()
                        : layoutService.providerVersion(providerNo);
                if (basedOn != null && !basedOn.equals(current)) {
                    response.setStatus(HttpServletResponse.SC_CONFLICT);
                    yield writeResolved(response, providerNo, true);
                }
                String submitted = request.getParameter("layout");
                var saved = operation.clinic() ? layoutService.saveClinicLayout(submitted, providerNo)
                        : layoutService.saveProviderLayout(providerNo, submitted);
                if (saved.isEmpty()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    yield NONE;
                }
                yield writeResolved(response, providerNo);
            }
            case PRESET -> {
                var preset = ChartSpacePreset.fromId(request.getParameter("preset"));
                if (preset.isEmpty()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    yield NONE;
                }
                layoutService.applyProviderPreset(providerNo, preset.get());
                yield writeResolved(response, providerNo);
            }
            case RESET_CLINIC -> {
                layoutService.resetClinicLayout();
                yield writeResolved(response, providerNo);
            }
            case RESET_PROVIDER -> {
                layoutService.resetProviderLayout(providerNo);
                yield writeResolved(response, providerNo);
            }
        };
    }

    private String writeResolved(HttpServletResponse response, String providerNo) throws IOException {
        return writeResolved(response, providerNo, false);
    }

    private String writeResolved(HttpServletResponse response, String providerNo, boolean conflict) throws IOException {
        // A provider override can still take precedence after a clinic save.
        var now = layoutService.resolve(providerNo);
        var versions = layoutService.versions(providerNo);
        return write(response, new SavedLayout(now.layout(), now.source(), now.customised(),
                versions.provider(), versions.clinic(), conflict));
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
