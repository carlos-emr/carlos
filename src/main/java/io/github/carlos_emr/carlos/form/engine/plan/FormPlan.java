/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.plan;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * One package, completely checked and ready to interpret. Immutable. A request never reads the package again except for
 * the media in {@link #assets()}.
 *
 * @param id stable key of the form, never shown to select code
 * @param manifest lower-case SHA-256 of the exact manifest bytes
 * @param questions every question by link id, in Questionnaire order
 * @param layout validated layout for the browser
 * @param layoutExpressions compiled expressions of the layout by JSON pointer
 * @param locales reviewed wording by language, then key
 * @param alternates other presentations of the same answers
 * @param operations operations used, with version
 * @param settings facts of the site and the user that the package reads and the site approves
 * @param assets media files by path
 * @param alternate alternate presentation key, or null for the primary presentation
 */
public record FormPlan(String id, String edition, String release, String specification, String title, String language, String region,
                       String manifest, Map<String, Question> questions, Map<String, Group> groups, List<Page> pages, JsonNode layout,
                       Map<String, Expression> layoutExpressions, Registration registration, Behaviour behaviour, Storage storage,
                       Reports reports, Map<String, Map<String, String>> locales, Map<String, FormPlan> alternates,
                       Set<String> operations, Set<String> settings, Map<String, Asset> assets, String alternate,
                       Map<String, ExportFormat> exports, FormPlan historical) {

    public FormPlan(String id, String edition, String release, String specification, String title, String language, String region,
                       String manifest, Map<String, Question> questions, Map<String, Group> groups, List<Page> pages, JsonNode layout,
                       Map<String, Expression> layoutExpressions, Registration registration, Behaviour behaviour, Storage storage,
                       Reports reports, Map<String, Map<String, String>> locales, Map<String, FormPlan> alternates,
                       Set<String> operations, Set<String> settings, Map<String, Asset> assets, String alternate,
                       Map<String, ExportFormat> exports) {
        this(id, edition, release, specification, title, language, region, manifest, questions, groups, pages, layout, layoutExpressions,
                registration, behaviour, storage, reports, locales, alternates, operations, settings, assets, alternate, exports, null);
    }

    /** Use shared revisions for new records. The approved mapping remains a reader under its original source key. */
    public FormPlan genericWriter() {
        if (storage.backend() == Storage.Backend.GENERIC) return this;
        var generic = new Storage(Storage.Backend.GENERIC, null, null, Map.of(), Map.of(), Map.of(), List.of(), false);
        return new FormPlan(id, edition, release, specification, title, language, region, manifest, questions, groups, pages, layout,
                layoutExpressions, registration, behaviour, generic, reports, locales, alternates, operations, settings, assets, alternate, exports, this);
    }

    public FormPlan(String id, String edition, String release, String specification, String title, String language, String region,
                    String manifest, Map<String, Question> questions, Map<String, Group> groups, List<Page> pages, JsonNode layout,
                    Map<String, Expression> layoutExpressions, Registration registration, Behaviour behaviour, Storage storage,
                    Reports reports, Map<String, Map<String, String>> locales, Map<String, FormPlan> alternates,
                    Set<String> operations, Set<String> settings, Map<String, Asset> assets, String alternate) {
        this(id, edition, release, specification, title, language, region, manifest, questions, groups, pages, layout, layoutExpressions,
                registration, behaviour, storage, reports, locales, alternates, operations, settings, assets, alternate, Map.of());
    }

    /** Primary presentation plan (with {@code alternate == null}). */
    public FormPlan(String id, String edition, String release, String specification, String title, String language, String region,
                    String manifest, Map<String, Question> questions, Map<String, Group> groups, List<Page> pages, JsonNode layout,
                    Map<String, Expression> layoutExpressions, Registration registration, Behaviour behaviour, Storage storage,
                    Reports reports, Map<String, Map<String, String>> locales, Map<String, FormPlan> alternates,
                    Set<String> operations, Set<String> settings, Map<String, Asset> assets) {
        this(id, edition, release, specification, title, language, region, manifest, questions, groups, pages, layout, layoutExpressions,
                registration, behaviour, storage, reports, locales, alternates, operations, settings, assets, null);
    }

    /** Primary presentation plan that reads no settings. */
    public FormPlan(String id, String edition, String release, String specification, String title, String language, String region,
                    String manifest, Map<String, Question> questions, Map<String, Group> groups, List<Page> pages, JsonNode layout,
                    Map<String, Expression> layoutExpressions, Registration registration, Behaviour behaviour, Storage storage,
                    Reports reports, Map<String, Map<String, String>> locales, Map<String, FormPlan> alternates,
                    Set<String> operations, Map<String, Asset> assets) {
        this(id, edition, release, specification, title, language, region, manifest, questions, groups, pages, layout, layoutExpressions,
                registration, behaviour, storage, reports, locales, alternates, operations, Set.of(), assets, null);
    }

    /** Source key of the numbers of its own records. An address without a source means this one. */
    public String numbering() {
        return storage == null || storage.source() == null || storage.backend() == Storage.Backend.GENERIC ? id : storage.source();
    }

    /** Security object that opens this form. The page, the save, the paper, the export and the lists of its records ask for this one. */
    public String right() {
        return registration == null ? Registration.FORM : registration.right();
    }

    /**
     * The paper an authenticated chart capture may request. An absent report means an ordered
     * answer list. Multiple layouts need an explicit choice, never map iteration order.
     *
     * @return Optional&lt;Registration.ChartExport&gt; empty for ambiguity, present with a null report for ordered answers
     */
    public Optional<Registration.ChartExport> chartExport() {
        return chartExport(null);
    }

    /** Old captures pinned a named selection before registration could do so. Honor it only
     * on the same single report of a package without an explicit chart declaration.
     * The exporter separately verifies the pinned package digest and report name.
     *
     * @param pinnedSelection String saved selection name, null to use the package default
     * @return Optional&lt;Registration.ChartExport&gt; empty for ambiguity or an unknown legacy selection,
     *         present with a null report for ordered answers
     */
    public Optional<Registration.ChartExport> chartExport(String pinnedSelection) {
        if (registration != null && registration.chartExport() != null)
            return Optional.of(registration.chartExport());
        if (reports == null || reports.reports().isEmpty())
            return Optional.of(new Registration.ChartExport(null, null));
        if (reports.reports().size() != 1) return Optional.empty();
        var report = reports.reports().values().iterator().next();
        if (pinnedSelection != null && !report.selections().containsKey(pinnedSelection)) return Optional.empty();
        return Optional.of(new Registration.ChartExport(report.id(), pinnedSelection));
    }

    /** Whether the line with the patient's name also stands above the printed pages. Otherwise the page names the patient itself. */
    public boolean printsPatientLine() {
        return layout == null || !layout.path("patientLine").asText().equals("screen");
    }

    /**
     * Presentation whose storage holds records of {@code source}: {@code base} if its numbering matches, otherwise the
     * matching alternate presentation, or {@code base} if no alternate matches.
     *
     * @param base FormPlan main presentation
     * @param source String source key
     * @return FormPlan presentation that reads the given source
     */
    public static FormPlan readerFor(FormPlan base, String source) {
        if (base == null || source == null || source.equals(base.numbering())) return base;
        if (base.historical() != null && source.equals(base.historical().numbering())) return base.historical();
        Map<String, FormPlan> alts = base.alternates();
        if (alts == null || alts.isEmpty()) return base;
        return alts.values().stream().filter(alt -> source.equals(alt.numbering())).findFirst().orElse(base);
    }

    /**
     * Presentation whose storage holds records of {@code source}: this plan if its numbering matches, otherwise the
     * matching alternate presentation, or this plan if no alternate matches.
     *
     * @param source String source key
     * @return FormPlan presentation that reads the given source
     */
    public FormPlan readerFor(String source) {
        return readerFor(this, source);
    }

    /** Repeating group. */
    public record Group(String linkId, String text, String page, List<String> items, int maximum) { }

    public record Page(String id, Message label, Expression when) { }

    public record Asset(String path, String sha256, String contentType, Path file) {
        /** Most pixels of a picture, for the installation and for the paper: a Letter page at 600 dpi. */
        public static final long MAX_PIXELS = 34_000_000;
        /** Largest file a package can carry (16 MiB), matching {@code StrictJson.MAX_BYTES}. */
        public static final int MAX_BYTES = 16 * 1024 * 1024;

        /**
         * Reads the approved media file without following symlinks, enforcing a plain regular file of at most
         * {@link #MAX_BYTES} bytes and comparing its SHA-256 digest in constant time against {@link #sha256()}.
         *
         * @return byte[] verified bytes of the approved asset
         * @throws UncheckedIOException if the file cannot be read
         * @throws IllegalStateException if the file is not a regular file, exceeds {@link #MAX_BYTES}, or fails digest verification
         */
        public byte[] readVerified() {
            if (sha256 == null || sha256.length() != 64) {
                throw new IllegalStateException("A form asset has an invalid digest");
            }
            byte[] expected;
            try {
                expected = HexFormat.of().parseHex(sha256);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalStateException("A form asset has an invalid digest", invalid);
            }
            byte[] content;
            try {
                BasicFileAttributes attrs = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                if (!attrs.isRegularFile()) {
                    throw new IllegalStateException("A form asset is not a plain file");
                }
                if (attrs.size() > MAX_BYTES) {
                    throw new IllegalStateException("A form asset exceeds its allowed size");
                }
                try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                    content = input.readNBytes(MAX_BYTES + 1);
                }
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
            if (content.length > MAX_BYTES) {
                throw new IllegalStateException("A form asset exceeds its allowed size");
            }
            byte[] actual;
            try {
                actual = MessageDigest.getInstance("SHA-256").digest(content);
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
            if (!MessageDigest.isEqual(actual, expected)) {
                throw new IllegalStateException("The form asset " + path + " differs from its approved digest");
            }
            return content;
        }
    }
}
