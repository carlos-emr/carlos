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
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import javax.tools.ToolProvider;

import net.sf.jasperreports.engine.JREmptyDataSource;
import net.sf.jasperreports.engine.JRPrintText;
import net.sf.jasperreports.engine.JasperCompileManager;
import net.sf.jasperreports.engine.JasperFillManager;

/** Install the KIE build loader and exercise both compilers before Spring loads clinical rules. */
public final class CompilerStartupListener implements ServletContextListener {
    private Path archive;
    private URLClassLoader loader;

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
            archive = Files.createTempFile(work.toPath(), "carlos-rules-", ".jar");
            writeClasses(Path.of(classes), archive);
            // Parent first: a rule must accept the very same fact class the application uses.
            loader = new URLClassLoader(new URL[]{archive.toUri().toURL()}, context.getClassLoader());
            DroolsHelper.setBuildLoader(loader);
            verifyCompilers();
        } catch (Exception | LinkageError failure) {
            contextDestroyed(event);
            throw new IllegalStateException("CARLOS report and rule compilation failed. Check Java 25 with "
                    + "jdk.compiler, unpacked WEB-INF/classes and the writable Tomcat work directory.", failure);
        }
    }

    // KIE's native compiler discovers classes in jars by looking up package directories.
    // Keep this copy off the web application class path, and never copy configuration or data.
    private static void writeClasses(Path classes, Path archive) throws IOException {
        try (var out = new JarOutputStream(Files.newOutputStream(archive)); var paths = Files.walk(classes)) {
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

    private static void verifyCompilers() throws Exception {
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
        var params = new HashMap<String, Object>();
        params.put("fact", fact);
        var print = JasperFillManager.fillReport(report, params, new JREmptyDataSource());
        if (!(print.getPages().getFirst().getElements().getFirst() instanceof JRPrintText text)
                || !"OK".equals(text.getFullText())) {
            throw new IllegalStateException("Startup report did not evaluate the rule result");
        }
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        if (loader != null) {
            DroolsHelper.setBuildLoader(null);
            try {
                loader.close();
            } catch (IOException e) {
                event.getServletContext().log("Failed to close the CARLOS rule compiler class loader", e);
            }
        }
        if (archive != null) {
            try {
                Files.deleteIfExists(archive);
            } catch (IOException e) {
                event.getServletContext().log("Failed to delete the CARLOS rule compiler archive", e);
            }
        }
    }
}
