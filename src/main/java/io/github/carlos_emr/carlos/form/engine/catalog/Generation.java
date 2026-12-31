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
package io.github.carlos_emr.carlos.form.engine.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.store.WriterBindings;
import io.github.carlos_emr.carlos.form.engine.expression.Release;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.JsonSchema;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import io.github.carlos_emr.carlos.form.engine.spec.StrictJson;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * One generation: the decisions of its policy, the compiled packages, and why others cannot be used. Nothing changes after
 * {@link #compile}, except that a package kept for history is compiled when a record first needs it.
 */
final class Generation {
    /** Nothing is installed. */
    static final Generation NONE = new Generation("", null, List.of(), null, null, null);

    private final String name;
    private final JsonNode inventory;
    private final List<Installation> installations;
    private final Path directory;
    private final Object policyStamp;
    private final Object inventoryStamp;

    private Generation(String name, JsonNode inventory, List<Installation> installations, Path directory, Object policyStamp, Object inventoryStamp) {
        this.name = name;
        this.inventory = inventory;
        this.installations = installations;
        this.directory = directory;
        this.policyStamp = policyStamp;
        this.inventoryStamp = inventoryStamp;
    }

    /**
     * Why a package cannot be used.
     *
     * @param rule stable code of the broken rule for tools
     */
    record Fault(HandlerState state, String rule, String file, String pointer, String message) {
        static Fault of(SpecException failure) {
            var state = switch (failure.code()) {
                case UNREADABLE -> HandlerState.UNREADABLE;
                case UNSUPPORTED -> HandlerState.UNSUPPORTED;
                default -> HandlerState.INVALID;
            };
            return new Fault(state, failure.code().name(), failure.file(), failure.pointer(), failure.getMessage());
        }

        String detail() {
            return rule + ' ' + file + (pointer.isEmpty() ? "" : '#' + pointer) + ": " + message;
        }
    }

    /** One package line of the policy with what became of it. */
    static final class Installation {
        private final int line;
        private final JsonNode policy;
        private final Path directory;
        private final Object stamp;
        private Supplier<Result> result = () -> new Result(null, null);
        private Fault conflict;

        /** The plan is known although the fault forbids to use it, unless compiling failed. */
        record Result(FormPlan plan, Fault fault) { }

        private Installation(int line, JsonNode policy, Path directory) {
            this.line = line;
            this.policy = policy;
            this.directory = directory;
            this.stamp = stamp(directory);
        }

        String formId() {
            return policy.get("id").textValue();
        }

        String release() {
            return policy.get("release").textValue();
        }

        String manifest() {
            return policy.get("manifest").textValue();
        }

        String state() {
            return policy.get("state").textValue();
        }

        boolean isActive() {
            return state().equals("active");
        }

        boolean isRequired() {
            return policy.path("required").asBoolean();
        }

        Set<String> texts(String list) {
            var result = new LinkedHashSet<String>();
            policy.path(list).forEach(entry -> result.add(entry.textValue()));
            return result;
        }

        /** The checked and approved definition, also when a conflict forbids new records. Null with any other fault. */
        FormPlan plan() {
            return result.get().fault == null ? result.get().plan : null;
        }

        /** Why this package cannot do everything that the policy says. */
        Fault fault() {
            return result.get().fault == null ? conflict : result.get().fault;
        }

        boolean canStart() {
            return isActive() && plan() != null && conflict == null;
        }

        HandlerProblem problem() {
            var fault = fault();
            return fault == null ? null : HandlerProblem.of(fault.state, formId(), label(), fault.detail());
        }

        private String label() {
            if (result.get().plan != null) return result.get().plan.title();
            try (var input = Files.newInputStream(directory.resolve("manifest.json"), LinkOption.NOFOLLOW_LINKS)) {
                return StrictJson.read(input.readNBytes(StrictJson.MAX_BYTES + 1), "manifest.json").path("title").textValue();
            } catch (IOException | SpecException _) {
                return null;
            }
        }

        private Fault refused(HandlerState state, String message) {
            return new Fault(state, state.name(), "policy.json", "/packages/" + line, message);
        }

        /**
         * Two active packages claim the same thing, so neither can start new records. The installer refuses such a generation.
         * If one is in use anyway, earlier records still open through the exact release that wrote them.
         */
        private void refuse(String message) {
            conflict = refused(HandlerState.INVALID, message);
        }

        private Result compile(PackageCompiler compiler) {
            if (state().equals("revoked")) return new Result(null, refused(HandlerState.REVOKED, "The site has withdrawn this release"));
            if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
                return new Result(null, refused(isActive() ? HandlerState.MISSING : HandlerState.RELEASE_MISSING, "The package directory does not exist"));
            }
            FormPlan plan;
            try {
                plan = compiler.compile(directory);
            } catch (SpecException failure) {
                return new Result(null, Fault.of(failure));
            } catch (RuntimeException | StackOverflowError failure) {
                return new Result(null, refused(HandlerState.INVALID, "The package cannot be compiled: " + failure.getClass().getSimpleName()));
            }
            if (!plan.manifest().equals(manifest())) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The manifest is not the approved one"));
            if (!plan.id().equals(formId()) || !plan.release().equals(release())) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The manifest names another form or release"));
            var operations = new TreeSet<>(plan.operations());
            operations.removeAll(texts("operations"));
            if (!operations.isEmpty()) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The site has not approved the operations " + String.join(", ", operations)));
            var settings = new TreeSet<>(plan.settings());
            settings.removeAll(texts("settings"));
            if (!settings.isEmpty()) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The site has not approved the settings " + String.join(", ", settings)));
            var sources = claimedSources(plan);
            sources.removeAll(texts("sources"));
            if (!sources.isEmpty()) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The site has not granted the sources " + String.join(", ", sources)));
            // A release that is only kept for its records answers no address and no name.
            if (!isActive()) return new Result(plan, null);
            var registration = plan.registration();
            var addresses = new TreeSet<String>();
            registration.aliasPaths().forEach(alias -> addresses.add(alias.path()));
            addresses.removeAll(texts("addresses"));
            if (!addresses.isEmpty()) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The site has not granted the addresses " + String.join(", ", addresses)));
            var names = new TreeSet<>(registration.aliasNames());
            names.addAll(registration.aliasClasses());
            names.removeAll(texts("names"));
            if (!names.isEmpty()) return new Result(plan, refused(HandlerState.NOT_APPROVED, "The site has not granted the names " + String.join(", ", names)));
            return new Result(plan, null);
        }

        private static Object stamp(Path directory) {
            try {
                var attributes = Files.readAttributes(directory.resolve("manifest.json"), BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                return List.of(attributes.lastModifiedTime(), attributes.size(), String.valueOf(attributes.fileKey()));
            } catch (IOException _) {
                return "missing";
            }
        }
    }

    /** Sources of earlier records that a package opens or writes, in any presentation. */
    static Set<String> claimedSources(FormPlan plan) {
        var result = new TreeSet<String>();
        Stream.concat(Stream.of(plan), plan.alternates().values().stream()).forEach(presentation -> {
            result.addAll(presentation.registration().historySources());
            if (presentation.historical() != null) result.add(presentation.historical().numbering());
            if (presentation.storage().source() != null) result.add(presentation.storage().source());
        });
        return result;
    }

    // ---- loading

    /**
     * Reads the decisions of a generation. No package is opened yet.
     *
     * @throws SpecException when the generation as a whole cannot be used
     */
    static Generation read(Path directory) throws SpecException {
        var policy = json(directory, "policy");
        var installations = new ArrayList<Installation>();
        for (var line : policy.get("packages")) {
            Path path = directory.resolve(line.get("path").textValue());
            contained(path, directory);
            installations.add(new Installation(installations.size(), line, path));
        }
        // A site without earlier records can leave the inventory out.
        boolean described = Files.exists(directory.resolve("inventory.json"), LinkOption.NOFOLLOW_LINKS);
        return new Generation(policy.get("generation").textValue(), described ? json(directory, "inventory") : null, List.copyOf(installations),
                directory, fileStamp(directory.resolve("policy.json")), fileStamp(directory.resolve("inventory.json")));
    }

    private static Object fileStamp(Path file) {
        try {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return List.of(attributes.lastModifiedTime(), attributes.size(), String.valueOf(attributes.fileKey()));
        } catch (IOException _) {
            return "missing";
        }
    }

    private static JsonNode json(Path directory, String name) throws SpecException {
        String file = name + ".json";
        Path path = directory.resolve(file);
        contained(path, directory);
        byte[] bytes;
        try (var input = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            bytes = input.readNBytes(StrictJson.MAX_BYTES + 1);
        } catch (IOException _) {
            throw new SpecException(Code.UNREADABLE, file, "", "cannot be read");
        }
        var value = StrictJson.read(bytes, file);
        JsonSchema.of(name).check(value, file);
        return value;
    }

    /** A link could lead to files that nobody approved. */
    private static void contained(Path path, Path directory) throws SpecException {
        try {
            PathValidationUtils.validateExistingPath(path.toFile(), directory.toFile());
        } catch (SecurityException _) {
            throw new SpecException(Code.UNREADABLE, directory.relativize(path).toString(), "", "leads outside the generation");
        }
    }

    /** Compiles every active package now and every other one when it is needed. */
    Generation compile(PackageCompiler compiler) {
        for (var installation : installations) {
            installation.result = Suppliers.memoize(() -> installation.compile(compiler));
        }
        installations.stream().filter(Installation::isActive).parallel().forEach(installation -> installation.result.get());
        findConflicts();
        return this;
    }

    /** Apply the same site decision to active and lazily compiled historical releases, including CLI reads. */
    void bind(Map<String, WriterBindings.Decision> decisions) {
        for (var line : installations) {
            var decision = decisions.get(line.formId());
            if (decision == null) continue;
            if (line.conflict == null && decision.problem() != null) {
                line.conflict = line.refused(HandlerState.STORAGE_MISMATCH, decision.problem());
            }
            if (decision.generic()) {
                var original = line.result;
                line.result = Suppliers.memoize(() -> {
                    var compiled = original.get();
                    return compiled.fault() != null ? compiled : new Installation.Result(compiled.plan().genericWriter(), null);
                });
            }
        }
    }

    private void findConflicts() {
        var owners = new LinkedHashMap<String, Set<Installation>>();
        for (var installation : installations) {
            owners.computeIfAbsent("release " + installation.manifest(), _ -> new LinkedHashSet<>()).add(installation);
            if (!installation.isActive()) continue;
            var claims = new ArrayList<>(List.of("form " + installation.formId()));
            var plan = installation.plan();
            if (plan != null) {
                var registration = plan.registration();
                Stream.concat(registration.aliasNames().stream(), registration.aliasClasses().stream()).forEach(alias -> claims.add("name \"" + alias + '"'));
                registration.aliasPaths().forEach(alias -> claims.add("address " + alias.path() + (alias.query().isEmpty() ? "" : " " + alias.query())));
                // Shared revisions use the logical form key in the same address space as historical records.
                claims.add("source " + plan.id());
                claimedSources(plan).forEach(source -> claims.add("source " + source));
                // An attachment holds the number of a record and not its source, so the records of a second form could be taken for the first one's.
                if (registration.attachableReport() != null) claims.add("right to attach records");
            }
            for (var claim : claims) owners.computeIfAbsent(claim, _ -> new LinkedHashSet<>()).add(installation);
        }
        var conflicts = new HashMap<Installation, String>();
        owners.forEach((claim, claimants) -> {
            if (claimants.size() < 2) return;
            var packages = claimants.stream().map(claimant -> claimant.formId() + ' ' + claimant.release()).toList();
            for (var claimant : claimants) conflicts.putIfAbsent(claimant, "The " + claim + " belongs to several packages: " + String.join(", ", packages));
        });
        var revoked = installations.stream().filter(line -> line.state().equals("revoked")).map(Installation::manifest).collect(java.util.stream.Collectors.toSet());
        if (!revoked.isEmpty()) {
            for (var installation : installations) {
                if (!installation.isActive()) continue;
                for (var opened : installation.texts("opens")) {
                    if (revoked.contains(opened)) {
                        conflicts.putIfAbsent(installation, "The package opens a revoked release " + opened);
                    }
                }
            }
        }
        for (var target : installations) {
            if (!target.isActive() || target.plan() == null) continue;
            for (var digest : target.texts("printCorrections")) {
                var originals = owners.getOrDefault("release " + digest, Set.of());
                if (originals.size() != 1 || target.texts("opens").contains(digest) || !compatible(originals.iterator().next(), target)) {
                    conflicts.putIfAbsent(target, "Not an installed, compatible earlier release for corrected printing: " + digest);
                }
            }
        }
        conflicts.forEach(Installation::refuse);
    }

    /** An approved correction may only replace paper. It cannot reinterpret a different edition or presentation. */
    private static boolean compatible(Installation original, Installation target) {
        if (!original.state().equals("history") || !original.formId().equals(target.formId())
                || Release.of(original.release()).compareTo(Release.of(target.release())) >= 0) return false;
        var old = original.plan();
        var next = target.plan();
        return old != null && old.edition().equals(next.edition()) && Objects.equals(old.region(), next.region())
                && old.alternates().isEmpty() && next.alternates().isEmpty()
                && old.reports().correctionKey() != null && old.reports().correctionKey().equals(next.reports().correctionKey());
    }

    // ---- answers

    String name() {
        return name;
    }

    /** Null when the site has none. */
    JsonNode inventory() {
        return inventory;
    }

    List<Installation> installations() {
        return installations;
    }

    /** Whether policy, inventory, and every manifest still have their time and size. Content is re-verified periodically. */
    boolean isUnchanged() {
        if (directory != null && (!policyStamp.equals(fileStamp(directory.resolve("policy.json")))
                || !inventoryStamp.equals(fileStamp(directory.resolve("inventory.json"))))) {
            return false;
        }
        return installations.stream().allMatch(installation -> installation.stamp.equals(Installation.stamp(installation.directory)));
    }

    /** Source keys that the inventory describes. */
    Set<String> describedSources() {
        var result = new HashSet<String>();
        if (inventory != null) inventory.get("sources").forEach(source -> result.add(source.get("key").textValue()));
        return result;
    }
}
