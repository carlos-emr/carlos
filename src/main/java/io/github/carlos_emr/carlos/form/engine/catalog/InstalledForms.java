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
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.engine.status.HandlerProblem;
import io.github.carlos_emr.carlos.form.engine.status.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.Generation.Installation;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Registration.PathAlias;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import io.github.carlos_emr.carlos.form.engine.store.SourceInventory;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * Forms of the generation that {@code CURRENT} names below the root directory. Changes are noticed within seconds: a new
 * generation is read and compiled beside the old one, which keeps answering until the new one is ready, or stays when the
 * new one cannot be read.
 */
@Service
@Profile("!cds-export-cli")
public class InstalledForms implements FormCatalog {
    static final String ROOT_PROPERTY = "carlos.forms.root";
    private static final String DEFAULT_ROOT = "/var/lib/carlos-emr/native-forms";
    private static final Duration LOOK_AFTER = Duration.ofSeconds(5);
    /** Then every byte is read and compared again, so damage that left the time and size of a manifest alone is found. */
    private static final Duration READ_AGAIN_AFTER = Duration.ofHours(1);
    private static final Pattern NAME = Pattern.compile("[0-9]{14}-[0-9a-f]{12}");
    private static final Logger LOGGER = MiscUtils.getLogger();

    private final PackageCompiler compiler;
    private final SourceInventory sources;
    private final boolean readOnly;
    private final Path root;
    private final Supplier<String> province;
    private final InstantSource time;
    private final Executor background;
    private final AtomicBoolean looking = new AtomicBoolean();
    private final AtomicReference<Loaded> loaded = new AtomicReference<>();
    private volatile Instant lookAt = Instant.MIN;
    private volatile Instant readAgainAt = Instant.MIN;

    @Autowired
    public InstalledForms(PackageCompiler compiler, SourceInventory sources) {
        this(compiler, sources, root(), () -> CarlosProperties.getInstance().getProperty("billregion", "").strip().toUpperCase(Locale.ROOT),
                InstantSource.system(), task -> Thread.ofVirtual().name("native-forms").start(task));
    }

    InstalledForms(PackageCompiler compiler, SourceInventory sources, Path root, Supplier<String> province, InstantSource time, Executor background) {
        this(compiler, sources, root, province, time, background, false);
    }

    /** A foreground reader checks the inventory already installed by the site. It must never register or claim a relation. */
    public static InstalledForms readOnly(PackageCompiler compiler, SourceInventory sources, String configuredRoot, String province) {
        String location = System.getProperty(ROOT_PROPERTY, configuredRoot == null ? DEFAULT_ROOT : configuredRoot);
        return readOnly(compiler, sources, Path.of(location).toAbsolutePath().normalize(), province, InstantSource.system());
    }

    static InstalledForms readOnly(PackageCompiler compiler, SourceInventory sources, Path root, String province, InstantSource time) {
        return new InstalledForms(compiler, sources, root, () -> province.strip().toUpperCase(Locale.ROOT), time, Runnable::run, true);
    }

    private InstalledForms(PackageCompiler compiler, SourceInventory sources, Path root, Supplier<String> province,
                           InstantSource time, Executor background, boolean readOnly) {
        this.compiler = compiler;
        this.sources = sources;
        this.readOnly = readOnly;
        this.root = root;
        this.province = province;
        this.time = time;
        this.background = background;
    }

    private static Path root() {
        String system = System.getProperty(ROOT_PROPERTY);
        return Path.of(system != null ? system : CarlosProperties.getInstance().getProperty(ROOT_PROPERTY, DEFAULT_ROOT)).toAbsolutePath().normalize();
    }

    /**
     * What all methods answer from.
     *
     * @param current every sound active package, also one that cannot start new records because of a conflict
     * @param fault why a newer state of the disk is not in use
     */
    private record Loaded(Generation generation, Map<String, FormPlan> active, List<FormPlan> current, Map<String, Installation> byManifest,
                          Map<String, Set<FormPlan>> bySource, Map<String, Set<FormPlan>> byAlias,
                          Map<String, Set<FormPlan>> byTitle, Map<String, List<Route>> routes,
                          Map<String, HandlerProblem> heldAddresses, Map<String, HandlerProblem> heldNames,
                          List<HandlerProblem> refusedSources, HandlerProblem fault) {

        static Loaded of(Generation generation, List<HandlerProblem> refusedSources) {
            var active = new LinkedHashMap<String, FormPlan>();
            var current = new ArrayList<FormPlan>();
            var byManifest = new HashMap<String, Installation>();
            var bySource = new HashMap<String, Set<FormPlan>>();
            var byAlias = new HashMap<String, Set<FormPlan>>();
            var byTitle = new HashMap<String, Set<FormPlan>>();
            var routes = new HashMap<String, List<Route>>();
            for (var installation : generation.installations()) {
                // A release that is also listed as revoked stays revoked.
                byManifest.merge(installation.manifest(), installation, (one, other) -> one.state().equals("revoked") ? one : other);
                if (!installation.isActive() || installation.plan() == null) continue;
                var plan = installation.plan();
                var registration = plan.registration();
                if (installation.canStart()) active.put(plan.id(), plan);
                current.add(plan);
                Generation.claimedSources(plan).forEach(source -> add(bySource, source, plan));
                registration.aliasNames().forEach(name -> add(byAlias, name, plan));
                registration.aliasClasses().forEach(name -> add(byAlias, name, plan));
                registration.names().values().forEach(title -> add(byTitle, title, plan));
                registration.entries().forEach(entry -> add(byTitle, entry.label(), plan));
                add(byTitle, plan.title(), plan);
                for (var alias : registration.aliasPaths()) routes.computeIfAbsent(alias.path(), _ -> new ArrayList<>()).add(new Route(plan, alias));
            }
            return new Loaded(generation, Collections.unmodifiableMap(active), current, byManifest, bySource, byAlias, byTitle, routes,
                    held(generation, line -> line.texts("addresses")), held(generation, line -> namesOf(line, generation.inventory())), refusedSources, null);
        }

        /** What belongs to active packages with a fault. Only the site's own files say it, because nothing in the package can be trusted then. */
        private static Map<String, HandlerProblem> held(Generation generation, Function<Installation, Set<String>> claims) {
            var result = new HashMap<String, HandlerProblem>();
            for (var installation : generation.installations()) {
                if (installation.isActive() && !installation.canStart()) claims.apply(installation).forEach(claim -> result.putIfAbsent(claim, installation.problem()));
            }
            return result;
        }

        /** Granted names, and the names and the table under which the site knows the sources of the package. */
        private static Set<String> namesOf(Installation installation, JsonNode inventory) {
            var result = installation.texts("names");
            if (inventory == null) return result;
            var granted = installation.texts("sources");
            for (var source : inventory.get("sources")) {
                if (!granted.contains(source.get("key").textValue())) continue;
                source.path("names").forEach(name -> result.add(name.textValue()));
                result.add(source.at("/relations/record/table").textValue());
            }
            return result;
        }

        private static void add(Map<String, Set<FormPlan>> plans, String name, FormPlan plan) {
            plans.computeIfAbsent(name, _ -> Collections.newSetFromMap(new IdentityHashMap<>())).add(plan);
        }

        /** A failed binding belongs to the compiled generation, even if its files are unchanged. */
        boolean pendingWriters() {
            return generation.installations().stream().filter(Installation::isActive)
                    .map(Installation::fault).filter(Objects::nonNull)
                    .anyMatch(fault -> fault.state() == HandlerState.STORAGE_MISMATCH);
        }

        Loaded with(HandlerProblem newFault) {
            return new Loaded(generation, active, current, byManifest, bySource, byAlias, byTitle, routes, heldAddresses, heldNames, refusedSources, newFault);
        }

        Loaded withSources(List<HandlerProblem> problems) {
            return new Loaded(generation, active, current, byManifest, bySource, byAlias, byTitle, routes, heldAddresses, heldNames, problems, fault);
        }

        /** Faults that are known without compiling the releases for earlier records. */
        List<HandlerProblem> known() {
            var result = new ArrayList<HandlerProblem>();
            if (fault != null) result.add(fault);
            result.addAll(refusedSources);
            generation.installations().stream().filter(line -> !line.state().equals("history")).map(Installation::problem).filter(Objects::nonNull).forEach(result::add);
            return List.copyOf(result);
        }

        private record Route(FormPlan plan, PathAlias alias) { }
    }

    // ---- loading

    private Loaded loaded() {
        if (loaded.get() == null) {
            synchronized (this) {
                if (loaded.get() == null) look();
            }
        } else if (!time.instant().isBefore(lookAt) && looking.compareAndSet(false, true)) {
            try {
                background.execute(() -> {
                    try {
                        look();
                    } finally {
                        looking.set(false);
                    }
                });
            } catch (RuntimeException | Error failure) {
                looking.set(false);
                throw failure;
            }
        }
        return loaded.get();
    }

    private void look() {
        var now = time.instant();
        var last = loaded.get();
        try {
            String name = currentName();
            boolean same = last != null && last.fault == null && name.equals(last.generation.name()) && last.generation.isUnchanged();
            // A fresh generation clears only resolved conflicts. Recheck the inventory too, since
            // a refusal from the previous activation may itself have prevented writer selection.
            boolean retryWriters = same && last.pendingWriters();
            if (same && !retryWriters && now.isBefore(readAgainAt)) {
                // The web server can apply the inventory after a foreground reader first saw CURRENT.
                // Retry only a pending mismatch at the normal poll interval, keeping the compiled plans.
                if (readOnly && !last.refusedSources.isEmpty()) loaded.set(last.withSources(checkInventory(last.generation)));
                return;
            }
            var next = load(name, last, same && !retryWriters);
            loaded.set(next);
            readAgainAt = now.plus(READ_AGAIN_AFTER);
            if (!same) report(next);
        } catch (SpecException failure) {
            keep(last, HandlerProblem.of(HandlerState.UNREADABLE, null, null, failure.toString()));
        } catch (RuntimeException failure) {
            // The cause can quote a statement.
            keep(last, HandlerProblem.of(HandlerState.STORAGE_UNAVAILABLE, null, null, "The generation cannot be used: " + failure.getClass().getSimpleName()));
        } finally {
            lookAt = time.instant().plus(LOOK_AFTER);
        }
    }

    private void keep(Loaded last, HandlerProblem fault) {
        if (last == null || !fault.equals(last.fault)) LOGGER.error("Native forms: {}", LogSafe.sanitize(fault.detail()));
        loaded.set((last == null ? Loaded.of(Generation.NONE, List.of()) : last).with(fault));
    }

    private Loaded load(String name, Loaded previous, boolean integrityOnly) throws SpecException {
        var generation = Generation.NONE;
        if (!name.isEmpty()) {
            Path directory = root.resolve("generations").resolve(name);
            try {
                PathValidationUtils.validateExistingPath(directory.toFile(), root.toFile());
            } catch (SecurityException _) {
                throw new SpecException(Code.UNREADABLE, "CURRENT", "", "leads outside the root directory");
            }
            generation = Generation.read(directory);
            if (!generation.name().equals(name)) throw new SpecException(Code.REFERENCE, "policy.json", "/generation", "is not the name of the directory");
        }
        // Compile and validate packages before mutating native_form_source so a broken generation never writes DB state.
        var compiled = generation == Generation.NONE ? generation : generation.compile(compiler);
        List<HandlerProblem> refused;
        if (!readOnly && integrityOnly && previous != null && Objects.equals(generation.inventory(), previous.generation.inventory())) {
            refused = previous.refusedSources;
        } else {
            refused = checkInventory(generation);
        }
        if (compiled != Generation.NONE) {
            var active = compiled.installations().stream().filter(Installation::canStart).map(Installation::plan).toList();
            compiled.bind(sources.writers(active, generation.inventory(), refused.stream().map(HandlerProblem::label).toList(), readOnly));
        }
        return Loaded.of(compiled, refused);
    }

    private List<HandlerProblem> checkInventory(Generation generation) {
        var problems = readOnly ? sources.verify(generation.inventory(), province.get()) : sources.apply(generation.inventory(), province.get());
        return problems.stream().map(problem -> HandlerProblem.of(HandlerState.STORAGE_MISMATCH, null, problem.source(),
                "inventory.json " + problem.source() + ": " + problem.message())).toList();
    }

    private String currentName() throws SpecException {
        Path file = root.resolve("CURRENT");
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return "";
        try (var input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            String name = new String(input.readNBytes(100), StandardCharsets.US_ASCII).strip();
            if (NAME.matcher(name).matches()) return name;
        } catch (IOException _) {
            throw new SpecException(Code.UNREADABLE, "CURRENT", "", "cannot be read");
        }
        throw new SpecException(Code.SCHEMA, "CURRENT", "", "is not the name of a generation");
    }

    private static void report(Loaded next) {
        LOGGER.info("Native forms: generation {} with {} usable forms", next.generation.name(), next.active.size());
        for (var problem : next.known()) {
            LOGGER.warn("Native forms: {} {} {}", problem.state(), LogSafe.sanitize(problem.formId()), LogSafe.sanitize(problem.detail()));
        }
    }

    // ---- answers

    @Override
    public String generation() {
        return loaded().generation.name();
    }

    @Override
    public Map<String, FormPlan> active() {
        return loaded().active;
    }

    @Override
    public Optional<FormPlan> active(String formId) {
        return Optional.ofNullable(loaded().active.get(formId));
    }

    @Override
    public Optional<FormPlan> current(String formId) {
        return only(loaded().current.stream().filter(plan -> plan.id().equals(formId)).toList());
    }

    @Override
    public Optional<FormPlan> reader(String source) {
        return only(loaded().bySource.getOrDefault(source, Set.of()));
    }

    @Override
    public Optional<FormPlan> release(String manifest) {
        return Optional.ofNullable(loaded().byManifest.get(manifest)).map(Installation::plan);
    }

    @Override
    public Optional<HandlerProblem> problem(String formId) {
        var now = loaded();
        if (now.active.containsKey(formId)) return Optional.empty();
        var lines = now.generation.installations().stream().filter(line -> line.formId().equals(formId)).toList();
        for (var line : lines) if (line.isActive()) return Optional.of(line.problem());
        for (var line : lines) if (line.state().equals("revoked")) return Optional.of(line.problem());
        if (lines.isEmpty() && now.fault != null) return Optional.of(HandlerProblem.of(now.fault.state(), formId, null, now.fault.detail()));
        return Optional.of(HandlerProblem.of(HandlerState.MISSING, formId, null,
                lines.isEmpty() ? "No package of this form is installed" : "Only releases for earlier records are installed"));
    }

    @Override
    public Optional<HandlerProblem> releaseProblem(String manifest) {
        var now = loaded();
        var installation = now.byManifest.get(manifest);
        if (installation == null && now.fault != null) return Optional.of(now.fault);
        if (installation == null) return Optional.of(HandlerProblem.of(HandlerState.RELEASE_MISSING, null, null, "The release " + manifest + " is not installed"));
        return Optional.ofNullable(installation.problem());
    }

    @Override
    public List<HandlerProblem> problems() {
        return loaded().known();
    }

    @Override
    public Optional<HandlerProblem> sourceProblem(String source) {
        return loaded().generation.installations().stream().filter(line -> !line.state().equals("history") && line.texts("sources").contains(source))
                .sorted(Comparator.comparing(line -> !line.isActive())).map(Installation::problem).filter(Objects::nonNull).findFirst();
    }

    @Override
    public List<Installed> installed() {
        return loaded().generation.installations().stream()
                .map(line -> new Installed(line.formId(), line.release(), line.manifest(), line.state(), line.isRequired(), line.texts("sources"), line.problem())).toList();
    }

    @Override
    public Optional<Route> route(String path, Map<String, String[]> parameters) {
        List<Loaded.Route> best = new ArrayList<>();
        for (var route : loaded().routes.getOrDefault(path, List.of())) {
            var query = route.alias.query();
            if (!query.entrySet().stream().allMatch(pair -> isValue(parameters.get(pair.getKey()), pair.getValue()))) continue;
            int most = best.isEmpty() ? -1 : best.getFirst().alias.query().size();
            if (query.size() > most) best.clear();
            if (query.size() >= most) best.add(route);
        }
        // Two equally good addresses must not lead to a form by chance.
        if (best.size() != 1) return Optional.empty();
        var alias = best.getFirst().alias;
        return Optional.of(new Route(best.getFirst().plan, alias.entry(), alias.page(), alias.patient(), alias.record(), alias.view()));
    }

    private static boolean isValue(String[] given, String expected) {
        return given != null && given.length == 1 && expected.equals(given[0]);
    }

    @Override
    public Optional<FormPlan> byName(String name) {
        var now = loaded();
        // A contested name leads nowhere, and never to a form that only has the same title.
        return only(now.byAlias.containsKey(name) ? now.byAlias.get(name) : now.byTitle.getOrDefault(name, Set.of()));
    }

    @Override
    public Optional<HandlerProblem> routeProblem(String path) {
        return Optional.ofNullable(loaded().heldAddresses.get(path));
    }

    @Override
    public Optional<HandlerProblem> nameProblem(String name) {
        return Optional.ofNullable(loaded().heldNames.get(name));
    }

    private static Optional<FormPlan> only(Collection<FormPlan> plans) {
        return plans.size() == 1 ? Optional.of(plans.iterator().next()) : Optional.empty();
    }

    @Override
    public Optional<FormPlan> presenter(String manifest) {
        var now = loaded();
        var written = now.byManifest.get(manifest);
        if (written != null && written.state().equals("revoked")) return Optional.empty();
        if (written != null && written.isActive()) return Optional.ofNullable(written.plan());
        return now.generation.installations().stream()
                .filter(line -> line.canStart() && line.texts("opens").contains(manifest) && (written == null || written.formId().equals(line.formId())))
                .map(Installation::plan).filter(Objects::nonNull).findFirst();
    }

    @Override
    public Optional<FormPlan> printCorrection(String manifest) {
        var now = loaded();
        var written = now.byManifest.get(manifest);
        if (written == null || !written.state().equals("history") || written.fault() != null) return Optional.empty();
        FormPlan active = now.active.get(written.formId());
        if (active == null || !now.byManifest.get(active.manifest()).texts("printCorrections").contains(manifest)) return Optional.empty();
        return Optional.of(active);
    }

    @Override
    public Set<String> grantedSources(String manifest) {
        var installation = loaded().byManifest.get(manifest);
        return installation == null ? Set.of() : Collections.unmodifiableSet(installation.texts("sources"));
    }
}
