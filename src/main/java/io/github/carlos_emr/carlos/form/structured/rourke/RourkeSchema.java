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
package io.github.carlos_emr.carlos.form.structured.rourke;

import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Host-owned identifiers for the existing schema. Neither packages nor requests supply SQL. */
final class RourkeSchema {
    private RourkeSchema() {}

    static final String FORM = "Rourke2017";
    static final String TABLE = "formRourke2017";
    static final String VIEW = "formrourke2017complete";
    static final Set<String> NOTES = Set.of("p3_immunization", "p4_immunization");
    static final Set<String> HIDDEN = Set.of("ID", "provider_no", "demographic_no", "formCreated",
            "formEdited", "c_lastVisited", "c_riskFactors", "c_male", "c_female");
    static final Set<String> LOCKED = Set.of("c_pName", "c_birthDate");
    static final DateTimeFormatter DISPLAY_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.ROOT);
    private static final DateTimeFormatter INPUT = DateTimeFormatter.ofPattern("d/M/uuuu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    static final Map<String, String> TYPES = columns();

    private static Map<String, String> columns() {
        var types = new LinkedHashMap<String, String>();
        add(types, "int(10)", "ID demographic_no");
        add(types, "varchar(2)", "c_male c_female");
        add(types, "varchar(6)", "provider_no c_length c_headCirc");
        add(types, "date", """
                formCreated c_birthDate start_of_gestation p1_date1w p1_date2w p1_date1m p2_date2m
                p2_date4m p2_date6m p3_date9m p3_date12m p3_date15m p4_date18m p4_date24m p4_date48m""");
        add(types, "timestamp", "formEdited");
        add(types, "char(3)", "c_lastVisited c_fsa");
        add(types, "text", """
                c_birthRemarks c_riskFactors c_famHistory p1_pConcern1w p1_pConcern2w p1_pConcern1m
                p1_development1w p1_development2w p1_development1m p1_problems1w p1_problems2w
                p1_problems1m p2_pConcern2m p2_pConcern4m p2_pConcern6m p2_nutrition2m p2_nutrition4m
                p2_development2m p2_development4m p2_development6m p2_problems2m p2_problems4m
                p2_problems6m p3_pConcern9m p3_pConcern12m p3_pConcern15m p3_nutrition12m
                p3_nutrition15m p3_development9m p3_development12m p3_development15m p3_problems9m
                p3_problems12m p3_problems15m p4_pConcern18m p4_pConcern24m p4_pConcern48m
                p4_problems18m p4_problems24m p4_problems48m p1_pNutrition1w p1_pNutrition2w
                p1_pNutrition1m p1_education1w p1_education2w p1_education1m p1_pPhysical1w
                p1_pPhysical2w p1_pPhysical1m p1_immunization1w p1_immunization2w p1_immunization1m
                p2_nutrition6m p2_education2m p2_education4m p2_education6m p2_physical2m p2_physical4m
                p2_physical6m p2_immunization6m p3_nutrition9m p3_education9m p3_education12m
                p3_education15m p3_physical9m p3_physical12m p3_physical15m p4_nutrition18m
                p4_nutrition24m p4_nutrition48m p4_education18m p4_education24m p4_education48m
                p4_development18m p4_development24m p4_development48m p4_development36m
                p4_development60m p4_physical18m p4_physical24m p4_physical48m p4_nippisingattained""");
        add(types, "varchar(60)", "c_pName");
        add(types, "varchar(7)", "c_birthWeight c_dischargeWeight");
        add(types, "int(11)", "c_APGAR1min c_APGAR5min");
        add(types, "varchar(5)", """
                p1_ht1w p1_wt1w p1_hc1w p1_ht2w p1_wt2w p1_hc2w p1_ht1m p1_wt1m p1_hc1m p2_ht2m p2_wt2m
                p2_hc2m p2_ht4m p2_wt4m p2_hc4m p2_ht6m p2_wt6m p2_hc6m p3_ht9m p3_wt9m p3_hc9m p3_ht12m
                p3_wt12m p3_hc12m p3_ht15m p3_wt15m p3_hc15m p4_ht18m p4_wt18m p4_hc18m p4_ht24m
                p4_wt24m p4_hc24m p4_ht48m p4_bmi24m p4_wt48m""");
        add(types, "varchar(250)", """
                p1_signature2w p2_signature2m p2_signature4m p3_signature9m p3_signature12m
                p3_signature15m p4_signature18m p4_signature24m p4_signature48m p1_signature1w
                p1_signature1m p2_signature6m""");
        add(types, "varchar(10)", "p4_bmi48m");
        return Map.copyOf(types);
    }

    /** The 2020 table widens the base varchar columns and adds two notes and Guide V. */
    static Map<String, String> columns2020() {
        var types = new LinkedHashMap<>(TYPES);
        types.replaceAll((key, type) -> type.startsWith("varchar(") ? "text" : type);
        add(types, "tinyint(1)", "archived");
        add(types, "date", """
                p5_1GiveDtRota p5_1ExpDtRota p5_1GiveDtHib p5_1ExpDtHib p5_1GiveDtPneu p5_1ExpDtPneu p5_1GiveDtMenCon
                p5_1ExpDtMenCon p5_1GiveDtHepa p5_1ExpDtHepa p5_1GiveDtMMR p5_1ExpDtMMR p5_1GiveDtVaricella
                p5_1ExpDtVaricella p5_1GiveDtdTapIpv p5_1ExpDtdTapIpv p5_1GiveDtdTap p5_1ExpDtdTap
                p5_1GiveDtInfluenza p5_1ExpDtInfluenza p5_1GiveDtHpv p5_1ExpDtHpv p5_1GiveDtOther p5_1ExpDtOther
                p5_2GiveDtRota p5_2ExpDtRota p5_2GiveDtHib p5_2ExpDtHib p5_2GiveDtPneu p5_2ExpDtPneu p5_2GiveDtMenCon
                p5_2ExpDtMenCon p5_2GiveDtHepa p5_2ExpDtHepa p5_2GiveDtMMR p5_2ExpDtMMR p5_2GiveDtVaricella
                p5_2ExpDtVaricella p5_2GiveDtInfluenza p5_2ExpDtInfluenza p5_2GiveDtHpv p5_2ExpDtHpv p5_3GiveDtRota
                p5_3ExpDtRota p5_3GiveDtHib p5_3ExpDtHib p5_3GiveDtPneu p5_3ExpDtPneu p5_3GiveDtMenCon
                p5_3ExpDtMenCon p5_3GiveDtHepa p5_3ExpDtHepa p5_3GiveDtInfluenza p5_3ExpDtInfluenza p5_3GiveDtHpv
                p5_3ExpDtHpv p5_4GiveDtHib p5_4ExpDtHib p5_4GiveDtPneu p5_4ExpDtPneu""");
        add(types, "text", """
                p5_1InjeRota p5_1LotNRota p5_1InitialRota p5_1CommentsRota p5_1InjeHib p5_1LotNHib p5_1InitialHib
                p5_1CommentsHib p5_1InjePneu p5_1LotNPneu p5_1InitialPneu p5_1CommentsPneu p5_1InjeMenCon
                p5_1LotNMenCon p5_1InitialMenCon p5_1CommentsMenCon p5_1InjeHepa p5_1LotNHepa p5_1InitialHepa
                p5_1CommentsHepa p5_1InjeMMR p5_1LotNMMR p5_1InitialMMR p5_1CommentsMMR p5_1InjeVaricella
                p5_1LotNVaricella p5_1InitialVaricella p5_1CommentsVaricella p5_1InjeDTaPIpv p5_1LotNDTaPIpv
                p5_1InitialDTaPIpv p5_1CommentsDTaPIpv p5_1InjeDTap p5_1LotNDTap p5_1InitialDTap p5_1CommentsDTap
                p5_1NaciInfluenza p5_1InjeInfluenza p5_1LotNInfluenza p5_1InitialInfluenza p5_1CommentsInfluenza
                p5_1InjeHPV p5_1LotNHPV p5_1InitialHPV p5_1CommentsHPV p5_1InjeOther p5_1LotNOther p5_1InitialOther
                p5_1CommentsOther p5_1NaciOther p5_2InjeRota p5_2LotNRota p5_2InitialRota p5_2CommentsRota
                p5_2InjeHib p5_2LotNHib p5_2InitialHib p5_2CommentsHib p5_2InjePneu p5_2LotNPneu p5_2InitialPneu
                p5_2CommentsPneu p5_2InjeMenCon p5_2LotNMenCon p5_2InitialMenCon p5_2CommentsMenCon p5_2InjeHepa
                p5_2LotNHepa p5_2InitialHepa p5_2CommentsHepa p5_2InjeMMR p5_2LotNMMR p5_2InitialMMR p5_2CommentsMMR
                p5_2InjeVaricella p5_2LotNVaricella p5_2InitialVaricella p5_2CommentsVaricella p5_2NaciInfluenza
                p5_2InjeInfluenza p5_2LotNInfluenza p5_2InitialInfluenza p5_2CommentsInfluenza p5_2InjeHPV
                p5_2LotNHPV p5_2InitialHPV p5_2CommentsHPV p5_3InjeRota p5_3LotNRota p5_3InitialRota p5_3CommentsRota
                p5_3InjeHib p5_3LotNHib p5_3InitialHib p5_3CommentsHib p5_3InjePneu p5_3LotNPneu p5_3InitialPneu
                p5_3CommentsPneu p5_3InjeMenCon p5_3LotNMenCon p5_3InitialMenCon p5_3CommentsMenCon p5_3InjeHepa
                p5_3LotNHepa p5_3InitialHepa p5_3CommentsHepa p5_3NaciInfluenza p5_3InjeInfluenza p5_3LotNInfluenza
                p5_3InitialInfluenza p5_3CommentsInfluenza p5_3InjeHPV p5_3LotNHPV p5_3InitialHPV p5_3CommentsHPV
                p5_4InjeHib p5_4LotNHib p5_4InitialHib p5_4CommentsHib p5_4InjePneu p5_4LotNPneu p5_4InitialPneu
                p5_4CommentsPneu p3_immunization p4_immunization""");
        return Map.copyOf(types);
    }

    private static void add(Map<String, String> types, String type, String names) {
        for (String name : names.split("\\s+")) {
            if (types.put(name, type) != null) throw new IllegalStateException("Duplicate native column");
        }
    }

    static String binding(String column) {
        return "start_of_gestation".equals(column) ? "c_startOfGestation" : column;
    }

    static String column(String key) {
        return "c_startOfGestation".equals(key) ? "start_of_gestation" : key;
    }

    static LocalDate parseDate(String value) {
        try {
            return value.contains("/") ? LocalDate.parse(value, INPUT) : LocalDate.parse(value);
        } catch (DateTimeParseException _) {
            throw new IllegalArgumentException("Invalid date in form");
        }
    }

    /** An import can contain zero dates. Keep the original spelling visible for review. */
    static String display(String name, String raw) {
        return display(TYPES, name, raw);
    }

    static String display(Map<String, String> types, String name, String raw) {
        if (raw == null || !"date".equals(types.get(name))) return raw;
        try {
            var date = LocalDate.parse(raw);
            return date.getYear() < 1 ? raw : DISPLAY_DATE.format(date);
        } catch (DateTimeParseException _) {
            return raw;
        }
    }

    static String normalize(String key, String value) {
        return normalize(RourkeEdition.GUIDE_2017, key, value);
    }

    static String normalize(RourkeEdition edition, String key, String value) {
        if (value == null || value.indexOf(0) >= 0 || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
            throw new IllegalArgumentException("Invalid text input");
        }
        String type = edition.noteKeys.contains(key) ? "mediumtext" : edition.types.get(column(key));
        if (type == null || edition.preserved(key)) {
            throw new IllegalArgumentException("Unknown or preserved column");
        }
        if ("date".equals(type)) return normalizedDate(value);
        if ("text".equals(type) || "mediumtext".equals(type)) {
            int limit = "text".equals(type) ? 65535 : 16777215;
            if (value.getBytes(StandardCharsets.UTF_8).length > limit) throw new IllegalArgumentException("Note too long");
        } else {
            checkSingleLine(type, value);
            if (type.startsWith("char(")) return FieldValueRules.withoutFixedPadding(value);
        }
        return value;
    }

    private static String normalizedDate(String value) {
        if (value.isEmpty()) return null;
        var parsed = parseDate(value);
        if (parsed.getYear() < 1000 || parsed.getYear() > 9999) throw new IllegalArgumentException("Invalid year");
        return DISPLAY_DATE.format(parsed);
    }

    private static void checkSingleLine(String type, String value) {
        if (value.contains("\n") || value.contains("\r")) throw new IllegalArgumentException("Single line required");
        if (type.startsWith("varchar(") || type.startsWith("char(")) {
            int limit = Integer.parseInt(type.substring(type.indexOf('(') + 1, type.length() - 1));
            if (value.codePointCount(0, value.length()) > limit) throw new IllegalArgumentException("Value too long");
        }
    }
}
