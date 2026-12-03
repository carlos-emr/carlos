/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.TreeSet;
import org.apache.commons.lang3.StringUtils;

/** Interprets historical renewal links from the archived orders in a patient's chart. */
public final class CdsMedicationRenewalHistory {
    private record Product(Integer patient, String catalogue, String regional, String brand, String generic, String custom) {
        Product(Drug order) {
            this(order.getDemographicId(), StringUtils.defaultIfBlank(order.getGcnSeqNo(), "0"),
                    StringUtils.trimToNull(order.getRegionalIdentifier()), StringUtils.trimToNull(order.getBrandName()),
                    StringUtils.trimToNull(order.getGenericName()), StringUtils.trimToNull(order.getCustomName()));
        }
    }

    /** A native order can have no imported parent, one verifiable parent, or competing parents. */
    public record Origin(Drug source, boolean ambiguous) {
        private static final Origin NONE = new Origin(null, false);
        private static final Origin AMBIGUOUS = new Origin(null, true);

        private Origin combine(Origin other) {
            if (this == NONE) return other;
            if (other == NONE || equals(other)) return this;
            return AMBIGUOUS;
        }
    }

    private static Long recordedSecond(Date timestamp) {
        return timestamp == null ? null : Math.floorDiv(timestamp.getTime(), 1000);
    }

    private static boolean isCopySource(Drug order) {
        String reason = order.getArchivedReason();
        return order.isArchived() && (Drug.REPRESCRIBED.equals(reason)
                || Drug.ARCHIVED_REASON_LT_ENABLED.equals(reason) || Drug.ARCHIVED_REASON_LT_DISABLED.equals(reason));
    }

    private static boolean matches(Drug source, Drug candidate) {
        return source.getId() < candidate.getId() && matchesProductAndUnit(source, candidate);
    }

    private static boolean matchesProductAndUnit(Drug source, Drug candidate) {
        return candidate.hasSameProduct(source)
                && DrugStrength.sameIdentityText(candidate.getUnitName(), source.getUnitName());
    }

    private record Event(Product product, long second) {}

    /**
     * Indexes the native rows created at an earlier matching order's archive event. The complete
     * chart is needed: when reprinting an older independent row its authentic replacement can
     * have a higher ID than the selection. Database creation and archive times have second precision.
     */
    public static final class ArchiveEvents {
        private final Map<Product, List<Variant>> products = new HashMap<>();
        private final Map<Integer, Integer> replacements = new HashMap<>();

        // Keep one product representative per form/unit variant, and small IDs per archive.
        // A creation only matters if an earlier imported family has a matching archive event.
        private record Variant(Drug example, Map<Long, Transition> times) {}
        private static final class Transition {
            private final List<Integer> sources = new ArrayList<>();
            private int latest, previous;

            void created(int id) {
                previous = latest;
                latest = id;
            }
        }

        public void observeOrder(Drug order) {
            if (order.getId() == null || order.getDemographicId() == null) return;
            Product product = new Product(order);
            var variants = products.get(product);
            boolean archived = isCopySource(order) && RxUtil.hasUnitName(order.getUnitName());
            if (variants == null) {
                if (order.getCdsCurrentness() == null || !archived) return;
                variants = new ArrayList<>();
                products.put(product, variants);
            }
            Long creation = recordedSecond(order.getCreateDate());
            Variant sameVariant = null;
            for (Variant variant : variants) {
                Drug sample = variant.example();
                if (!matchesProductAndUnit(sample, order)) continue;
                if (order.getCdsCurrentness() == null && creation != null) {
                    var event = variant.times().get(creation);
                    if (event != null) event.created(order.getId());
                }
                if (sample.hasSameProduct(order)) sameVariant = variant;
            }
            Long archive = recordedSecond(order.getArchivedDate());
            if (archived && archive != null) {
                if (sameVariant == null) {
                    sameVariant = new Variant(order, new HashMap<>());
                    variants.add(sameVariant);
                }
                sameVariant.times().computeIfAbsent(archive, ignored -> new Transition()).sources.add(order.getId());
            }
        }

        /** Discard the first-pass events, sharing only the source-to-replacement IDs across windows. */
        public CdsMedicationRenewalHistory history() {
            for (var variants : products.values()) {
                for (var variant : variants) {
                    for (var event : variant.times().values()) {
                        for (int id : event.sources) {
                            if (event.latest > id) replacements.put(id, event.previous > id ? 0 : event.latest);
                        }
                    }
                }
            }
            products.clear();
            return new CdsMedicationRenewalHistory(replacements);
        }
    }

    private final Map<Integer, Integer> replacements;
    private record Version(Drug order, Origin origin) {}
    private final Map<Integer, List<Version>> inherited = new HashMap<>();
    private final Map<Event, List<Drug>> simultaneous = new HashMap<>();
    private final Map<Product, List<UnmatchedArchives>> unresolved = new HashMap<>();

    private static final class UnmatchedArchives {
        private final Drug example;
        private final NavigableSet<Long> dates = new TreeSet<>();
        private boolean undated;

        UnmatchedArchives(Drug example) {
            this.example = example;
        }

        void record(Drug source) {
            Long archived = recordedSecond(source.getArchivedDate());
            if (archived == null) undated = true;
            else dates.add(archived);
        }

        boolean couldReplace(Drug order, Long creation) {
            if (!matches(example, order)) return false;
            if (undated) return true;
            // CARLOS inserts the replacement before archiving the source. An order created
            // afterwards or already archived beforehand could not have been that replacement.
            Long event = creation == null ? dates.first() : dates.ceiling(creation);
            Long end = order.isArchived() ? recordedSecond(order.getArchivedDate()) : null;
            return event != null && (end == null || event <= end);
        }
    }

    private CdsMedicationRenewalHistory(Map<Integer, Integer> replacements) {
        this.replacements = replacements;
    }

    /** Reads orders in ascending drug ID after observing the chart's archive events. */
    public Origin recordOrder(Drug order) {
        if (order.getId() == null || order.getDemographicId() == null) return Origin.NONE;
        var parents = inherited.remove(order.getId());
        if (!RxUtil.hasUnitName(order.getUnitName())) return Origin.NONE;
        Product product = new Product(order);
        Origin origin;
        if (order.getCdsCurrentness() != null) {
            origin = new Origin(order, false);
        } else {
            origin = Origin.NONE;
            if (parents != null) {
                for (Version parent : parents) {
                    if (matches(parent.order(), order)) origin = origin.combine(parent.origin());
                }
            }
            Long creation = recordedSecond(order.getCreateDate());
            var prior = unresolved.get(product);
            if (prior != null && prior.stream().anyMatch(events -> events.couldReplace(order, creation))
                    || creation != null && hasCandidate(simultaneous.get(new Event(product, creation)), order)) {
                origin = Origin.AMBIGUOUS;
            }
        }
        if (origin != Origin.NONE && isCopySource(order)) {
            Integer replacement = replacements.get(order.getId());
            if (replacement == null) {
                // Writes can insert the new row and archive its source on opposite sides of a
                // database second. Without an identified replacement, a matching row is unresolved.
                var variants = unresolved.computeIfAbsent(product, ignored -> new ArrayList<>());
                var archives = variants.stream().filter(prior -> matches(prior.example, order) && prior.example.hasSameProduct(order))
                        .findFirst().orElseGet(() -> {
                            var added = new UnmatchedArchives(order);
                            variants.add(added);
                            return added;
                        });
                archives.record(order);
            } else if (replacement == 0) {
                var event = new Event(product, recordedSecond(order.getArchivedDate()));
                remember(simultaneous.computeIfAbsent(event, ignored -> new ArrayList<>()), order);
            } else {
                inherited.computeIfAbsent(replacement, ignored -> new ArrayList<>()).add(new Version(order, origin));
            }
        }
        return origin;
    }

    private static boolean hasCandidate(List<Drug> sources, Drug order) {
        return sources != null && sources.stream().anyMatch(source -> matches(source, order));
    }

    private static void remember(List<Drug> sources, Drug order) {
        // Future orders need only one representative of each mutually matching uncertain variant.
        if (sources.stream().noneMatch(source -> matches(source, order) && source.hasSameProduct(order))) sources.add(order);
    }
}
