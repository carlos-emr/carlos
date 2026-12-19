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
package io.github.carlos_emr.carlos.form.structured.row;

import io.github.carlos_emr.carlos.form.LastVisitedPageResolver;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.row.NativeRowForm.Column;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Compiled SQL contracts for single-row visit grids. Questionnaire data never supplies SQL
 * identifiers. The older three-guide print has two sets of fields in the same physical row.
 */
enum NativeVisitTable {
    ORIGINAL("Rourke", "2000", 3, originalColumns()),
    FOUR_GUIDE("Rourke2006", "2006", 4, fourGuideColumns());

    private static final String FORM_EDITED = "formEdited";
    private static final String PATIENT_NAME = "c_pName";
    private static final String BIRTH_DATE = "c_birthDate";

    final String formClass;
    final String edition;
    final String entry;
    final int pageCount;
    final NativeRowStore.Schema schema;
    final List<String> routes;
    final List<String> pages;
    final List<String> alternate;
    private static final Set<String> LEGACY_SINGLE_LINES = Set.of(
            "p1_development1m", "p1_development1w", "p1_development2m", "p1_development2w",
            "p1_educationAdvice1m", "p1_educationAdvice1w", "p1_educationAdvice2m", "p1_educationAdvice2w",
            "p1_immunization1m", "p1_immunization1w", "p1_immunization2m", "p1_immunization2w",
            "p1_nutrition1m", "p1_nutrition1w", "p1_nutrition2m", "p1_nutrition2w",
            "p1_physical1m", "p1_physical1w", "p1_physical2m", "p1_physical2w",
            "p1_problems1m", "p1_problems1w", "p1_problems2m", "p1_problems2w",
            "p2_development12m", "p2_development4m", "p2_development6m", "p2_development9m",
            "p2_educationAdvice12m", "p2_educationAdvice4m", "p2_educationAdvice6m", "p2_educationAdvice9m",
            "p2_immunization12m", "p2_immunization4m", "p2_immunization6m", "p2_immunization9m",
            "p2_nutrition12m", "p2_nutrition4m", "p2_nutrition6m", "p2_nutrition9m",
            "p2_physical12m", "p2_physical4m", "p2_physical6m", "p2_physical9m",
            "p2_problems12m", "p2_problems4m", "p2_problems6m", "p2_problems9m",
            "p3_development18m", "p3_development2y", "p3_development3y", "p3_development4y",
            "p3_development5y", "p3_educationAdvice18m", "p3_educationAdvice2y", "p3_educationAdvice4y",
            "p3_immunization18m", "p3_immunization2y", "p3_immunization4y", "p3_nutrition18m",
            "p3_nutrition2y", "p3_nutrition4y", "p3_physical18m", "p3_physical2y",
            "p3_physical4y", "p3_problems18m", "p3_problems2y", "p3_problems4y");
    private static final Set<String> ALTERNATE_ONLY = Set.of(
            "p1_acetaminophen1m", "p1_acetaminophen2m", "p1_hepB1m", "p1_hepB1w", "p1_hib2m",
            "p1_immuniz1m", "p1_polio2m", "p2_hepB6m", "p2_hib4m", "p2_hib6m",
            "p2_mmr12m", "p2_polio4m", "p2_polio6m", "p2_tbSkin9m", "p2_varicella12m",
            "p3_hib18m", "p3_mmr4y", "p3_polio18m", "p3_polio4y");

    NativeVisitTable(String formClass, String edition, int count, Map<String, Column> columns) {
        this.formClass = formClass;
        this.edition = edition;
        this.pageCount = count;
        String table = "form" + formClass;
        this.entry = table.toLowerCase(Locale.ROOT);
        this.schema = new NativeRowStore.Schema(table, "ID", columns, columns.values().stream()
                .filter(c -> !"ID".equals(c.name()) && !FORM_EDITED.equals(c.name())).toList());
        this.pages = IntStream.rangeClosed(1, count).mapToObj(i -> entry + "p" + i).toList();
        this.alternate = count == 3 ? IntStream.rangeClosed(1, count).mapToObj(i -> entry + i).toList() : List.of();
        var approved = new java.util.ArrayList<>(List.of(entry));
        approved.addAll(pages);
        approved.addAll(alternate);
        this.routes = List.copyOf(approved);
    }

    String page(String marker) {
        String[] registered = routes.stream().skip(1).map(route -> route.substring(entry.length())).toArray(String[]::new);
        return entry + LastVisitedPageResolver.resolve(marker, registered);
    }

    String marker(String view) {
        if (!pages.contains(view) && !alternate.contains(view)) throw new IllegalArgumentException("Not a visit page");
        return view.substring(entry.length());
    }

    boolean visible(String key, boolean numeric) {
        Column column = schema.columns().get(key);
        return column != null && column.kind() != null && (numeric || this != ORIGINAL || !ALTERNATE_ONLY.contains(key));
    }

    private static int pageOf(String key) {
        if ("c_famHistory".equals(key)) return 2;
        return key.startsWith("c_") ? 1 : key.charAt(1) - '0';
    }

    boolean editable(String key, int page, boolean numeric) {
        return visible(key, numeric) && !Set.of(BIRTH_DATE, PATIENT_NAME).contains(key)
                && (pageOf(key) == page || key.startsWith("c_") && pageOf(key) < page && mirrored(key));
    }

    private boolean mirrored(String key) {
        return this == ORIGINAL || Set.of("c_riskFactors", "c_famHistory").contains(key);
    }

    void validate(FormBindings bindings, boolean numeric) throws IOException {
        if (!("rourke-" + edition).equals(bindings.id()) || !edition.equals(bindings.edition())
                || numeric && alternate.isEmpty() || !bindings.actions().equals(List.of(FormBindings.Action.SAVE,
                FormBindings.Action.SAVE_EXIT, FormBindings.Action.EXIT, FormBindings.Action.BROWSER_PRINT))) {
            throw new IOException("Unexpected visit guide");
        }
        var expected = new HashSet<>(schema.columns().keySet());
        expected.removeIf(key -> !visible(key, numeric));
        for (var field : bindings.fields()) {
            validateField(field, numeric, expected);
        }
        if (!expected.isEmpty()) throw new IOException("Missing visit guide fields");
    }

    private void validateField(FormBindings.Field field, boolean numeric, Set<String> expected) throws IOException {
        String key = field.key();
        Column column = schema.columns().get(key);
        if (column == null || !expected.remove(key) || field.page() != pageOf(key)
                || field.kind() != (this == ORIGINAL && !numeric && LEGACY_SINGLE_LINES.contains(key)
                    ? Kind.TEXTAREA : column.kind())) {
            throw new IOException("Invalid visit guide binding");
        }
        boolean date = "date".equals(column.type()) && !BIRTH_DATE.equals(key);
        boolean protectedField = Set.of(PATIENT_NAME, BIRTH_DATE).contains(key) || (date && this == FOUR_GUIDE);
        if (field.readOnly() != protectedField || date != (field.semantics().valueType() == FormBindings.ValueType.DATE)
                || date && (field.semantics().dateOrder() == FormBindings.DateOrder.YEAR_FIRST) != (this == ORIGINAL)
                || (field.kind() == Kind.RADIO && (field.group() == null
                    || !Set.of(field.group() + "Ok", field.group() + "No").contains(key)))) {
            throw new IOException("Inconsistent visit guide semantics");
        }
    }

    private static void columns(Map<String, Column> columns, String type, boolean nullable, Kind kind, String names) {
        for (String name : names.split(" ")) {
            if (columns.put(name, new Column(name, type, nullable, kind)) != null) {
                throw new IllegalStateException("Duplicate physical column");
            }
        }
    }

    private static Map<String, Column> originalColumns() {
        var result = new LinkedHashMap<String, Column>();
        columns(result, Column.INT_10, false, null,
                "ID");
        columns(result, Column.INT_10, true, null,
                "demographic_no provider_no");
        columns(result, "date", true, null,
                "formCreated");
        columns(result, Column.TIMESTAMP, false, null,
                FORM_EDITED);
        columns(result, Column.fixedChar(3), true, null,
                "c_lastVisited");
        columns(result, Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "c_birthRemarks c_riskFactors p1_pConcern1w p1_pConcern2w p1_pConcern1m p1_pConcern2m"
                + " p2_pConcern4m p2_pConcern6m p2_pConcern9m p2_pConcern12m p3_pConcern18m p3_pConcern2y"
                + " p3_pConcern4y");
        columns(result, "text", true, Kind.TEXT,
                "c_pName c_length c_headCirc c_birthWeight c_dischargeWeight p1_ht1w p1_wt1w p1_hc1w p1_ht2w"
                + " p1_wt2w p1_hc2w p1_ht1m p1_wt1m p1_hc1m p1_ht2m p1_wt2m p1_hc2m p1_nutrition1w p1_nutrition2w"
                + " p1_nutrition1m p1_nutrition2m p1_educationAdvice1w p1_educationAdvice2w p1_educationAdvice1m"
                + " p1_educationAdvice2m p1_development1w p1_development2w p1_development1m p1_development2m"
                + " p1_physical1w p1_physical2w p1_physical1m p1_physical2m p1_problems1w p1_problems2w"
                + " p1_problems1m p1_problems2m p1_immunization1w p1_immunization2w p1_immunization1m"
                + " p1_immunization2m p1_signature1w p1_signature2w p1_signature1m p1_signature2m p2_ht4m p2_wt4m"
                + " p2_hc4m p2_ht6m p2_wt6m p2_hc6m p2_ht9m p2_wt9m p2_hc9m p2_ht12m p2_wt12m p2_hc12m"
                + " p2_nutrition4m p2_nutrition6m p2_nutrition9m p2_nutrition12m p2_educationAdvice4m"
                + " p2_educationAdvice6m p2_educationAdvice9m p2_educationAdvice12m p2_development4m"
                + " p2_development6m p2_development9m p2_development12m p2_physical4m p2_physical6m p2_physical9m"
                + " p2_physical12m p2_problems4m p2_problems6m p2_problems9m p2_problems12m p2_immunization4m"
                + " p2_immunization6m p2_immunization9m p2_immunization12m p2_signature4m p2_signature6m"
                + " p2_signature9m p2_signature12m p3_ht18m p3_wt18m p3_hc18m p3_ht2y p3_wt2y p3_ht4y p3_wt4y"
                + " p3_nutrition18m p3_nutrition2y p3_nutrition4y p3_educationAdvice18m p3_educationAdvice2y"
                + " p3_educationAdvice4y p3_development18m p3_development2y p3_development3y p3_development4y"
                + " p3_development5y p3_physical18m p3_physical2y p3_physical4y p3_problems18m p3_problems2y"
                + " p3_problems4y p3_immunization18m p3_immunization2y p3_immunization4y p3_signature18m"
                + " p3_signature2y p3_signature4y");
        columns(result, "date", true, Kind.TEXT,
                "c_birthDate p1_date1w p1_date2w p1_date1m p1_date2m p2_date4m p2_date6m p2_date9m p2_date12m"
                + " p3_date18m p3_date2y p3_date4y");
        columns(result, Column.TINYINT_1, true, Kind.CHECKBOX,
                "p1_breastFeeding1w p1_formulaFeeding1w p1_stoolUrine1w p1_breastFeeding2w p1_formulaFeeding2w"
                + " p1_stoolUrine2w p1_breastFeeding1m p1_formulaFeeding1m p1_stoolUrine1m p1_breastFeeding2m"
                + " p1_formulaFeeding2m p1_carSeat1w p1_cribSafety1w p1_sleeping1w p1_sooth1w p1_bonding1w"
                + " p1_fatigue1w p1_siblings1w p1_family1w p1_homeVisit1w p1_sleepPos1w p1_temp1w p1_smoke1w"
                + " p1_carSeat2w p1_cribSafety2w p1_sleeping2w p1_sooth2w p1_bonding2w p1_fatigue2w p1_family2w"
                + " p1_siblings2w p1_homeVisit2w p1_sleepPos2w p1_temp2w p1_smoke2w p1_carbonMonoxide1m"
                + " p1_sleepwear1m p1_hotWater1m p1_toys1m p1_crying1m p1_sooth1m p1_interaction1m p1_supports1m"
                + " p1_falls2m p1_toys2m p1_crying2m p1_sooth2m p1_interaction2m p1_stress2m p1_fever2m"
                + " p1_focusGaze1m p1_startles1m p1_sucks1m p1_noParentsConcerns1m p1_followMoves2m p1_sounds2m"
                + " p1_headUp2m p1_cuddled2m p1_noParentConcerns2m p1_skin1w p1_fontanelles1w p1_eyes1w p1_ears1w"
                + " p1_heartLungs1w p1_umbilicus1w p1_femoralPulses1w p1_hips1w p1_testicles1w p1_maleUrinary1w"
                + " p1_skin2w p1_fontanelles2w p1_eyes2w p1_ears2w p1_heartLungs2w p1_umbilicus2w"
                + " p1_femoralPulses2w p1_hips2w p1_testicles2w p1_maleUrinary2w p1_fontanelles1m p1_eyes1m"
                + " p1_cover1m p1_hearing1m p1_heart1m p1_hips1m p1_fontanelles2m p1_eyes2m p1_cover2m"
                + " p1_hearing2m p1_heart2m p1_hips2m p1_pkuThyroid1w p1_hemoScreen1w p1_hepB1w p1_immuniz1m"
                + " p1_acetaminophen1m p1_hepB1m p1_acetaminophen2m p1_hib2m p1_polio2m p2_breastFeeding4m"
                + " p2_formulaFeeding4m p2_cereal4m p2_breastFeeding6m p2_formulaFeeding6m p2_bottle6m"
                + " p2_vegFruit6m p2_egg6m p2_choking6m p2_breastFeeding9m p2_formulaFeeding9m p2_bottle9m"
                + " p2_meat9m p2_milk9m p2_egg9m p2_choking9m p2_milk12m p2_bottle12m p2_appetite12m p2_carSeat4m"
                + " p2_stairs4m p2_bath4m p2_sleeping4m p2_parent4m p2_childCare4m p2_family4m p2_teething4m"
                + " p2_poison6m p2_electric6m p2_sleeping6m p2_parent6m p2_childCare6m p2_childProof9m"
                + " p2_separation9m p2_sleeping9m p2_dayCare9m p2_homeVisit9m p2_smoke9m p2_poison12m"
                + " p2_electric12m p2_carbon12m p2_hotWater12m p2_sleeping12m p2_parent12m p2_teething12m"
                + " p2_turnHead4m p2_laugh4m p2_headSteady4m p2_grasp4m p2_concern4m p2_follow6m p2_respond6m"
                + " p2_babbles6m p2_rolls6m p2_sits6m p2_mouth6m p2_concern6m p2_looks9m p2_babbles9m p2_sits9m"
                + " p2_stands9m p2_opposes9m p2_reaches9m p2_noParentsConcerns9m p2_understands12m p2_chatters12m"
                + " p2_crawls12m p2_pulls12m p2_emotions12m p2_noParentConcerns12m p2_eyes4m p2_cover4m"
                + " p2_hearing4m p2_babbling4m p2_hips4m p2_fontanelles6m p2_eyes6m p2_cover6m p2_hearing6m"
                + " p2_hips6m p2_eyes9m p2_cover9m p2_hearing9m p2_eyes12m p2_cover12m p2_hearing12m p2_hips12m"
                + " p2_tb6m p2_antiHbs9m p2_hgb9m p2_hgb12m p2_serum12m p2_hib4m p2_polio4m p2_hib6m p2_polio6m"
                + " p2_hepB6m p2_tbSkin9m p2_mmr12m p2_varicella12m p3_bottle18m p3_milk2y p3_food2y p3_milk4y"
                + " p3_food4y p3_bath18m p3_choking18m p3_temperment18m p3_limit18m p3_social18m p3_dental18m"
                + " p3_toilet18m p3_bike2y p3_matches2y p3_carbon2y p3_parent2y p3_social2y p3_dayCare2y"
                + " p3_dental2y p3_toilet2y p3_bike4y p3_matches4y p3_carbon4y p3_water4y p3_social4y p3_dental4y"
                + " p3_school4y p3_points18m p3_words18m p3_picks18m p3_walks18m p3_stacks18m p3_affection18m"
                + " p3_showParents18m p3_looks18m p3_noParentsConcerns18m p3_word2y p3_sentence2y p3_run2y"
                + " p3_container2y p3_copies2y p3_skills2y p3_noParentsConcerns2y p3_understands3y p3_twists3y"
                + " p3_turnPages3y p3_share3y p3_listens3y p3_noParentsConcerns3y p3_understands4y p3_questions4y"
                + " p3_oneFoot4y p3_draws4y p3_toilet4y p3_comfort4y p3_noParentsConcerns4y p3_counts5y"
                + " p3_speaks5y p3_ball5y p3_hops5y p3_shares5y p3_alone5y p3_separate5y p3_noParentsConcerns5y"
                + " p3_eyes18m p3_cover18m p3_hearing18m p3_visual2y p3_cover2y p3_hearing2y p3_visual4y"
                + " p3_cover4y p3_hearing4y p3_blood4y p3_serum2y p3_hib18m p3_polio18m p3_mmr4y p3_polio4y");
        return result;
    }

    private static Map<String, Column> fourGuideColumns() {
        var result = new LinkedHashMap<String, Column>();
        columns(result, Column.INT_10, false, null,
                "ID");
        columns(result, Column.INT_10, true, null,
                "demographic_no provider_no");
        columns(result, "date", true, null,
                "formCreated");
        columns(result, Column.TIMESTAMP, false, null,
                FORM_EDITED);
        columns(result, Column.fixedChar(3), true, null,
                "c_lastVisited");
        columns(result, Column.MEDIUMTEXT, true, Kind.TEXTAREA,
                "c_birthRemarks c_riskFactors c_famHistory p1_pConcern1w p1_pConcern2w p1_pConcern1m"
                + " p1_development1w p1_development2w p1_development1m p1_problems1w p1_problems2w p1_problems1m"
                + " p2_pConcern2m p2_pConcern4m p2_pConcern6m p2_nutrition2m p2_nutrition4m p2_development2m"
                + " p2_development4m p2_development6m p2_problems2m p2_problems4m p2_problems6m p3_pConcern9m"
                + " p3_pConcern12m p3_pConcern15m p3_nutrition12m p3_nutrition15m p3_development9m"
                + " p3_development12m p3_problems9m p3_problems12m p3_problems15m p4_pConcern18m p4_pConcern24m"
                + " p4_pConcern48m p4_problems18m p4_problems24m p4_problems48m");
        columns(result, Column.varchar(60), true, Kind.TEXT,
                PATIENT_NAME);
        columns(result, "date", true, Kind.TEXT,
                "c_birthDate p1_date1w p1_date2w p1_date1m p2_date2m p2_date4m p2_date6m p3_date9m p3_date12m"
                + " p3_date15m p4_date18m p4_date24m p4_date48m");
        columns(result, Column.varchar(6), true, Kind.TEXT,
                "c_length c_headCirc");
        columns(result, Column.varchar(7), true, Kind.TEXT,
                "c_birthWeight c_dischargeWeight");
        columns(result, Column.varchar(5), true, Kind.TEXT,
                "p1_ht1w p1_wt1w p1_hc1w p1_ht2w p1_wt2w p1_hc2w p1_ht1m p1_wt1m p1_hc1m p2_ht2m p2_wt2m"
                + " p2_hc2m p2_ht4m p2_wt4m p2_hc4m p2_ht6m p2_wt6m p2_hc6m p3_ht9m p3_wt9m p3_hc9m p3_ht12m"
                + " p3_wt12m p3_hc12m p3_ht15m p3_wt15m p3_hc15m p4_ht18m p4_wt18m p4_hc18m p4_ht24m p4_wt24m"
                + " p4_hc24m p4_ht48m p4_wt48m");
        columns(result, Column.TINYINT_1, true, Kind.CHECKBOX,
                "p1_breastFeeding1w p1_formulaFeeding1w p1_stoolUrine1w p1_breastFeeding2w p1_formulaFeeding2w"
                + " p1_stoolUrine2w p1_breastFeeding1m p1_formulaFeeding1m p1_stoolUrine1m p1_skin1w"
                + " p1_fontanelles1w p1_eyes1w p1_ears1w p1_heartLungs1w p1_umbilicus1w p1_femoralPulses1w"
                + " p1_hips1w p1_muscleTone1w p1_testicles1w p1_maleUrinary1w p1_skin2w p1_fontanelles2w p1_eyes2w"
                + " p1_ears2w p1_heartLungs2w p1_umbilicus2w p1_femoralPulses2w p1_hips2w p1_muscleTone2w"
                + " p1_testicles2w p1_maleUrinary2w p1_fontanelles1m p1_eyes1m p1_corneal1m p1_hearing1m"
                + " p1_heart1m p1_hips1m p1_muscleTone1m p1_pkuThyroid1w p1_hemoScreen1w p1_hepatitisVaccine1w"
                + " p1_hepatitisVaccine1m p2_breastFeeding2m p2_formulaFeeding2m p2_breastFeeding4m"
                + " p2_formulaFeeding4m p2_breastFeeding6m p2_formulaFeeding6m p2_bottle6m p2_liquids6m p2_iron6m"
                + " p2_vegFruit6m p2_egg6m p2_choking6m p2_fontanelles2m p2_eyes2m p2_corneal2m p2_hearing2m"
                + " p2_heart2m p2_hips2m p2_muscleTone2m p2_eyes4m p2_corneal4m p2_hearing4m p2_hips4m"
                + " p2_muscleTone4m p2_fontanelles6m p2_eyes6m p2_corneal6m p2_hearing6m p2_hips6m p2_muscleTone6m"
                + " p2_tb6m p2_hepatitisVaccine6m p3_breastFeeding9m p3_formulaFeeding9m p3_bottle9m p3_liquids9m"
                + " p3_cereal9m p3_introCowMilk9m p3_egg9m p3_choking9m p3_breastFeeding12m p3_homoMilk12m"
                + " p3_cup12m p3_appetite12m p3_choking12m p3_breastFeeding15m p3_homoMilk15m p3_choking15m"
                + " p3_cup15m p3_eyes9m p3_corneal9m p3_hearing9m p3_hips9m p3_eyes12m p3_corneal12m p3_hearing12m"
                + " p3_tonsil12m p3_hips12m p3_eyes15m p3_corneal15m p3_hearing15m p3_tonsil15m p3_hips15m"
                + " p3_antiHB9m p3_hemoglobin9m p3_hemoglobin12m p4_breastFeeding18m p4_homoMilk p4_bottle18m"
                + " p4_homo2percent24m p4_lowerfatdiet24m p4_foodguide24m p4_2pMilk48m p4_foodguide48m p4_eyes18m"
                + " p4_corneal18m p4_hearing18m p4_tonsil18m p4_bloodpressure24m p4_eyes24m p4_corneal24m"
                + " p4_hearing24m p4_tonsil24m p4_bloodpressure48m p4_eyes48m p4_corneal48m p4_hearing48m"
                + " p4_tonsil48m");
        columns(result, Column.varchar(250), true, null,
                "p1_nutrition1w p1_nutrition2w p1_nutrition1m");
        columns(result, Column.TINYINT_1, true, Kind.RADIO,
                "p1_carSeatOk p1_carSeatNo p1_sleepPosOk p1_sleepPosNo p1_cribSafetyOk p1_cribSafetyNo"
                + " p1_firearmSafetyOk p1_firearmSafetyNo p1_smokeSafetyOk p1_smokeSafetyNo p1_hotWaterOk"
                + " p1_hotWaterNo p1_safeToysOk p1_safeToysNo p1_sleepCryOk p1_sleepCryNo p1_soothabilityOk"
                + " p1_soothabilityNo p1_homeVisitOk p1_homeVisitNo p1_bondingOk p1_bondingNo p1_pFatigueOk"
                + " p1_pFatigueNo p1_famConflictOk p1_famConflictNo p1_siblingsOk p1_siblingsNo p1_2ndSmokeOk"
                + " p1_2ndSmokeNo p1_altMedOk p1_altMedNo p1_pacifierOk p1_pacifierNo p1_feverOk p1_feverNo"
                + " p1_tmpControlOk p1_tmpControlNo p1_sunExposureOk p1_sunExposureNo p1_focusGaze1mOk"
                + " p1_focusGaze1mNo p1_startles1mOk p1_startles1mNo p1_sucks1mOk p1_sucks1mNo"
                + " p1_noParentsConcerns1mOk p1_noParentsConcerns1mNo p2_carSeatOk p2_carSeatNo p2_sleepPosOk"
                + " p2_sleepPosNo p2_poisonsOk p2_poisonsNo p2_firearmSafetyOk p2_firearmSafetyNo p2_electricOk"
                + " p2_electricNo p2_smokeSafetyOk p2_smokeSafetyNo p2_hotWaterOk p2_hotWaterNo p2_fallsOk"
                + " p2_fallsNo p2_safeToysOk p2_safeToysNo p2_sleepCryOk p2_sleepCryNo p2_soothabilityOk"
                + " p2_soothabilityNo p2_homeVisitOk p2_homeVisitNo p2_bondingOk p2_bondingNo p2_pFatigueOk"
                + " p2_pFatigueNo p2_famConflictOk p2_famConflictNo p2_siblingsOk p2_siblingsNo p2_childCareOk"
                + " p2_childCareNo p2_2ndSmokeOk p2_2ndSmokeNo p2_teethingOk p2_teethingNo p2_altMedOk p2_altMedNo"
                + " p2_pacifierOk p2_pacifierNo p2_tmpControlOk p2_tmpControlNo p2_feverOk p2_feverNo"
                + " p2_sunExposureOk p2_sunExposureNo p2_pesticidesOk p2_pesticidesNo p2_eyesOk p2_eyesNo"
                + " p2_soundsOk p2_soundsNo p2_headUpOk p2_headUpNo p2_cuddledOk p2_cuddledNo p2_smilesOk"
                + " p2_smilesNo p2_noParentsConcerns2mOk p2_noParentsConcerns2mNo p2_turnsHeadOk p2_turnsHeadNo"
                + " p2_laughsOk p2_laughsNo p2_headSteadyOk p2_headSteadyNo p2_graspOk p2_graspNo"
                + " p2_noParentsConcerns4mOk p2_noParentsConcerns4mNo p2_movingObjOk p2_movingObjNo p2_looksOk"
                + " p2_looksNo p2_babblesOk p2_babblesNo p2_rollsOk p2_rollsNo p2_sitsOk p2_sitsNo"
                + " p2_handToMouthOk p2_handToMouthNo p2_noParentsConcerns6mOk p2_noParentsConcerns6mNo"
                + " p3_carSeatOk p3_carSeatNo p3_poisonsOk p3_poisonsNo p3_firearmSafetyOk p3_firearmSafetyNo"
                + " p3_smokeSafetyOk p3_smokeSafetyNo p3_hotWaterOk p3_hotWaterNo p3_electricOk p3_electricNo"
                + " p3_fallsOk p3_fallsNo p3_safeToysOk p3_safeToysNo p3_sleepCryOk p3_sleepCryNo"
                + " p3_soothabilityOk p3_soothabilityNo p3_homeVisitOk p3_homeVisitNo p3_parentingOk"
                + " p3_parentingNo p3_pFatigueOk p3_pFatigueNo p3_famConflictOk p3_famConflictNo p3_siblingsOk"
                + " p3_siblingsNo p3_childCareOk p3_childCareNo p3_2ndSmokeOk p3_2ndSmokeNo p3_teethingOk"
                + " p3_teethingNo p3_altMedOk p3_altMedNo p3_pacifierOk p3_pacifierNo p3_feverOk p3_feverNo"
                + " p3_activeOk p3_activeNo p3_readingOk p3_readingNo p3_footwearOk p3_footwearNo p3_sunExposureOk"
                + " p3_sunExposureNo p3_checkSerumOk p3_checkSerumNo p3_pesticidesOk p3_pesticidesNo"
                + " p3_hiddenToyOk p3_hiddenToyNo p3_soundsOk p3_soundsNo p3_makeSoundsOk p3_makeSoundsNo"
                + " p3_sitsOk p3_sitsNo p3_standsOk p3_standsNo p3_thumbOk p3_thumbNo p3_pickedupOk p3_pickedupNo"
                + " p3_noParentsConcerns9mOk p3_noParentsConcerns9mNo p3_respondsOk p3_respondsNo"
                + " p3_simpleRequestsOk p3_simpleRequestsNo p3_chattersOk p3_chattersNo p3_shufflesOk"
                + " p3_shufflesNo p3_pull2standOk p3_pull2standNo p3_emotionsOk p3_emotionsNo"
                + " p3_noParentsConcerns12mOk p3_noParentsConcerns12mNo p3_says2wordsOk p3_says2wordsNo"
                + " p3_reachesOk p3_reachesNo p3_fingerFoodsOk p3_fingerFoodsNo p3_crawlsStairsOk"
                + " p3_crawlsStairsNo p3_squatsOk p3_squatsNo p3_tieShoesOk p3_tieShoesNo p3_stacks2blocksOk"
                + " p3_stacks2blocksNo p3_howToReactOk p3_howToReactNo p3_noParentsConcerns15mOk"
                + " p3_noParentsConcerns15mNo p4_carSeat18mOk p4_carSeat18mNo p4_bathSafetyOk p4_bathSafetyNo"
                + " p4_safeToysOk p4_safeToysNo p4_parentChild18mOk p4_parentChild18mNo p4_discipline18mOk"
                + " p4_discipline18mNo p4_pFatigue18mOk p4_pFatigue18mNo p4_highRisk18mOk p4_highRisk18mNo"
                + " p4_socializing18mOk p4_socializing18mNo p4_dentalCareOk p4_dentalCareNo p4_toiletLearning18mOk"
                + " p4_toiletLearning18mNo p4_carSeat24mOk p4_carSeat24mNo p4_bikeHelmetsOk p4_bikeHelmetsNo"
                + " p4_firearmSafetyOk p4_firearmSafetyNo p4_smokeSafetyOk p4_smokeSafetyNo p4_matchesOk"
                + " p4_matchesNo p4_waterSafetyOk p4_waterSafetyNo p4_parentChild24mOk p4_parentChild24mNo"
                + " p4_discipline24mOk p4_discipline24mNo p4_highRisk24mOk p4_highRisk24mNo p4_pFatigue24mOk"
                + " p4_pFatigue24mNo p4_famConflictOk p4_famConflictNo p4_siblingsOk p4_siblingsNo p4_2ndSmokeOk"
                + " p4_2ndSmokeNo p4_dentalCleaningOk p4_dentalCleaningNo p4_altMedOk p4_altMedNo"
                + " p4_toiletLearning24mOk p4_toiletLearning24mNo p4_activeOk p4_activeNo p4_socializing24mOk"
                + " p4_socializing24mNo p4_readingOk p4_readingNo p4_dayCareOk p4_dayCareNo p4_sunExposureOk"
                + " p4_sunExposureNo p4_pesticidesOk p4_pesticidesNo p4_checkSerumOk p4_checkSerumNo"
                + " p4_manageableOk p4_manageableNo p4_soothabilityOk p4_soothabilityNo p4_comfortOk p4_comfortNo"
                + " p4_pointsOk p4_pointsNo p4_getAttnOk p4_getAttnNo p4_pretendPlayOk p4_pretendPlayNo"
                + " p4_recsNameOk p4_recsNameNo p4_initSpeechOk p4_initSpeechNo p4_3consonantsOk p4_3consonantsNo"
                + " p4_walksbackOk p4_walksbackNo p4_feedsSelfOk p4_feedsSelfNo p4_removesHatOk p4_removesHatNo"
                + " p4_noParentsConcerns18mOk p4_noParentsConcerns18mNo p4_newWordsOk p4_newWordsNo"
                + " p4_2wSentenceOk p4_2wSentenceNo p4_runsOk p4_runsNo p4_smallContainerOk p4_smallContainerNo"
                + " p4_copiesActionsOk p4_copiesActionsNo p4_newSkillsOk p4_newSkillsNo p4_noParentsConcerns24mOk"
                + " p4_noParentsConcerns24mNo p4_3directionsOk p4_3directionsNo p4_asksQuestionsOk"
                + " p4_asksQuestionsNo p4_stands1footOk p4_stands1footNo p4_drawsOk p4_drawsNo p4_toiletTrainedOk"
                + " p4_toiletTrainedNo p4_tries2comfortOk p4_tries2comfortNo p4_noParentsConcerns48mOk"
                + " p4_noParentsConcerns48mNo p4_2directionsOk p4_2directionsNo p4_twistslidsOk p4_twistslidsNo"
                + " p4_turnsPagesOk p4_turnsPagesNo p4_sharesSometimeOk p4_sharesSometimeNo p4_listenMusikOk"
                + " p4_listenMusikNo p4_noParentsConcerns36mOk p4_noParentsConcerns36mNo p4_counts2tenOk"
                + " p4_counts2tenNo p4_speaksClearlyOk p4_speaksClearlyNo p4_throwsCatchesOk p4_throwsCatchesNo"
                + " p4_hops1footOk p4_hops1footNo p4_sharesWillinglyOk p4_sharesWillinglyNo p4_worksAloneOk"
                + " p4_worksAloneNo p4_separatesOk p4_separatesNo p4_noParentsConcerns60mOk"
                + " p4_noParentsConcerns60mNo");
        columns(result, Column.varchar(250), true, Kind.TEXT,
                "p1_signature2w p2_signature2m p2_signature4m p3_signature9m p3_signature12m p3_signature15m"
                + " p4_signature18m p4_signature24m p4_signature48m p1_signature1w p1_signature1m p2_signature6m");
        return result;
    }
}
