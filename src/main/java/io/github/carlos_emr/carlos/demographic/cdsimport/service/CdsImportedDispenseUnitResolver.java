/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;

import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao;
import io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.MedicationReceipt;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeBaselineCodec;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowState;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparationSeal;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsPreparedMedicationDefaults;
import io.github.carlos_emr.carlos.demographic.cds.security.CdsNativeBaselineKeys;
import io.github.carlos_emr.carlos.demographic.cdsimport.dto.CdsMedicationNativeDto;
import io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.ConflictingInstructionsException;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;

import org.apache.commons.lang3.StringUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/** Read-only interpretation of recorded dispensing units on CDS-imported medications. */
public final class CdsImportedDispenseUnitResolver {
    public enum State {
        CONFIRMED,
        HISTORICAL_DOSE_COPY,
        UNCONFIRMED;

        public String effectiveUnit(Drug drug) {
            return this == CONFIRMED ? drug.getUnitName() : null;
        }

        public void requireSafeRenewal() {
            if (this == UNCONFIRMED) throw ConflictingInstructionsException.unconfirmedUnit();
        }
    }

    private static final JsonMapper JSON =
            JsonMapper.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .build();
    private static final java.util.regex.Pattern CHECKPOINT_KEY = java.util.regex.Pattern.compile("[0-9a-f]{64}");
    private final Map<Integer, State> states = new HashMap<>();

    private CdsImportedDispenseUnitResolver() {}

    private static boolean needsEvidence(Drug drug) {
        // A later dose-only edit can make a historical copy differ from the current dose unit.
        return drug.getCdsCurrentness() != null && StringUtils.isNotBlank(drug.getUnitName());
    }

    public State state(Drug drug) {
        return states.getOrDefault(drug.getId(), needsEvidence(drug) ? State.UNCONFIRMED : State.CONFIRMED);
    }

    /**
     * Includes archived CDS origins of native renewals. Walk each affected patient's orders in
     * ID order, using creation and archive transitions across the full chart to identify the
     * selected rows' predecessors.
     *
     * @param orders        Collection of selected {@link Drug} orders to inspect
     * @param patientHistory IntFunction returning all chart orders for a patient id
     * @param preparations  CdsImportPreparationDao providing sealed medication receipts
     * @param configuration CdsImportConfigurationService providing baseline verification keys
     * @return CdsImportedDispenseUnitResolver resolved dispensing-unit states
     */
    public static CdsImportedDispenseUnitResolver resolveWithHistory(
            Collection<Drug> orders,
            IntFunction<List<Drug>> patientHistory,
            CdsImportPreparationDao preparations,
            CdsImportConfigurationService configuration) {
        return resolveWithHistory(
                orders,
                patientHistory,
                (patient, targets, rows) ->
                        preparations.forEachMedicationReceipt(patient, targets, rows),
                () -> configuration.nativeBaselineKeys());
    }

    /**
     * Includes archived CDS origins of native renewals using caller-supplied lazy receipt and key
     * providers. Walk each affected patient's orders in ID order, using creation and archive
     * transitions across the full chart to identify the selected rows' predecessors.
     *
     * @param orders        Collection of selected {@link Drug} orders to inspect
     * @param patientHistory IntFunction returning all chart orders for a patient id
     * @param read          ReceiptReader invoked only when an order requires import evidence
     * @param keys          Supplier invoked only when a receipt contains a sealed baseline
     * @return CdsImportedDispenseUnitResolver resolved dispensing-unit states
     */
    public static CdsImportedDispenseUnitResolver resolveWithHistory(
            Collection<Drug> orders,
            IntFunction<List<Drug>> patientHistory,
            ReceiptReader read,
            Supplier<CdsNativeBaselineKeys> keys) {
        Map<Integer, Map<Integer, Drug>> selected = new HashMap<>();
        for (Drug order : orders) {
            if (order.getCdsCurrentness() == null && order.getId() != null && order.getDemographicId() != null
                    && RxUtil.hasUnitName(order.getUnitName())) {
                selected.computeIfAbsent(order.getDemographicId(), ignored -> new HashMap<>()).put(order.getId(), order);
            }
        }
        Map<Integer, CdsMedicationRenewalHistory.Origin> origins = new HashMap<>();
        selected.forEach((patient, targets) -> {
            var chart = new TreeMap<Integer, Drug>();
            int last = Collections.max(targets.keySet());
            for (Drug row : patientHistory.apply(patient)) {
                if (Objects.equals(patient, row.getDemographicId()) && row.getId() != null) {
                    chart.put(row.getId(), row);
                }
            }
            chart.putAll(targets);
            var events = new CdsMedicationRenewalHistory.ArchiveEvents();
            chart.values().forEach(events::observeOrder);
            var history = events.history();
            chart.headMap(last, true).forEach((id, row) -> {
                var origin = history.recordOrder(row);
                if (targets.containsKey(id) && (origin.ambiguous() || origin.source() != null)) origins.put(id, origin);
            });
        });
        var candidates = new ArrayList<>(orders);
        origins.values().forEach(origin -> candidates.addAll(origin.sources()));
        var evidence = resolve(candidates, read, keys);
        origins.forEach((id, origin) -> evidence.states.put(id, renewalState(origin, evidence::state)));
        return evidence;
    }

    /** Looks up the dispensing-unit state of one imported source row. */
    @FunctionalInterface
    public interface SourceState<E extends Exception> {
        State of(Drug source) throws E;
    }

    /**
     * The state a native order takes from the imported rows it may have been renewed from, shared
     * by the import-side reader and CDS export so the two cannot diverge (issue #6480).
     *
     * <p>An order with one identified source takes that source's state; one with no source keeps
     * its own native unit. Competing sources all match the order's product and unit text, so the
     * unit is proven only when every one of them positively confirms it. Agreement on
     * {@link State#HISTORICAL_DOSE_COPY} proves nothing: an order that cannot be tied to one source
     * may equally have been prescribed independently with a genuine unit, so that ambiguity, like
     * any disagreement or a competing set with no nameable source, stays {@link State#UNCONFIRMED}.
     *
     * @param origin  the order's renewal origin from {@link CdsMedicationRenewalHistory}
     * @param sources the state of one candidate source row
     * @return the order's dispensing-unit state
     * @throws E when {@code sources} cannot read a source's evidence
     */
    public static <E extends Exception> State renewalState(CdsMedicationRenewalHistory.Origin origin,
            SourceState<E> sources) throws E {
        if (!origin.ambiguous()) {
            return origin.source() == null ? State.CONFIRMED : sources.of(origin.source());
        }
        var candidates = origin.sources();
        if (candidates.isEmpty()) return State.UNCONFIRMED;
        for (Drug source : candidates) {
            if (sources.of(source) != State.CONFIRMED) return State.UNCONFIRMED;
        }
        return State.CONFIRMED;
    }

    /** Reads sealed medication receipts for one patient's target drug references. */
    @FunctionalInterface
    public interface ReceiptReader {
        void read(int patient, Set<String> targets, Consumer<MedicationReceipt> rows);
    }

    static CdsImportedDispenseUnitResolver resolve(
            Collection<Drug> drugs,
            ReceiptReader read,
            Supplier<CdsNativeBaselineKeys> keys) {
        var result = new CdsImportedDispenseUnitResolver();
        Map<Integer, Map<String, Drug>> patients = new HashMap<>();
        for (Drug drug : drugs) {
            if (needsEvidence(drug) && drug.getId() != null && drug.getDemographicId() != null) {
                patients.computeIfAbsent(drug.getDemographicId(), ignored -> new HashMap<>())
                        .put("drugs/" + drug.getId(), drug);
            }
        }
        patients.forEach(
                (patient, candidates) -> {
                    var uncertain = new HashSet<Integer>();
                    var recorded = new HashMap<Integer, ReceiptIdentity>();
                    read.read(
                            patient,
                            candidates.keySet(),
                            row -> {
                                try {
                                    for (String ref :
                                            CdsNativeBaselineCodec.referenceDigests(
                                                            row.references(), row.targetDigest())
                                                    .keySet()) {
                                        Drug drug = candidates.get(ref);
                                        if (drug == null) continue;
                                        State state = classify(drug, row, keys);
                                        int id = drug.getId();
                                        var receipt = new ReceiptIdentity(row);
                                        var prior = recorded.putIfAbsent(id, receipt);
                                        if (prior != null && (!receipt.isVerifiedReplayOf(prior) || result.states.get(id) != state)) {
                                            uncertain.add(id);
                                        }
                                        result.states.putIfAbsent(id, state);
                                    }
                                } catch (IOException | IllegalArgumentException malformedReceipt) {
                                    // A damaged patient receipt cannot establish which medication
                                    // it represents.
                                    candidates
                                            .values()
                                            .forEach(drug -> uncertain.add(drug.getId()));
                                }
                            });
                    uncertain.forEach(id -> result.states.put(id, State.UNCONFIRMED));
                });
        return result;
    }

    // Replaying a completed unit reuses its checkpoint, references, preparation and sealed baseline.
    // Compare the baseline by digest so a patient read does not retain every medication payload.
    private record ReceiptIdentity(String checkpoint, String preparation, String target, String baseline) {
        ReceiptIdentity(MedicationReceipt row) {
            this(row.checkpointKey(), row.preparationDigest(), row.targetDigest(), row.baseline() == null ? null
                    : org.apache.commons.codec.digest.DigestUtils.sha256Hex(row.baseline()));
        }

        boolean isVerifiedReplayOf(ReceiptIdentity previous) {
            return checkpoint != null && CHECKPOINT_KEY.matcher(checkpoint).matches() && equals(previous);
        }
    }

    private static State classify(
            Drug drug, MedicationReceipt receipt, Supplier<CdsNativeBaselineKeys> keys) {
        if (!CdsMedicationNativeDto.class.getName().equals(receipt.type())
                || receipt.payload() == null
                || receipt.unitSource() == null
                || !receipt.unitSource().equals(receipt.preparedSource())
                || receipt.options() == null
                || receipt.ruleset() == null
                || !CdsPreparationSeal.digest(
                                receipt.type(),
                                receipt.preparedSource(),
                                receipt.options(),
                                receipt.ruleset(),
                                receipt.payload())
                        .equals(receipt.preparationDigest())) return State.UNCONFIRMED;
        try {
            JsonNode source =
                    CdsPreparedMedicationDefaults.apply(JSON.readTree(receipt.payload()))
                            .required("source").requireNonNull();
            String originalDose = text(source, "doseUnit");
            String originalDispense = text(source, "quantityUnit");
            CdsNativeRowState baseline = null;
            if (receipt.baseline() != null) {
                var verified =
                        CdsNativeBaselineCodec.unseal(
                                receipt.baseline(),
                                receipt.references(),
                                receipt.targetDigest(),
                                keys.get());
                baseline =
                        verified.rows().stream()
                                .filter(
                                        row ->
                                                row.table().equals("drugs")
                                                        && row.id().equals(drug.getId().toString()))
                                .findFirst()
                                .orElseThrow(IllegalArgumentException::new);
            }
            return fromVerifiedSource(drug, originalDose, originalDispense, baseline);
        } catch (IOException | IllegalArgumentException malformedPreparation) {
            return State.UNCONFIRMED;
        }
    }

    /** Interprets a unit using the already verified preparation and optional authenticated baseline. */
    public static State fromVerifiedSource(
            Drug drug, String originalDose, String originalDispense, CdsNativeRowState baseline) {
        String stored = drug.getUnitName().strip();
        if (baseline != null && (!matches(baseline, "drugid", drug.getId().toString())
                || !matches(baseline, "demographic_no", drug.getDemographicId().toString()))) {
            return State.UNCONFIRMED;
        }
        boolean changed = baseline != null && !matches(baseline, "unitName", drug.getUnitName())
                && !matches(baseline, "unitName", stored);
        String originalUnit = StringUtils.stripToNull(originalDispense);
        if (originalUnit != null) return stored.equals(originalUnit) || changed ? State.CONFIRMED : State.UNCONFIRMED;
        if (changed) return State.CONFIRMED;
        if (stored.equals(StringUtils.stripToNull(originalDose))) return State.HISTORICAL_DOSE_COPY;
        return baseline != null ? State.CONFIRMED : State.UNCONFIRMED;
    }

    private static String text(JsonNode source, String field) {
        JsonNode value = source.get(field);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual()) throw new IllegalArgumentException();
        return StringUtils.stripToNull(value.textValue());
    }

    private static boolean matches(CdsNativeRowState row, String name, String expected) {
        for (int i = 0; i < row.columns().size(); i++) {
            if (name.equals(row.columns().get(i).name())) {
                var cell = row.cells().get(i);
                byte[] bytes = expected.getBytes(StandardCharsets.UTF_8);
                return !cell.sqlNull()
                        && bytes.length == cell.bytes()
                        && Objects.equals(
                                cell.sha256(),
                                HexFormat.of().formatHex(CdsImportKeys.digest().digest(bytes)));
            }
        }
        throw new IllegalArgumentException("Missing medication baseline column");
    }
}
