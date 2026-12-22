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
package io.github.carlos_emr.carlos.form.engine.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.availability.HandlerState;
import io.github.carlos_emr.carlos.form.engine.catalog.Generation.Fault;
import io.github.carlos_emr.carlos.form.engine.compiler.DefaultPackageCompiler;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.operation.DeclaredOperations;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.store.SourceGrantValidator;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * Command line that checks packages with the application's own classes, without its context, properties or database.
 *
 * <pre>
 * verify &lt;generation directory&gt; [--json]
 * check &lt;package directory&gt;... [--json]
 * </pre>
 * With {@code --json}, standard output holds exactly one JSON object. The exit status is 0 when every package can be used,
 * 1 when the output lists problems, and 2 when nothing could be checked.
 */
public final class VerifyFormsMain {
    private static final String USAGE = "Usage: verify <generation directory> [--json] | check <package directory>... [--json]";

    private final PackageCompiler compiler;
    private final ObjectNode result = new ObjectMapper().createObjectNode().put("format", 1).put("generation", (String) null);
    private final ArrayNode packages = result.putArray("packages");
    private final ArrayNode problems = result.putArray("problems");

    VerifyFormsMain(PackageCompiler compiler) {
        this.compiler = compiler;
    }

    public static void main(String... arguments) {
        PrintStream output = System.out;
        // Logging must not mix with the result.
        System.setOut(System.err);
        var compiler = new DefaultPackageCompiler(new DefaultExpressionCompiler(), DeclaredOperations.facts(), DeclaredOperations.catalogue());
        System.exit(new VerifyFormsMain(compiler).run(output, arguments));
    }

    int run(PrintStream output, String... arguments) {
        var words = Arrays.stream(arguments).filter(argument -> !argument.equals("--json")).toList();
        var directories = words.stream().skip(1).map(Path::of).toList();
        boolean verify = !words.isEmpty() && words.getFirst().equals("verify") && directories.size() == 1;
        boolean check = !words.isEmpty() && words.getFirst().equals("check") && !directories.isEmpty();
        if (!verify && !check) return impossible(USAGE);
        for (var directory : directories) if (!Files.isDirectory(directory)) return impossible("Not a directory: " + directory);
        if (verify) verify(directories.getFirst().toAbsolutePath().normalize());
        else check(directories);
        try {
            output.write((words.size() == arguments.length ? text() : result.toString() + '\n').getBytes(StandardCharsets.UTF_8));
            output.flush();
        } catch (IOException failure) {
            return impossible("The result cannot be written");
        }
        return problems.isEmpty() ? 0 : 1;
    }

    private static int impossible(String message) {
        System.err.println(message);
        return 2;
    }

    private void verify(Path directory) {
        Generation generation;
        try {
            generation = Generation.read(directory).compile(compiler);
        } catch (SpecException failure) {
            problem(Fault.of(failure), null, null);
            return;
        }
        result.put("generation", generation.name());
        var described = generation.describedSources();
        for (var installation : generation.installations()) {
            var fault = installation.fault();
            var unknown = new TreeSet<>(installation.texts("sources"));
            unknown.removeAll(described);
            if (fault == null && !unknown.isEmpty()) {
                fault = new Fault(HandlerState.STORAGE_MISMATCH, "REFERENCE", "inventory.json", "/sources", "does not describe " + String.join(", ", unknown));
            }
            if (fault == null && generation.inventory() != null) {
                fault = SourceGrantValidator.mismatches(installation.plan(), generation.inventory(), installation.isActive()).stream().findFirst()
                        .map(mismatch -> new Fault(HandlerState.STORAGE_MISMATCH, mismatch.problem().reason().name(), "inventory.json", "/sources/" + mismatch.source(),
                                mismatch.problem().getMessage())).orElse(null);
            }
            entry(installation.formId(), installation.release(), installation.manifest(), fault);
        }
    }

    private void check(List<Path> directories) {
        for (var directory : directories) {
            try {
                var plan = compiler.compile(directory);
                entry(plan.id(), plan.release(), plan.manifest(), null);
            } catch (SpecException failure) {
                entry(String.valueOf(directory.getFileName()), null, null, Fault.of(failure));
            }
        }
    }

    private void entry(String id, String release, String manifest, Fault fault) {
        packages.addObject().put("id", id).put("release", release).put("manifest", manifest)
                .put("state", (fault == null ? HandlerState.AVAILABLE : fault.state()).name()).put("detail", fault == null ? null : fault.detail());
        // The site itself withdrew a revoked release, so nothing has to be corrected.
        if (fault != null && fault.state() != HandlerState.REVOKED) problem(fault, id, manifest);
    }

    private void problem(Fault fault, String id, String manifest) {
        problems.addObject().put("file", fault.file()).put("pointer", fault.pointer()).put("rule", fault.rule()).put("message", fault.message())
                .put("id", id).put("manifest", manifest);
    }

    private String text() {
        var text = new StringBuilder();
        for (var entry : packages) {
            text.append(entry.get("state").textValue()).append(' ').append(entry.get("id").textValue());
            if (entry.get("release").isTextual()) text.append(' ').append(entry.get("release").textValue());
            if (entry.get("detail").isTextual()) text.append(": ").append(entry.get("detail").textValue());
            text.append('\n');
        }
        for (var problem : problems) {
            if (problem.get("id").isNull()) text.append(problem.get("rule").textValue()).append(' ').append(problem.get("file").textValue()).append(": ").append(problem.get("message").textValue()).append('\n');
        }
        return text.toString();
    }
}
