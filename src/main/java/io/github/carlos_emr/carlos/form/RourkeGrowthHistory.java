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
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.PersistenceException;
import org.springframework.dao.DataAccessException;

import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Properties;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Projects a saved Rourke revision and optional Growth 0-36 history into PDF growth chart fields.
 *
 * <p>Historical MySQL/MariaDB {@code DATE} columns can hold zero dates ({@code 0000-00-00}), which
 * {@code zeroDateTimeBehavior=round} and legacy OSCAR defaults surface as Year 1 ({@code 0001-01-01}
 * or {@code 01/01/0001}). Those sentinels are treated as missing for plotting so the chart falls
 * back consistently to the authorized demographic birth date across header, axes, and page
 * selection without mutating the stored form record.</p>
 *
 * @since 2026-12-24
 */
final class RourkeGrowthHistory {
    private static final Pattern FIELD = Pattern.compile(
            "c_(pName|birthWeight|headCirc|length)|p[1-4]_(date|wt|ht|hc)\\d+[wm]");
    private static final DateTimeFormatter PRIOR_DATE = DateTimeFormatter.ofPattern("uuuu/MM/dd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter PLOT_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private RourkeGrowthHistory() { }

    /**
     * Recognizes empty values, MySQL zero dates ({@code 0000-00-00}), and MariaDB
     * {@code zeroDateTimeBehavior=round} Year-1 sentinels ({@code 0001-01-01}, {@code 01/01/0001},
     * {@code 0001/01/01}) as missing for plotting while leaving the source record intact.
     *
     * @param value String formatted or raw date string from a form record
     * @return boolean {@code true} if the value represents a missing or sentinel date
     */
    static boolean missingPlotDate(String value) {
        if (value == null || value.isBlank()) {
            return true;
        }
        String trimmed = value.strip();
        if ("0000-00-00".equals(trimmed)
                || "00/00/0000".equals(trimmed)
                || "0000/00/00".equals(trimmed)
                || "0001-01-01".equals(trimmed)
                || "01/01/0001".equals(trimmed)
                || "0001/01/01".equals(trimmed)) {
            return true;
        }
        try {
            return parsePlotDate(trimmed).getYear() <= 1;
        } catch (DateTimeException _) {
            return false;
        }
    }

    private static LocalDate parsePlotDate(String raw) {
        String trimmed = raw.strip();
        return trimmed.indexOf('-') >= 0
                ? LocalDate.parse(trimmed, ISO_DATE)
                : LocalDate.parse(trimmed, PLOT_DATE);
    }

    /**
     * Resolves the plotting birth date, falling back to the authorized chart demographic only when
     * the saved form date is missing or a Year-1/zero-date sentinel.
     *
     * @param recorded String birth date from the saved form revision
     * @param chart    Supplier loading the authorized patient {@link Demographic}
     * @param patient  int authorized demographic number
     * @return LocalDate valid civil birth date
     */
    static LocalDate plotBirthDate(String recorded, Supplier<Demographic> chart, int patient) {
        if (!missingPlotDate(recorded)) {
            return parsePlotDate(recorded);
        }
        var demo = chart.get();
        if (demo == null || !Integer.valueOf(patient).equals(demo.getDemographicNo())) {
            throw new SecurityException("Growth chart unavailable");
        }
        try {
            if (demo.getYearOfBirth() == null || demo.getMonthOfBirth() == null || demo.getDateOfBirth() == null) {
                throw new IllegalStateException("A valid birth date is required to plot growth");
            }
            LocalDate chartBirth = LocalDate.of(
                    Integer.parseInt(demo.getYearOfBirth().strip()),
                    Integer.parseInt(demo.getMonthOfBirth().strip()),
                    Integer.parseInt(demo.getDateOfBirth().strip()));
            if (chartBirth.getYear() <= 1) {
                throw new IllegalStateException("A valid birth date is required to plot growth");
            }
            return chartBirth;
        } catch (NumberFormatException | DateTimeException _) {
            throw new IllegalStateException("A valid birth date is required to plot growth");
        }
    }

    /**
     * Projects the saved Rourke snapshot into {@code graph} so header, both axes, and page selection
     * all use the same resolved birth date.
     *
     * @param graph   Properties destination map for PDF rendering
     * @param saved   Properties source form snapshot (never mutated)
     * @param chart   Supplier for fallback demographic lookup
     * @param patient int authorized demographic number
     * @return LocalDate resolved plotting birth date
     */
    static LocalDate addSnapshot(Properties graph, Properties saved, Supplier<Demographic> chart, int patient) {
        var recorded = saved.getProperty("c_birthDate", "");
        try {
            var birth = plotBirthDate(recorded, chart, patient);
            for (String name : saved.stringPropertyNames()) {
                if (FIELD.matcher(name).matches()) {
                    copyPlotField(graph, name, saved.getProperty(name));
                }
            }
            graph.setProperty("c_birthDate", birth.format(PLOT_DATE));
            graph.setProperty("c_Age", Long.toString(ChronoUnit.DAYS.between(birth, LocalDate.now())));
            graph.setProperty("__startDate", birth.plusYears(2).format(PLOT_DATE));
            return birth;
        } catch (DateTimeException _) {
            throw new IllegalStateException("A valid date is required to plot growth");
        }
    }

    private static void copyPlotField(Properties graph, String name, String value) {
        if (name.contains("_date")) {
            if (missingPlotDate(value)) {
                return;
            }
            value = parsePlotDate(value).format(PLOT_DATE);
        }
        graph.setProperty(name, value);
    }

    /**
     * Appends measurements from the latest saved Growth 0-36 form when present. A missing history
     * is normal; a listed version that cannot be loaded stops the print fail-closed.
     *
     * @param graph   Properties destination map for PDF rendering
     * @param actor   LoggedInInfo current user context
     * @param patient int authorized demographic number
     */
    static void addLatest(Properties graph, LoggedInInfo actor, int patient) {
        try {
            var versions = EctFormData.getPatientFormsFromLocalAndRemote(
                    actor, Integer.toString(patient), EctFormData.GROWTH_FORM_TABLE);
            if (versions.length == 0) {
                return;
            }
            var latest = versions[0];
            if (!EctFormData.GROWTH_FORM_TABLE.equals(latest.table)) {
                throw new IllegalStateException("Growth history unavailable");
            }
            if (!Integer.valueOf(patient).equals(latest.demographicId) || latest.formId == null || latest.formId <= 0) {
                throw new SecurityException("Growth history unavailable");
            }
            var reader = new FrmRecordFactory().factory("Growth0_36");
            if (reader == null) {
                throw new IllegalStateException("Growth history reader unavailable");
            }
            var prior = reader.getFormRecord(actor, patient, latest.formId);
            if (prior == null) {
                throw new IllegalStateException("Growth history unavailable");
            }
            for (String key : prior.stringPropertyNames()) {
                String value = prior.getProperty(key);
                if (key.startsWith("date_")) {
                    if (!missingPlotDate(value)) {
                        LocalDate parsed = LocalDate.parse(value.strip(), PRIOR_DATE);
                        if (parsed.getYear() > 1) {
                            graph.setProperty(key, parsed.format(PLOT_DATE));
                        }
                    }
                } else if (key.startsWith("weight_") || key.startsWith("length_") || key.startsWith("headCirc_")) {
                    graph.setProperty(key, value);
                }
            }
        } catch (SQLException | PersistenceException | DataAccessException _) {
            throw new IllegalStateException("Could not load prior growth history");
        } catch (DateTimeException _) {
            throw new IllegalStateException("A valid visit date is required to plot prior growth history");
        }
    }
}
