/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/InteractionDisplay.jsp}.
 *
 * @param unavailable boolean {@code true} when the CARLOS Rx interaction service returned no list for multiple staged drugs
 * @param incomplete boolean {@code true} when the classic Rx interaction check did not finish completely
 * @param rows List of interaction rows ready for rendering
 * @since 2027-01-01
 */
public record InteractionDisplayViewModel(
        boolean unavailable,
        boolean incomplete,
        List<InteractionRow> rows) {

    private static final Map<String, String> EFFECTS = Map.of(
            "a", "augments (no clinical effect)",
            "A", "augments",
            "i", "inhibits  (no clinical effect)",
            "I", "inhibits",
            "n", "has no effect on",
            "N", "has no effect on");
    private static final Map<String, String> SIGNIFICANCE = Map.of(
            "1", "minor",
            "2", "moderate",
            "3", "major");
    private static final Map<String, String> EVIDENCE = Map.of(
            "P", "poor",
            "F", "fair",
            "G", "good");
    private static final Map<String, String> CSS_CLASSES = Map.of(
            "1", "rx-interaction-minor",
            "2", "rx-interaction-moderate",
            "3", "rx-interaction-major");

    public InteractionDisplayViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * Returns an empty interaction view model when no authorized workspace bean is present.
     *
     * @return InteractionDisplayViewModel empty instance
     */
    public static InteractionDisplayViewModel empty() {
        return new InteractionDisplayViewModel(false, false, List.of());
    }

    /**
     * Builds the classic Rx view model from an {@link RxSessionBean.InteractionCheck}.
     *
     * @param check RxSessionBean.InteractionCheck interaction result, or {@code null}
     * @return InteractionDisplayViewModel ready for JSTL rendering
     */
    public static InteractionDisplayViewModel fromCheck(RxSessionBean.InteractionCheck check) {
        if (check == null) {
            return empty();
        }
        List<InteractionRow> items = new ArrayList<>();
        if (check.warnings() != null) {
            for (RxDrugData.Interaction interaction : check.warnings()) {
                if (interaction == null) {
                    continue;
                }
                items.add(new InteractionRow(
                        drugLabel(interaction.affectingdrug, interaction.affectingatc),
                        effectLabel(interaction.effect),
                        drugLabel(interaction.affecteddrug, interaction.affectedatc),
                        significanceLabel(interaction.significance),
                        evidenceLabel(interaction.evidence),
                        interaction.comment,
                        severityClass(interaction.significance)));
            }
        }
        return new InteractionDisplayViewModel(false, check.incomplete(), items);
    }

    /**
     * Builds the CARLOS Rx view model from a raw interaction array and stash count.
     *
     * @param interactions RxDrugData.Interaction array, or {@code null} when unavailable
     * @param stashSize int number of staged prescriptions
     * @return InteractionDisplayViewModel ready for JSTL rendering
     */
    public static InteractionDisplayViewModel fromArray(RxDrugData.Interaction[] interactions, int stashSize) {
        if (interactions == null || interactions.length == 0) {
            return new InteractionDisplayViewModel(interactions == null && stashSize > 1, false, List.of());
        }
        List<InteractionRow> items = new ArrayList<>(interactions.length);
        for (RxDrugData.Interaction interaction : interactions) {
            if (interaction == null) {
                continue;
            }
            items.add(new InteractionRow(
                    interaction.affectingdrug,
                    effectLabel(interaction.effect),
                    interaction.affecteddrug,
                    significanceLabel(interaction.significance),
                    evidenceLabel(interaction.evidence),
                    interaction.comment,
                    severityClass(interaction.significance)));
        }
        return new InteractionDisplayViewModel(false, false, items);
    }

    private static String drugLabel(String name, String atc) {
        if (name != null && !name.isBlank()) {
            return name;
        }
        return atc != null && !atc.isBlank() ? atc : "another drug";
    }

    private static String effectLabel(String code) {
        return EFFECTS.getOrDefault(Objects.toString(code, ""), "unknown effect on");
    }

    private static String significanceLabel(String code) {
        return SIGNIFICANCE.getOrDefault(Objects.toString(code, ""), "unknown");
    }

    private static String evidenceLabel(String code) {
        return EVIDENCE.getOrDefault(Objects.toString(code, ""), "unknown");
    }

    private static String severityClass(String code) {
        return CSS_CLASSES.getOrDefault(Objects.toString(code, ""), "rx-interaction-unknown");
    }

    /**
     * Display representation of one drug interaction alert.
     *
     * @param affectingDrug String affecting drug name or ATC label
     * @param effectLabel String human-readable interaction effect label
     * @param affectedDrug String affected drug name or ATC label
     * @param significanceLabel String significance label
     * @param evidenceLabel String evidence grade label
     * @param comment String DrugRef interaction comment text
     * @param severityClass String CSS class matching the significance colour
     */
    public record InteractionRow(
            String affectingDrug,
            String effectLabel,
            String affectedDrug,
            String significanceLabel,
            String evidenceLabel,
            String comment,
            String severityClass) {
    }
}
