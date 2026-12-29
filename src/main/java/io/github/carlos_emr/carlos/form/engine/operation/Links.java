/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.contract.LinkContract;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Port;
import io.github.carlos_emr.carlos.form.engine.contract.OperationContract.Privilege;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.BiFunction;

/** Pages of CARLOS that a form can open. The addresses stand here only, so a package can never bring its own. */
final class Links {
    /** Target whose address is a published site setting. */
    static final String REFERENCE = "reference";
    /** Target whose address belongs to the installed package, which only the page host knows. */
    static final String ASSET = "asset";
    /** Target that opens a form which the site has to know by this name. */
    static final String FORM = "form";

    /**
     * @param contract declared parameters and privileges from {@link DeclaredContracts#LINKS}
     * @param address null for a target that the caller resolves
     */
    record Target(LinkContract contract, BiFunction<OperationContext, Input, String> address) {
        Map<String, Port> parameters() {
            return contract.parameters();
        }

        List<Privilege> needs() {
            return contract.needs();
        }

        List<Privilege> needs(String right) {
            return contract.needs(right);
        }
    }

    static final Map<String, Target> TARGETS = Map.ofEntries(
            target("encounter", (context, _) -> address("/encounter/IncomingEncounter",
                    "demographicNo", context.demographicNo(), "appointmentNo", context.appointmentNo())),
            target("consultation.new", (context, _) -> address("/encounter/oscarConsultationRequest/ViewConsultationFormRequest",
                    "de", context.demographicNo(), "teamVar", "", "appNo", context.appointmentNo())),
            target("measurement.history", (context, input) -> input.text("type") == null
                    ? address("/encounter/oscarMeasurements/SetupHistoryIndex", "demographicNo", context.demographicNo())
                    : address("/encounter/oscarMeasurements/SetupDisplayHistory", "demographicNo", context.demographicNo(), "type", input.text("type"))),
            target("medication.list", (context, _) -> address("/rx/choosePatient",
                    "providerNo", context.user().getLoggedInProviderNo(), "demographicNo", context.demographicNo())),
            target("prevention.list", (context, _) -> address("/prevention/ViewPreventionIndex",
                    "demographic_no", context.demographicNo())),
            target("lab.results", (context, _) -> address("/lab/ViewCumulativeLabValues", "demographic_no", context.demographicNo())),
            target("careTeam", (context, _) -> address("/demographic/ViewManageHealthCareTeam",
                    "demographicNo", context.demographicNo(), "view", "detached")),
            target("prevention.planner", (context, _) -> address("/decision/annualreview/annualreviewplanner",
                    "demographic_no", context.demographicNo(), "formId", context.record() == null ? 0 : context.record().id(),
                    "provNo", context.user().getLoggedInProviderNo())),
            target(FORM, Links::form),
            target("form.history", (context, _) -> address("/form/nativeHistory",
                    "form", context.formId(), "demographic_no", context.demographicNo())),
            target("form.view", Links::view),
            target("billing.new", Links::newBill),
            target(ASSET, null),
            target(REFERENCE, null));

    static {
        if (!TARGETS.keySet().equals(DeclaredContracts.LINKS.keySet())) {
            throw new IllegalStateException("Link targets differ from their declarations");
        }
    }

    private Links() { }

    private static Map.Entry<String, Target> target(String name, BiFunction<OperationContext, Input, String> address) {
        return Map.entry(name, new Target(Objects.requireNonNull(DeclaredContracts.LINKS.get(name), "Unknown link " + name), address));
    }

    /**
     * The saved record only to read, in a window beside the one in which it is edited. Before the first save there is no number yet, and
     * without it this address is refused, so it never shows another record or an empty form.
     */
    private static String view(OperationContext context, Input input) {
        var record = context.record();
        return address("/form/native", "form", context.formId(), "source", record == null ? null : record.source(), "demographic_no", context.demographicNo(),
                "formId", record == null ? null : record.id(), "page", input.text("page"), "view", "history");
    }

    /**
     * The page that finds a form by its name in the list of the site, whether a package or CARLOS itself has it. It decodes the name once more
     * than other pages do, and without a number it would open the newest record of the patient in place of a new one.
     */
    private static String form(OperationContext context, Input input) {
        return address("/form/forwardshortcutname", "formname", Objects.requireNonNull(input.text("name"), "name").replace("%", "%25").replace("+", "%2B"),
                "demographic_no", context.demographicNo(), "formId", Objects.requireNonNullElse(input.text("record"), "0"), "appointmentNo", context.appointmentNo());
    }

    /** New bill of the province. The bill screen takes the codes of a saved claim report from that report. */
    private static String newBill(OperationContext context, Input input) {
        var site = CarlosProperties.getInstance();
        var user = context.user().getLoggedInProviderNo();
        var report = input.text("claimReport");
        return address("/billing", "billRegion", site.getProperty("billregion", ""), "billForm", site.getProperty("default_view", ""),
                "hotclick", "", "appointment_no", Objects.requireNonNullElse(context.appointmentNo(), 0),
                "appointment_date", Objects.requireNonNullElse(input.date("date"), context.today()), "start_time", "00:00",
                "demographic_no", context.demographicNo(), "providerview", user, "user_no", user, "apptProvider_no", user,
                "bNewForm", 1, "status", "t", "newWCBClaim", report == null ? null : 1, "WCBFormId", report);
    }

    /** Path with its parameters in the given order. A parameter that is null is left out. */
    static String address(String path, Object... parameters) {
        var address = new StringBuilder(path);
        for (int i = 0; i < parameters.length; i += 2) {
            if (parameters[i + 1] == null) continue;
            address.append(address.indexOf("?") < 0 ? '?' : '&').append(parameters[i]).append('=')
                    .append(URLEncoder.encode(parameters[i + 1].toString(), StandardCharsets.UTF_8));
        }
        return address.toString();
    }
}
