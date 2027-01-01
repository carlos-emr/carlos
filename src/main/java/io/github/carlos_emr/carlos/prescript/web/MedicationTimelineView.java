/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prescript.web;

import io.github.carlos_emr.carlos.prescript.data.MedicationTimeline;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable JavaBean view of a {@link MedicationTimeline} for the JSTL timeline fragments
 * ({@code rx-timeline-graphs.jspf}, {@code rx-timeline-omissions.jspf}, and
 * {@code rx-timeline-products.jspf}).
 *
 * <p>Pre-maps {@link MedicationTimeline.Reason} and {@link MedicationTimeline.Kind} enums to
 * {@code oscarResources} message keys so the fragments contain no scriptlets or Java imports.</p>
 *
 * @since 2027-01-01
 */
public final class MedicationTimelineView {

    private final String demographicNo;
    private final List<String> imageQueries;
    private final boolean anySelected;
    private final List<OmissionView> omissions;
    private final int noteCount;
    private final List<ProductView> products;

    private MedicationTimelineView(String demographicNo, List<String> imageQueries, boolean anySelected,
            List<OmissionView> omissions, int noteCount, List<ProductView> products) {
        this.demographicNo = demographicNo;
        this.imageQueries = List.copyOf(imageQueries);
        this.anySelected = anySelected;
        this.omissions = List.copyOf(omissions);
        this.noteCount = noteCount;
        this.products = List.copyOf(products);
    }

    /**
     * Builds a view from the request demographic number and loaded {@link MedicationTimeline}.
     *
     * @param demographicNo String demographic identifier for graph requests
     * @param timeline MedicationTimeline loaded for the authorized patient
     * @return MedicationTimelineView immutable view suitable for JSP EL rendering
     */
    public static MedicationTimelineView of(String demographicNo, MedicationTimeline timeline) {
        Objects.requireNonNull(timeline, "timeline must not be null");
        String safeDemographicNo = demographicNo == null ? "" : demographicNo;
        Set<String> selected = timeline.selected();

        List<OmissionView> omissionViews = new ArrayList<>();
        for (MedicationTimeline.Omission item : timeline.omissions()) {
            String name = item.name() == null ? "" : item.name();
            omissionViews.add(new OmissionView(name, name.isBlank(), reasonKey(item.reason())));
        }

        List<ProductView> productViews = new ArrayList<>();
        for (Map.Entry<String, List<MedicationTimeline.Course>> entry : timeline.products().entrySet()) {
            List<MedicationTimeline.Course> courses = entry.getValue();
            if (courses == null || courses.isEmpty()) {
                continue;
            }
            MedicationTimeline.Course first = courses.getFirst();
            List<CourseView> courseViews = new ArrayList<>(courses.size());
            for (MedicationTimeline.Course course : courses) {
                boolean interval = course.kind() == MedicationTimeline.Kind.INTERVAL;
                courseViews.add(new CourseView(
                        interval,
                        course.first().toString(),
                        course.last().toString(),
                        interval ? null : kindKey(course.kind()),
                        course.archived(),
                        course.importedStatus(),
                        course.directions()));
            }
            productViews.add(new ProductView(
                    entry.getKey(),
                    Integer.toString(first.id()),
                    first.name(),
                    selected.contains(entry.getKey()),
                    courseViews));
        }

        return new MedicationTimelineView(
                safeDemographicNo,
                timeline.imageQueries(),
                !selected.isEmpty(),
                omissionViews,
                timeline.notes(),
                productViews);
    }

    private static String reasonKey(MedicationTimeline.Reason reason) {
        if (reason == null) {
            return "oscarRx.timeline.noName";
        }
        return switch (reason) {
            case NOT_SELECTED -> "oscarRx.timeline.notSelected";
            case REVERSED_DATES -> "oscarRx.timeline.reversedDates";
            case ENTERED_IN_ERROR -> "oscarRx.discontinuedReason.EnteredInError";
            case NULLIFIED -> "WriteScript.msgRxStatus.Nullified";
            case PRESCRIBING_ERROR -> "oscarRx.discontinuedReason.PrescribingError";
            case SUPERSEDED -> "oscarRx.timeline.superseded";
            case NO_DATE -> "oscarRx.timeline.noDate";
            case NO_NAME -> "oscarRx.timeline.noName";
        };
    }

    private static String kindKey(MedicationTimeline.Kind kind) {
        if (kind == null) {
            return "oscarRx.timeline.single";
        }
        return switch (kind) {
            case START -> "oscarRx.timeline.start";
            case END -> "oscarRx.timeline.end";
            case WRITTEN -> "oscarRx.timeline.written";
            case SINGLE_DATE, INTERVAL -> "oscarRx.timeline.single";
        };
    }

    /** @return String demographic identifier for graph image URLs */
    public String getDemographicNo() {
        return demographicNo;
    }

    /** @return List<String> query suffixes for each graph image panel */
    public List<String> getImageQueries() {
        return imageQueries;
    }

    /** @return boolean true when more than one graph image panel is required */
    public boolean isMultiplePanels() {
        return imageQueries.size() > 1;
    }

    /** @return boolean true when at least one medication product is selected */
    public boolean isAnySelected() {
        return anySelected;
    }

    /** @return List<OmissionView> omitted courses to explain below the graph */
    public List<OmissionView> getOmissions() {
        return omissions;
    }

    /** @return int number of custom medication notes omitted from the graph */
    public int getNoteCount() {
        return noteCount;
    }

    /** @return boolean true when omissions or note counts should be shown */
    public boolean isShowOmissions() {
        return !omissions.isEmpty() || noteCount > 0;
    }

    /** @return boolean true when no plottable products exist */
    public boolean isProductsEmpty() {
        return products.isEmpty();
    }

    /** @return List<ProductView> grouped medication products for the picker */
    public List<ProductView> getProducts() {
        return products;
    }

    /**
     * Immutable view of one omitted medication course.
     */
    public static final class OmissionView {

        private final String name;
        private final boolean blankName;
        private final String reasonKey;

        private OmissionView(String name, boolean blankName, String reasonKey) {
            this.name = name;
            this.blankName = blankName;
            this.reasonKey = reasonKey;
        }

        /** @return String raw medication display name */
        public String getName() {
            return name;
        }

        /** @return boolean true when the omission has no display name */
        public boolean isBlankName() {
            return blankName;
        }

        /** @return String resource bundle key describing why the course was omitted */
        public String getReasonKey() {
            return reasonKey;
        }
    }

    /**
     * Immutable view of one grouped medication product in the picker.
     */
    public static final class ProductView {

        private final String key;
        private final String firstId;
        private final String name;
        private final boolean selected;
        private final List<CourseView> courses;

        private ProductView(String key, String firstId, String name, boolean selected, List<CourseView> courses) {
            this.key = key;
            this.firstId = firstId;
            this.name = name;
            this.selected = selected;
            this.courses = List.copyOf(courses);
        }

        /** @return String product checkbox submission key */
        public String getKey() {
            return key;
        }

        /** @return String id of the first course in this product group */
        public String getFirstId() {
            return firstId;
        }

        /** @return String raw product display name */
        public String getName() {
            return name;
        }

        /** @return boolean true when this product is selected on the timeline */
        public boolean isSelected() {
            return selected;
        }

        /** @return List<CourseView> dated courses grouped under this product */
        public List<CourseView> getCourses() {
            return courses;
        }
    }

    /**
     * Immutable view of one dated prescription course.
     */
    public static final class CourseView {

        private final boolean interval;
        private final String firstDate;
        private final String lastDate;
        private final String kindKey;
        private final boolean archived;
        private final String importedStatus;
        private final String directions;

        private CourseView(boolean interval, String firstDate, String lastDate, String kindKey,
                boolean archived, String importedStatus, String directions) {
            this.interval = interval;
            this.firstDate = firstDate;
            this.lastDate = lastDate;
            this.kindKey = kindKey;
            this.archived = archived;
            this.importedStatus = importedStatus;
            this.directions = directions;
        }

        /** @return boolean true when the course spans two distinct dates */
        public boolean isInterval() {
            return interval;
        }

        /** @return String ISO string for the first or single date */
        public String getFirstDate() {
            return firstDate;
        }

        /** @return String ISO string for the last date */
        public String getLastDate() {
            return lastDate;
        }

        /** @return String resource bundle key for a single-date course kind, or null for intervals */
        public String getKindKey() {
            return kindKey;
        }

        /** @return boolean true when the course is archived */
        public boolean isArchived() {
            return archived;
        }

        /** @return String imported currentness label, or null when absent */
        public String getImportedStatus() {
            return importedStatus;
        }

        /** @return String prescription directions text */
        public String getDirections() {
            return directions;
        }
    }
}
