/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: extracted page model from HealthTrackerPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable page model for {@code encounter/oscarMeasurements/HealthTracker.jsp}
 * and its included body fragment {@code HealthTrackerPage.jspf}.
 *
 * @since 2026-12-31
 */
public record CarlosHealthTrackerViewModel(
        String demographicNo,
        String appointmentNo,
        String template,
        String flowsheetName,
        String patientNameAge,
        String today,
        String ycoord,
        String numEleParam,
        String sdateParam,
        String edateParam,
        boolean dateRangeActive,
        boolean showOutOfRangeOnly,
        boolean hasMeasurements,
        boolean hasOverdue,
        boolean canWriteFlowsheet,
        boolean canWriteFlowsheetBase,
        boolean canAdminFlowsheetBase,
        boolean canDeleteMeasurement,
        boolean undiagnosedFlowsheetInUse,
        String dxCodeQueryString,
        String dxRegistryUrl,
        boolean renalFlowsheet,
        String topHtml,
        String addMeasurementsUrl,
        String printUrl,
        String editFlowsheetUrl,
        List<SwitcherEntry> diagnosedFlowsheets,
        List<SwitcherEntry> undiagnosedFlowsheets,
        List<TrackerCard> cards,
        List<CompletedEform> completedEforms,
        List<EformTemplate> eformTemplates,
        Settings settings) {

    public CarlosHealthTrackerViewModel {
        diagnosedFlowsheets = List.copyOf(diagnosedFlowsheets);
        undiagnosedFlowsheets = List.copyOf(undiagnosedFlowsheets);
        cards = List.copyOf(cards);
        completedEforms = List.copyOf(completedEforms);
        eformTemplates = List.copyOf(eformTemplates);
    }

    /** Flowsheet switcher button or dropdown entry. */
    public record SwitcherEntry(String name, String displayName, String url, boolean active) { }

    /** Either a measurement card or a prevention card on the Health Tracker. */
    public record TrackerCard(
            boolean prevention,
            boolean hidden,
            String measure,
            String displayName,
            String guideline,
            String recommendation,
            String warning,
            String headerColour,
            String fieldName,
            String definitionId,
            boolean entryUnavailable,
            String inputKind,
            List<ChoiceOption> choiceOptions,
            String conversionHint,
            String inputHint,
            String validationMin,
            String validationMax,
            String validationPattern,
            boolean fuppComment,
            String yesNoState,
            boolean graphable,
            boolean showTrendButton,
            String fullGraphUrl,
            List<SparklineSeries> sparklineSeries,
            boolean bloodPressure,
            String plotPointsJson,
            List<MeasurementEntry> entries,
            String addPreventionUrl,
            String addPreventionWindowName,
            boolean preventionUnreadable,
            List<PreventionEntry> preventionEntries) {

        public TrackerCard {
            choiceOptions = List.copyOf(choiceOptions);
            sparklineSeries = List.copyOf(sparklineSeries);
            entries = List.copyOf(entries);
            preventionEntries = List.copyOf(preventionEntries);
        }
    }

    /** Radio option derived from a slash-named validation rule (for example Provided/Revised/Reviewed). */
    public record ChoiceOption(String label, String domId) { }

    /** One SVG polyline series for a measurement card's inline sparkline. */
    public record SparklineSeries(String colour, String points) { }

    /** One recorded measurement value in the horizontal history strip. */
    public record MeasurementEntry(
            int id,
            String value,
            String observed,
            String monthsLabel,
            String monthsTitle,
            String comment,
            String enteredBy,
            String indicatorColour,
            String indicatorLabel,
            String sourceLabUrl) { }

    /** One recorded prevention entry in the horizontal history strip. */
    public record PreventionEntry(
            String id,
            String displayLabel,
            String preventionDate,
            String indicatorStyle,
            boolean abnormal,
            String enteredBy,
            String comment,
            String popupUrl) { }

    /** Completed eForm row in the toolkit panel. */
    public record CompletedEform(
            String formName,
            String formSubject,
            String formDate,
            String popupUrl,
            String windowName) { }

    /** New eForm template row in the toolkit panel. */
    public record EformTemplate(String formName, String formSubject, String popupUrl) { }

    /** Non-sensitive configuration passed to {@code carlosHealthTracker.js}. */
    public record Settings(
            String contextPath,
            String demographicNo,
            String template,
            String trackerRoute,
            String deleteUrl,
            boolean canWriteFlowsheet,
            boolean undiagnosedFlowsheetInUse,
            List<String> overdueMeasures) {

        public Settings {
            overdueMeasures = List.copyOf(overdueMeasures);
        }
    }
}
