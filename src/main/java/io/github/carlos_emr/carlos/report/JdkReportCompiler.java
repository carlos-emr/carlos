/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report;

import com.google.common.collect.ImmutableSetMultimap;
import com.google.common.reflect.ClassPath;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JasperReportsContext;
import net.sf.jasperreports.engine.design.CompiledClasses;
import net.sf.jasperreports.engine.design.JRAbstractJavaCompiler;
import net.sf.jasperreports.engine.design.JRClassGenerator;
import net.sf.jasperreports.engine.design.JRCompilationSourceCode;
import net.sf.jasperreports.engine.design.JRCompilationUnit;
import net.sf.jasperreports.engine.design.JRSourceCompileTask;

/**
 * Compile Java report expressions with the runtime JDK. Jasper's file-based compilers use
 * the same filenames for concurrent requests for the same report. Each invocation here
 * owns its sources, file manager and output bytes, including any nested evaluator classes.
 *
 * @since 2026-12-26
 */
public final class JdkReportCompiler extends JRAbstractJavaCompiler {
    // The defining loader sees WEB-INF/classes and WEB-INF/lib. Index names once per
    // deployment, without retaining jar handles, class bytes or request class loaders.
    private static final ClassLoader LOADER = JdkReportCompiler.class.getClassLoader();
    private static final ImmutableSetMultimap<String, String> PACKAGES = indexPackages();
    private static final String MEMORY_URI_PREFIX = "mem:///";

    /**
     * Creates an in-memory JDK report compiler bound to the given JasperReports context without
     * retaining generated Java sources on disk.
     *
     * @param context the JasperReports context supplying compiler configuration
     */
    public JdkReportCompiler(JasperReportsContext context) {
        super(context, false);
    }

    @Override
    protected void checkLanguage(String language) throws JRException {
        if (!"java".equals(language)) throw new JRException("Expected Java report expressions, got " + language);
    }

    @Override
    protected JRCompilationSourceCode generateSourceCode(JRSourceCompileTask task) throws JRException {
        return JRClassGenerator.generateClass(task);
    }

    @Override
    protected String getSourceFileName(String name) {
        return name + ".java";
    }

    @Override
    protected String compileUnits(JRCompilationUnit[] units, String classpath, File tempDir) throws JRException {
        var sources = collectSources(units);
        if (sources.isEmpty()) return null;

        var compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new JRException("CARLOS reports require jdk.compiler");
        var diagnostics = new DiagnosticCollector<JavaFileObject>();
        try (var files = compiler.getStandardFileManager(diagnostics, Locale.ROOT, StandardCharsets.UTF_8)) {
            // Leave platform modules to javac. Opening the entire WAR class path for each
            // task would consume hundreds of file descriptors per simultaneous printout.
            files.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of());
            var output = new ReportFiles(files);
            var compilerOutput = new StringWriter();
            var task = compiler.getTask(compilerOutput, output, diagnostics, List.of("-proc:none"), null, sources);
            if (!Boolean.TRUE.equals(task.call())) {
                throw new JRException("Failed to compile report "
                        + formatCompilationErrors(diagnostics, compilerOutput, sources.getFirst().getName()));
            }
            var classes = new HashMap<String, byte[]>();
            output.buffers.forEach((name, bytes) -> classes.put(name, bytes.toByteArray()));
            var compiled = new CompiledClasses(classes);
            for (var unit : units) {
                if (unit.hasSource()) unit.setCompileData(compiled);
            }
            return null;
        } catch (IOException e) {
            throw new JRException("Cannot compile report " + sources.getFirst().getName(), e);
        }
    }

    private List<JavaFileObject> collectSources(JRCompilationUnit[] units) {
        var sources = new ArrayList<JavaFileObject>();
        for (var unit : units) {
            if (unit.hasSource()) {
                URI uri = URI.create(MEMORY_URI_PREFIX + getSourceFileName(unit.getCompileName()));
                sources.add(SimpleJavaFileObject.forSource(uri, unit.getSourceCode()));
            }
        }
        return sources;
    }

    private static String formatCompilationErrors(DiagnosticCollector<JavaFileObject> diagnostics,
                                                  StringWriter compilerOutput, String fallbackName) {
        var message = new StringBuilder();
        for (var diagnostic : diagnostics.getDiagnostics()) {
            if (diagnostic.getKind() == Diagnostic.Kind.ERROR) {
                var source = diagnostic.getSource();
                message.append(source == null ? fallbackName : source.getName())
                        .append(':').append(diagnostic.getLineNumber()).append(' ')
                        .append(diagnostic.getMessage(Locale.ROOT)).append('\n');
            }
        }
        if (message.isEmpty()) {
            String extra = compilerOutput.toString().trim();
            message.append(extra.isEmpty() ? fallbackName : extra);
        }
        return message.toString();
    }

    private static ImmutableSetMultimap<String, String> indexPackages() {
        var index = ImmutableSetMultimap.<String, String>builder();
        try {
            for (var type : ClassPath.from(LOADER).getAllClasses()) {
                index.put(type.getPackageName(), type.getName());
            }
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
        return index.build();
    }

    private static final class ApplicationClass extends SimpleJavaFileObject {
        private final String binaryName;

        ApplicationClass(String name) {
            super(URI.create(MEMORY_URI_PREFIX + name.replace('.', '/') + ".class"), Kind.CLASS);
            binaryName = name;
        }

        @Override
        public InputStream openInputStream() throws IOException {
            String resource = binaryName.replace('.', '/') + ".class";
            var input = LOADER.getResourceAsStream(resource);
            if (input == null) throw new FileNotFoundException(resource);
            return input;
        }
    }

    private static final class ReportFiles extends ForwardingJavaFileManager<StandardJavaFileManager> {
        private final HashMap<String, ByteArrayOutputStream> buffers = new HashMap<>();

        ReportFiles(StandardJavaFileManager files) {
            super(files);
        }

        @Override
        public Iterable<JavaFileObject> list(Location location, String pkg, Set<JavaFileObject.Kind> kinds,
                                             boolean recurse) throws IOException {
            if (location != StandardLocation.CLASS_PATH || !kinds.contains(JavaFileObject.Kind.CLASS)) {
                return super.list(location, pkg, kinds, recurse);
            }
            var names = recurse ? PACKAGES.keySet().stream()
                    .filter(key -> pkg.isEmpty() || key.equals(pkg) || key.startsWith(pkg + "."))
                    .flatMap(key -> PACKAGES.get(key).stream()) : PACKAGES.get(pkg).stream();
            return names.<JavaFileObject>map(ApplicationClass::new).toList();
        }

        @Override
        public String inferBinaryName(Location location, JavaFileObject file) {
            return file instanceof ApplicationClass type ? type.binaryName : super.inferBinaryName(location, file);
        }

        @Override
        public JavaFileObject getJavaFileForOutput(Location location, String name, JavaFileObject.Kind kind,
                                                   FileObject sibling) {
            var buffer = new ByteArrayOutputStream();
            buffers.put(name, buffer);
            return new SimpleJavaFileObject(URI.create(MEMORY_URI_PREFIX + name.replace('.', '/') + kind.extension), kind) {
                @Override
                public OutputStream openOutputStream() {
                    return buffer;
                }
            };
        }
    }
}
