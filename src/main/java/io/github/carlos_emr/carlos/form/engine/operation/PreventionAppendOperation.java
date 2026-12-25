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
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.WorkFlowDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Adds an immunization or screening to the chart, or that it was refused. The type must be in the clinic's prevention list;
 * {@code unlisted} is for a package whose type has its own screens instead. The package fixes the type, and it can demand
 * the detail that names the open episode to which the prevention belongs.
 */
@Component
class PreventionAppendOperation extends ClinicalOperation {
    static final Contract CONTRACT = Contract.of(Kind.WRITE, "prevention.append@1").needs("_prevention", "w")
            .fixed(ValueType.TEXT, "type").required(ValueType.TEXT, "status", "provider").optional(ValueType.DATE, "date").optional(ValueType.TEXT, "dateText").detail(ValueType.TEXT, "extension.*")
            .detail(ValueType.DATE, "nextDate").detail(ValueType.BOOLEAN, "never").option(ValueType.BOOLEAN, "unlisted")
            .option(ValueType.TEXT, "withExtension", "episodeType").together("episodeType", "withExtension")
            .gives(ValueType.TEXT, "id").changes("prevention.list@1").single();
    /** Length of the column that names a detail. */
    private static final int LONGEST_KEY = 20;

    private final PreventionManager preventions;
    private final PreventionCatalogue catalogue;
    private final ProviderDao providers;
    private final WorkFlowDao episodes;
    private final PartialDateDao partialDates;
    private final io.github.carlos_emr.carlos.provider.model.PreventionManager warnings;
    private final DemographicDao patients;

    @Autowired
    PreventionAppendOperation(SecurityInfoManager security, PreventionManager preventions, PreventionCatalogue catalogue, ProviderDao providers, WorkFlowDao episodes,
                              PartialDateDao partialDates, io.github.carlos_emr.carlos.provider.model.PreventionManager warnings, DemographicDao patients) {
        super(CONTRACT, security);
        this.preventions = preventions;
        this.catalogue = catalogue;
        this.providers = providers;
        this.episodes = episodes;
        this.partialDates = partialDates;
        this.warnings = warnings;
        this.patients = patients;
    }

    /**
     * When it was. Of an event long ago only the month or the year can be known; the original screens then store the first day of it.
     *
     * @param format how much of the day is known, see {@link PartialDate}; null for all of it
     */
    private record When(LocalDate day, String format) {
        static When of(Input input) throws OperationFailure {
            var text = input.text("dateText");
            var day = input.date("date");
            if (text == null && day == null) throw OperationFailure.unanswered("date");
            if (text != null && day != null) throw new IllegalArgumentException("A prevention has either date or dateText");
            if (day != null) return new When(day, null);
            var format = switch (text.length()) {
                case 4 -> PartialDate.YEARONLY;
                case 7 -> PartialDate.YEARMONTH;
                default -> null;
            };
            try {
                return new When(LocalDate.parse(format == null ? text : (text + "-01-01").substring(0, 10)), format);
            } catch (DateTimeParseException _) {
                throw new OperationFailure("preventionPartialDate");
            }
        }

        boolean isAfter(LocalDate today) {
            return switch (format) {
                case PartialDate.YEARONLY -> day.getYear() > today.getYear();
                case PartialDate.YEARMONTH -> YearMonth.from(day).isAfter(YearMonth.from(today));
                case null, default -> day.isAfter(today);
            };
        }

        boolean isBefore(LocalDate born) {
            return switch (format) {
                case PartialDate.YEARONLY -> day.getYear() < born.getYear();
                case PartialDate.YEARMONTH -> YearMonth.from(day).isBefore(YearMonth.from(born));
                case null, default -> day.isBefore(born);
            };
        }
    }

    @Override
    List<Map<String, Object>> run(OperationContext context, Input input) throws OperationFailure {
        var type = input.needed("type");
        if (!input.flag("unlisted", false) && catalogue.find(type) == null) throw new OperationFailure("preventionUnlisted");
        var details = new HashMap<>(input.group("extension"));
        if (details.keySet().stream().anyMatch(key -> key.length() > LONGEST_KEY)) throw new IllegalArgumentException("Name of a prevention detail is too long");
        var carried = input.text("withExtension");
        if (carried != null && !details.containsKey(carried)) throw OperationFailure.unanswered("extension." + carried);
        var episode = input.text("episodeType");
        if (episode != null) EpisodeCurrentOperation.requireOpenOwner(episodes, context, episode, details.get(carried));
        var provider = input.needed("provider");
        if (!PreventionListOperation.OTHER_PROVIDER.equals(provider) && providers.getProvider(provider) == null) {
            throw new OperationFailure("preventionProvider");
        }

        var when = When.of(input);
        var prevention = new Prevention();
        prevention.setDemographicId(context.demographicNo());
        prevention.setCreatorProviderNo(context.user().getLoggedInProviderNo());
        prevention.setProviderNo(provider);
        prevention.setPreventionType(type);
        prevention.setPreventionDate(Row.stored(checkDay(context, when)));
        var next = input.date("nextDate");
        if (next != null) prevention.setNextDate(Row.stored(valid(next)));
        prevention.setNever(input.flag("never", false));
        switch (input.needed("status")) {
            case "given" -> { }
            case "refused" -> prevention.setRefused(true);
            case "ineligible" -> prevention.setIneligible(true);
            case "external" -> prevention.setCompletedExternally(true);
            default -> throw new OperationFailure("preventionStatus");
        }
        preventions.addPreventionWithExts(prevention, details);
        if (when.format() != null) partialDates.persist(new PartialDate(PartialDate.PREVENTION, prevention.getId(), PartialDate.PREVENTION_PREVENTIONDATE, when.format()));
        audit(context, LogConst.ADD, LogConst.CON_PREVENTION, prevention.getId());
        afterSave(() -> warnings.removePrevention(Integer.toString(context.demographicNo())));
        return List.of(new Row().text("id", prevention.getId().toString()).map());
    }

    private LocalDate checkDay(OperationContext context, When when) throws OperationFailure {
        LocalDate day = valid(when.day());
        if (when.isAfter(context.today())) throw new OperationFailure("preventionFuture");
        // Only compared, so somebody who may write preventions and not read the demographic data can go on saving.
        var born = patients == null ? null : ChartFacts.birthDate(patients.getDemographicById(context.demographicNo()));
        if (born != null && when.isBefore(born)) throw new OperationFailure("preventionBeforeBirth");
        return day;
    }

    private static LocalDate valid(LocalDate date) throws OperationFailure {
        if (date.getYear() < 1900 || date.getYear() > 9999) throw new OperationFailure("preventionDate");
        return date;
    }
}
