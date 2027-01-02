/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.InputStream;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.constantpool.Utf8Entry;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import io.github.carlos_emr.carlos.lab.pageUtil.LabValuesController;
import io.github.carlos_emr.carlos.security.MfaController;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * No other class uses the class of a page controller, whether it is a service, a filter, a form or another controller,
 * and no JSP or XML file names one: what a controller shares with them is in a class of its own. The rule covers the
 * classes that a controller extends and the classes inside it.
 *
 * <p>The compiled classes show every use, also the use of a constant whose value the compiler has copied. In the other
 * files a comment may name a controller.
 *
 * <p>{@code controllers-used-by-controllers.txt} has the uses that are left. It only gets shorter.
 *
 * @since 2026-12-29
 */
@Tag("unit")
@DisplayName("Use of page controllers by other code")
class PageControllerUsersUnitTest {

    private static final Path KNOWN_USES = Path.of("src/test/resources/mvc/controllers-used-by-controllers.txt");
    private static final String WHAT_TO_DO = "Move the constant, method or type out of the page controller into the class"
            + " that it belongs to, or into a small class of its own, and use it from there";

    /** A class of the application in a compiled class, without the classes inside it. */
    private static final Pattern COMPILED_NAME = Pattern.compile("io/github/carlos_emr/[\\w/]+");
    private static final Pattern WORD = Pattern.compile("\\w+");

    /** The slashes of an address and the star of {@code image/*} start no comment, and a scriptlet ends its last one. */
    private static final Pattern JSP_COMMENT =
            Pattern.compile("(?s)<%--.*?--%>|(?<![\\w\"'])/\\*.*?\\*/|(?<![:\"'])//.*?(?=%>|\\n|\\z)");
    private static final Pattern XML_COMMENT = Pattern.compile("(?s)<!--.*?-->");

    /** Each controller and each class that one extends, with itself and the classes that it extends in turn. */
    private static Map<String, Set<String>> compiledNames;
    private static Set<String> simpleNames;

    @BeforeAll
    static void findControllers() {
        List<Class<?>> types = PageControllers.all().stream().flatMap(PageControllerUsersUnitTest::withSuperclasses)
                .distinct().toList();
        compiledNames = types.stream().collect(Collectors.toMap(PageControllerUsersUnitTest::compiledName,
                type -> withSuperclasses(type).map(PageControllerUsersUnitTest::compiledName).collect(Collectors.toSet())));
        simpleNames = types.stream().map(Class::getSimpleName).collect(Collectors.toSet());
    }

    @AfterAll
    static void clearControllers() {
        compiledNames = null;
        simpleNames = null;
    }

    @Test
    void shouldUseNoPageController_inAnyOtherClass() throws IOException, URISyntaxException {
        List<Path> classes = files(Path.of(PageDispatcherServlet.class.getProtectionDomain().getCodeSource().getLocation().toURI()), "class");
        List<String> uses = new ArrayList<>();
        for (Path file : classes) {
            uses.addAll(usesIn(Files.readAllBytes(file)));
        }
        List<String> known = Files.readAllLines(KNOWN_USES).stream().filter(line -> !line.startsWith("#")).toList();

        assertThat(classes).hasSizeGreaterThan(5_000);
        assertThat(uses).as("%s. When a use is gone, delete its line in %s", WHAT_TO_DO, KNOWN_USES)
                .containsExactlyInAnyOrderElementsOf(known);
    }

    @Test
    void shouldNameNoPageController_inAnyPageOrXmlFile() throws IOException {
        List<Path> pages = files(Path.of("src/main"), "jspf?|tagx?|tld|xml");
        List<String> uses = new ArrayList<>();
        for (Path file : pages) {
            uses.addAll(usesIn(file.toString(), Files.readString(file, StandardCharsets.ISO_8859_1)));
        }

        assertThat(pages).hasSizeGreaterThan(1_000);
        assertThat(uses).as(WHAT_TO_DO).isEmpty();
    }

    @Test
    void shouldFindEachUse_inCompiledClasses() throws IOException {
        assertThat(usesIn(compiled(ReadsConstant.class))).singleElement().asString()
                .endsWith("$ReadsConstant uses io/github/carlos_emr/carlos/lab/pageUtil/LabValuesController");
        assertThat(usesIn(compiled(InTypeArgument.class))).singleElement().asString()
                .endsWith("$InTypeArgument uses io/github/carlos_emr/carlos/security/MfaController");
        assertThat(usesIn(compiled(InAnnotation.class))).singleElement().asString()
                .endsWith("$InAnnotation uses io/github/carlos_emr/carlos/security/MfaController");
        assertThat(usesIn(compiled(MfaController.class))).isEmpty();
    }

    @Test
    void shouldFindEachUse_inPagesAndXmlFiles() {
        assertThat(usesIn("a.jsp", "<%@ page import=\"io.github.carlos_emr.carlos.security.MfaController\" %>"))
                .containsExactly("a.jsp names MfaController");
        assertThat(usesIn("a.jsp", "<input accept=\"image/*\"> <a href=\"https://example.org\"><!-- <%= MfaController.NAME %> --> /* */"))
                .containsExactly("a.jsp names MfaController");
        assertThat(usesIn("a.jsp", "<% // the reason %><%= MfaController.NAME %>")).containsExactly("a.jsp names MfaController");
        assertThat(usesIn("a.jsp", "<%-- MfaController --%><% // MfaController\n /* MfaController */ %>")).isEmpty();
        assertThat(usesIn("a.xml", "<!-- one bean --><bean class=\"io.github.carlos_emr.carlos.security.MfaController\"/>"))
                .containsExactly("a.xml names MfaController");
        assertThat(usesIn("a.xml", "<!-- MfaController -->")).isEmpty();
    }

    /** A class and those that it extends, up to the one that the page servlet's own package offers to controllers. */
    private static Stream<Class<?>> withSuperclasses(Class<?> controller) {
        return Stream.iterate(controller,
                type -> type != Object.class && type.getPackage() != PageDispatcherServlet.class.getPackage(),
                Class::getSuperclass);
    }

    private static String compiledName(Class<?> type) {
        return type.getName().replace('.', '/');
    }

    private static List<Path> files(Path folder, String endings) throws IOException {
        Pattern wanted = Pattern.compile(".*\\.(" + endings + ")");
        try (Stream<Path> files = Files.walk(folder)) {
            return files.filter(file -> wanted.matcher(file.getFileName().toString()).matches()).sorted().toList();
        }
    }

    /** The other page controllers that a compiled class refers to, also in a signature or an annotation. */
    private static List<String> usesIn(byte[] compiled) {
        ClassModel type = ClassFile.of().parse(compiled);
        String user = type.thisClass().asInternalName();
        Set<String> own = compiledNames.getOrDefault(user.replaceFirst("\\$.*", ""), Set.of());
        return StreamSupport.stream(type.constantPool().spliterator(), false)
                .filter(Utf8Entry.class::isInstance).map(entry -> ((Utf8Entry) entry).stringValue())
                .flatMap(text -> COMPILED_NAME.matcher(text).results()).map(MatchResult::group)
                .filter(compiledNames::containsKey).filter(used -> !own.contains(used)).distinct()
                .map(used -> user + " uses " + used).toList();
    }

    /** The page controllers that a page or an XML file names outside its comments. */
    private static List<String> usesIn(String file, String text) {
        Pattern comment = file.endsWith(".xml") || file.endsWith(".tld") ? XML_COMMENT : JSP_COMMENT;
        return WORD.matcher(comment.matcher(text).replaceAll(" ")).results().map(MatchResult::group)
                .filter(simpleNames::contains).distinct().map(used -> file + " names " + used).toList();
    }

    private static byte[] compiled(Class<?> type) throws IOException {
        try (InputStream file = type.getResourceAsStream(type.getName().substring(type.getPackageName().length() + 1) + ".class")) {
            return file.readAllBytes();
        }
    }

    private static final class ReadsConstant {

        String attribute() {
            return LabValuesController.MEDICATIONS_ALLOWED;
        }
    }

    private interface InTypeArgument {

        Supplier<? extends MfaController> controller();
    }

    @Names(MfaController.class)
    private static final class InAnnotation {
    }

    private @interface Names {

        Class<?> value();
    }
}
