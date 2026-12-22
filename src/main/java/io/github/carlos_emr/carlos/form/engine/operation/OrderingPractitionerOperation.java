/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.SxmlMisc;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Clinician in whose name a new order is made. Name, number and specialty always describe one person: an order with one
 * clinician's name and another's number is a false order, so there is no parameter that could ask for it.
 */
@Component
class OrderingPractitionerOperation extends ClinicalOperation {
    private static final String GENERAL_SPECIALTY = "00";
    private static final Pattern SPECIALTY = Pattern.compile("[A-Za-z0-9]{1,4}");
    private static final Contract CONTRACT = Contract.of(Kind.READ, "directory.orderingPractitioner@1").needs("_demographic", "r")
            .fixed(ValueType.TEXT, "siteOverride", "unnumbered").option(ValueType.BOOLEAN, "requireChartProvider")
            .gives(ValueType.TEXT, "name", "number", "billingNumber", "specialty", "source", "warning", "siteWarning").single();

    private final DemographicManager charts;
    private final ProviderDao providers;
    private final PublishedSettings settings;

    OrderingPractitionerOperation(SecurityInfoManager security, DemographicManager charts, ProviderDao providers, PublishedSettings settings) {
        super(CONTRACT, security);
        this.charts = charts;
        this.providers = providers;
        this.settings = settings;
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        if (context.record() != null) {
            throw new OperationFailure("A saved order keeps the clinician it was saved with.");
        }
        boolean pair = "pair".equals(input.word("siteOverride", null, "pair", "none"));
        boolean keepUserName = "user".equals(input.word("unnumbered", null, "user", "blank"));
        var chartProvider = Row.blankToNull(charts.getDemographic(context.user(), context.demographicNo()).getProviderNo());
        var row = new Row();
        if (chartProvider == null && input.flag("requireChartProvider", false)) return List.of(row.text("warning", "noChartProvider").map());
        if (pair) {
            var site = settings.orderingPractitioner();
            if (site.name() != null && site.number() != null) {
                return List.of(row.text("name", site.name()).text("number", site.number()).text("source", "site").map());
            }
            if (site.name() != null || site.number() != null) row.text("siteWarning", "siteSettingIncomplete");
        }
        var user = providers.getProvider(context.user().getLoggedInProviderNo());
        if (numbered(user)) return List.of(describe(row, user).text("source", "user").map());
        var other = chartProvider == null ? null : providers.getProvider(chartProvider);
        if (numbered(other)) {
            return List.of(describe(row, other).text("source", "chartProvider").text("warning", "chartProviderNumber").map());
        }
        if (keepUserName && user != null) row.text("name", user.getFormattedName());
        return List.of(row.text("source", "none").text("warning", "noNumber").map());
    }

    private static boolean numbered(Provider provider) {
        return provider != null && Row.blankToNull(provider.getOhipNo()) != null;
    }

    /** The number is written as provincial requisitions print it: solo group, billing number, specialty. */
    private static Row describe(Row row, Provider provider) {
        var number = provider.getOhipNo().strip();
        var specialty = specialty(provider);
        return row.text("name", provider.getFormattedName()).text("number", "0000-" + number + "-" + specialty)
                .text("billingNumber", number).text("specialty", specialty);
    }

    static String specialty(Provider provider) {
        var stored = Row.blankToNull(SxmlMisc.getXmlContent(provider.getComments(), "xml_p_specialty_code"));
        return stored != null && SPECIALTY.matcher(stored).matches() ? stored : GENERAL_SPECIALTY;
    }
}
