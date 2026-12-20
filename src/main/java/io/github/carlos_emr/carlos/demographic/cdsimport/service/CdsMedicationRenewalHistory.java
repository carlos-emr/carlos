/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.demographic.cdsimport.service;

import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.prescript.util.RxUtil;
import io.github.carlos_emr.carlos.prescript.util.DrugStrength;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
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

    /**
     * A native order can have no imported parent, one verifiable parent, or competing parents.
     * Competing parents are kept in {@code candidates}: each matches the order's product and
     * dispensing unit, so the order's unit is proven whenever every candidate's unit is, whichever
     * of them it was actually renewed from (issue #6480).
     */
    public record Origin(Drug source, boolean ambiguous, List<Drug> candidates) {
        private static final Origin NONE = new Origin(null, false, List.of());

        public Origin {
            candidates = List.copyOf(candidates);
        }

        public Origin(Drug source, boolean ambiguous) {
            this(source, ambiguous, List.of());
        }

        /** The imported rows this order may have been renewed from; empty when it has none. */
        public List<Drug> sources() {
            return source != null ? List.of(source) : candidates;
        }

        private static Origin competing(Collection<Origin> origins) {
            Map<Integer, Drug> byId = new LinkedHashMap<>();
            origins.forEach(origin -> origin.sources().forEach(drug -> byId.putIfAbsent(drug.getId(), drug)));
            return new Origin(null, true, new ArrayList<>(byId.values()));
        }

        private Origin combine(Origin other) {
            if (this == NONE) return other;
            if (other == NONE || equals(other)) return this;
            return competing(List.of(this, other));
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
    private final Map<Event, List<Uncertain>> simultaneous = new HashMap<>();
    private final Map<Product, List<UnmatchedArchives>> unresolved = new HashMap<>();

    /** One representative of mutually matching archived sources, with every origin they carry. */
    private static final class Uncertain {
        final Drug example;
        Origin origin;

        Uncertain(Drug example, Origin origin) {
            this.example = example;
            this.origin = origin;
        }

        void merge(Origin other) {
            origin = origin.combine(other);
        }
    }

    /**
     * Mutually matching archived sources whose replacement is unidentified. Each origin is kept
     * with its own archive second: a source is a candidate parent of an order only when its own
     * archive could have been that order's replacement, not merely another source's archive.
     */
    private static final class UnmatchedArchives {
        private final Drug example;
        private final NavigableMap<Long, Origin> dated = new TreeMap<>();
        private Origin undated = Origin.NONE;

        UnmatchedArchives(Drug example) {
            this.example = example;
        }

        void record(Drug source, Origin sourceOrigin) {
            Long archived = recordedSecond(source.getArchivedDate());
            if (archived == null) undated = undated.combine(sourceOrigin);
            // Sources archived in the same second cannot be told apart, so they stay together.
            else dated.merge(archived, sourceOrigin, Origin::combine);
        }

        /** Adds the origins of the sources whose own archive this order could have replaced. */
        void addCandidates(Drug order, Long creation, List<Origin> competing) {
            if (!matches(example, order)) return;
            // An undated archive cannot exclude any order.
            if (undated != Origin.NONE) competing.add(undated);
            // CARLOS inserts the replacement before archiving the source. An order created after
            // a source's archive, or already archived before it, could not have been its replacement.
            Long end = order.isArchived() ? recordedSecond(order.getArchivedDate()) : null;
            if (creation != null && end != null && end < creation) return;
            NavigableMap<Long, Origin> eligible = creation == null ? dated : dated.tailMap(creation, true);
            if (end != null) eligible = eligible.headMap(end, true);
            competing.addAll(eligible.values());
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
            // Every earlier source this order cannot be told apart from stays a candidate, so a
            // renewal split from its source by a second boundary keeps their proven unit evidence.
            var competing = new ArrayList<Origin>();
            var prior = unresolved.get(product);
            if (prior != null) {
                prior.forEach(events -> events.addCandidates(order, creation, competing));
            }
            if (creation != null) {
                var sameSecond = simultaneous.get(new Event(product, creation));
                if (sameSecond != null) {
                    sameSecond.stream().filter(source -> matches(source.example, order))
                            .forEach(source -> competing.add(source.origin));
                }
            }
            if (!competing.isEmpty()) {
                competing.add(origin);
                origin = Origin.competing(competing);
            }
        }
        if (origin != Origin.NONE && isCopySource(order)) {
            Integer replacement = replacements.get(order.getId());
            if (replacement == null) {
                // Rows written before #6480 could insert the new row and archive its source on
                // opposite sides of a database second; newer writes archive at the replacement's
                // create_date. Without an identified replacement, a matching row is unresolved.
                var variants = unresolved.computeIfAbsent(product, ignored -> new ArrayList<>());
                var archives = variants.stream().filter(prior -> matches(prior.example, order) && prior.example.hasSameProduct(order))
                        .findFirst().orElseGet(() -> {
                            var added = new UnmatchedArchives(order);
                            variants.add(added);
                            return added;
                        });
                archives.record(order, origin);
            } else if (replacement == 0) {
                var event = new Event(product, recordedSecond(order.getArchivedDate()));
                remember(simultaneous.computeIfAbsent(event, ignored -> new ArrayList<>()), order, origin);
            } else {
                inherited.computeIfAbsent(replacement, ignored -> new ArrayList<>()).add(new Version(order, origin));
            }
        }
        return origin;
    }

    private static void remember(List<Uncertain> sources, Drug order, Origin origin) {
        // Future orders need only one representative of each mutually matching uncertain variant,
        // carrying the origins of every source it stands for.
        var same = sources.stream()
                .filter(source -> matches(source.example, order) && source.example.hasSameProduct(order)).findFirst();
        if (same.isPresent()) same.get().merge(origin);
        else sources.add(new Uncertain(order, origin));
    }
}
