/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.drools;

import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.zip.Deflater;
import javax.tools.ToolProvider;

import net.sf.jasperreports.engine.JRException;
import net.sf.jasperreports.engine.JRParameter;
import net.sf.jasperreports.engine.JRTextField;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.fill.JRBaseFiller;
import net.sf.jasperreports.engine.fill.JRFillObjectFactory;
import net.sf.jasperreports.engine.fill.JRFillParameter;
import net.sf.jasperreports.engine.type.WhenResourceMissingTypeEnum;

/**
 * Installs the KIE build class loader and verifies both runtime compilers before Spring loads
 * clinical rules.
 *
 * @since 2026-12-26
 */
public final class CompilerStartupListener implements ServletContextListener {
    private final AtomicReference<Path> archive = new AtomicReference<>();
    private final AtomicReference<URLClassLoader> loader = new AtomicReference<>();

    /**
     * Verifies {@code jdk.compiler}, an unpacked {@code WEB-INF/classes} directory, and a writable
     * {@link ServletContext#TEMPDIR}, packages application {@code .class} files into a temporary
     * jar for KIE's native compiler, registers the build loader on {@link DroolsHelper}, and runs a
     * rule-and-report compilation self-check. Cleans up any created resources and throws
     * {@link IllegalStateException} to fail deployment cleanly when any prerequisite or check fails.
     *
     * @param event servlet context initialization event
     */
    @Override
    public void contextInitialized(ServletContextEvent event) {
        ServletContext context = event.getServletContext();
        try {
            if (ToolProvider.getSystemJavaCompiler() == null) {
                throw new IllegalStateException("System Java compiler unavailable");
            }
            String classes = context.getRealPath("/WEB-INF/classes");
            if (classes == null) {
                throw new IOException("CARLOS requires an unpacked WEB-INF/classes directory");
            }
            File work = (File) context.getAttribute(ServletContext.TEMPDIR);
            if (work == null) {
                throw new IOException("ServletContext.TEMPDIR is missing");
            }
            Path workDir = work.toPath();
            sweepStaleArchives(workDir, context);
            Path createdArchive = Files.createTempFile(workDir, "carlos-rules-", ".jar");
            archive.set(createdArchive);
            writeClasses(Path.of(classes), createdArchive);
            // Parent first: a rule must accept the very same fact class the application uses.
            URLClassLoader createdLoader = new URLClassLoader(
                    new URL[]{createdArchive.toUri().toURL()}, context.getClassLoader());
            loader.set(createdLoader);
            DroolsHelper.setBuildLoader(createdLoader);
            verifyCompilers();
        } catch (Exception | LinkageError failure) {
            contextDestroyed(event);
            throw new IllegalStateException("CARLOS report and rule compilation failed. Check Java 25 with "
                    + "jdk.compiler, unpacked WEB-INF/classes and the writable Tomcat work directory.", failure);
        }
    }

    private static void sweepStaleArchives(Path workDir, ServletContext context) {
        try (var stale = Files.newDirectoryStream(workDir, "carlos-rules-*.jar")) {
            for (Path candidate : stale) {
                if (!Files.isSymbolicLink(candidate) && Files.isRegularFile(candidate, LinkOption.NOFOLLOW_LINKS)) {
                    try {
                        Files.deleteIfExists(candidate);
                    } catch (IOException e) {
                        context.log("Failed to remove stale CARLOS rule compiler archive " + candidate.getFileName(), e);
                    }
                }
            }
        } catch (IOException e) {
            context.log("Failed to remove stale CARLOS rule compiler archives", e);
        }
    }

    // KIE's native compiler discovers classes in jars by looking up package directories.
    // Keep this copy off the web application class path, and never copy configuration or data.
    private static void writeClasses(Path classes, Path archive) throws IOException {
        try (var out = new JarOutputStream(Files.newOutputStream(archive)); var paths = Files.walk(classes)) {
            out.setLevel(Deflater.NO_COMPRESSION);
            for (var file : (Iterable<Path>) paths::iterator) {
                if (file.equals(classes) || Files.isSymbolicLink(file)) continue;
                String name = classes.relativize(file).toString().replace(File.separatorChar, '/');
                if (Files.isDirectory(file, LinkOption.NOFOLLOW_LINKS)) {
                    out.putNextEntry(new JarEntry(name + "/"));
                } else if (name.endsWith(".class") && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                    out.putNextEntry(new JarEntry(name));
                    Files.copy(file, out);
                }
            }
        }
    }

    private static void verifyCompilers() throws DroolsCompilationException, JRException {
        var fact = new MeasurementDSHelper();
        var rules = DroolsHelper.createKieBaseFromDrl("""
                package rules;
                import io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper;
                rule "compiler check"
                when
                    m : MeasurementDSHelper()
                then
                    m.setInRange(true);
                end
                """);
        rules.newStatelessKieSession().execute(fact);
        if (!fact.isInRange()) throw new IllegalStateException("Startup rule did not fire");

        String template = """
                <jasperReport name="compilerCheck">
                    <parameter name="fact" class="io.github.carlos_emr.carlos.encounter.oscarMeasurements.util.MeasurementDSHelper"/>
                    <detail><band height="30">
                        <element kind="textField" x="0" y="0" width="100" height="30">
                            <expression>$P{fact}.isInRange() ? "OK" : "FAIL"</expression>
                        </element>
                    </band></detail>
                </jasperReport>
                """;
        var report = JasperCompileManager.compileReport(new ByteArrayInputStream(template.getBytes(StandardCharsets.UTF_8)));
        // Load and run the compiled expression evaluator directly without JasperFillManager, which
        // initializes AWT's native font manager (libfontmanager/libharfbuzz) and is unnecessary for
        // verifying Java compilation on minimal headless Tomcat containers. Uses JasperReports
        // 7.1.0 protected fill constructors; RuntimeCompilerUnitTest guards upgrades.
        var evaluator = JasperCompileManager.loadEvaluator(report);
        var factory = new JRFillObjectFactory((JRBaseFiller) null, null);
        var parameters = new HashMap<String, JRFillParameter>();
        for (JRParameter parameter : report.getParameters()) {
            var fillParameter = new StartupParameter(parameter, factory);
            if ("fact".equals(parameter.getName())) {
                fillParameter.setValue(fact);
            }
            parameters.put(parameter.getName(), fillParameter);
        }
        evaluator.init(parameters, Map.of(), Map.of(), WhenResourceMissingTypeEnum.NULL, false);
        if (!(report.getDetailSection().getBands()[0].getElements()[0] instanceof JRTextField textField)
                || !"OK".equals(evaluator.evaluate(textField.getExpression()))) {
            throw new IllegalStateException("Startup report did not evaluate the rule result");
        }
    }

    private static final class StartupParameter extends JRFillParameter {
        StartupParameter(JRParameter parameter, JRFillObjectFactory factory) {
            super(parameter, factory);
        }
    }

    /**
     * Unregisters the KIE build class loader from {@link DroolsHelper}, closes it, and deletes the
     * temporary rule-compilation jar from the servlet work directory. Safe to invoke more than once.
     *
     * @param event servlet context destruction event
     */
    @Override
    public void contextDestroyed(ServletContextEvent event) {
        URLClassLoader activeLoader = loader.getAndSet(null);
        if (activeLoader != null) {
            DroolsHelper.setBuildLoader(null);
            try {
                activeLoader.close();
            } catch (IOException e) {
                event.getServletContext().log("Failed to close the CARLOS rule compiler class loader", e);
            }
        }
        Path activeArchive = archive.getAndSet(null);
        if (activeArchive != null) {
            try {
                Files.deleteIfExists(activeArchive);
            } catch (IOException e) {
                event.getServletContext().log("Failed to delete the CARLOS rule compiler archive", e);
            }
        }
    }
}
