/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.app;

import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.lang.classfile.ClassFile;
import java.lang.classfile.constantpool.FieldRefEntry;
import java.lang.classfile.constantpool.MemberRefEntry;
import java.lang.classfile.constantpool.Utf8Entry;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import org.apache.catalina.startup.Tomcat;
import org.hibernate.Session;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;

import static org.assertj.core.api.Assertions.assertThat;

/** The application owns a limited subset of Jakarta Transactions, including on the CDS class path. */
@Tag("unit")
class TransactionApiPackagingUnitTest {
    private static final ClassLoader LOADER = CarlosDataSource.class.getClassLoader();
    private static final Pattern TYPE = Pattern.compile("jakarta[./]transaction[./][A-Z][A-Za-z0-9_$]*");

    @Test
    void shouldLoadOnlyApplicationDefinitions_forThePinnedSources() throws Exception {
        Path root = Path.of("third-party/tomcat-transaction/src/main/java/jakarta/transaction");
        try (var files = Files.list(root)) {
            var names = files.filter(file -> file.toString().endsWith(".java")).toList();
            assertThat(names).hasSize(15);
            for (Path file : names) {
                String name = "jakarta.transaction." + file.getFileName().toString().replace(".java", "");
                Class<?> type = Class.forName(name, false, LOADER);
                assertThat(type.getClassLoader()).isSameAs(LOADER);
                assertThat(type.getProtectionDomain().getCodeSource().getLocation())
                        .isEqualTo(CarlosDataSource.class.getProtectionDomain().getCodeSource().getLocation());
                assertThat(Collections.list(LOADER.getResources(name.replace('.', '/') + ".class"))).hasSize(1);
            }
        }
        assertThat(LOADER.getResource("jakarta/transaction/Transactional.class")).isNull();
    }

    @Test
    void shouldResolveTransactionTypesAndMembers_inFrameworkBytecode() throws Exception {
        // Include descriptors, signatures and reflective names. Class constants alone miss
        // types used only as method arguments or return values.
        Set<String> hibernate = references(Session.class);
        assertThat(hibernate).hasSize(10).contains("jakarta.transaction.Synchronization");
        references(JpaTransactionManager.class);
        references(Tomcat.class);
        references(AnnotationTransactionAttributeSource.class);
    }

    private static Set<String> references(Class<?> anchor) throws Exception {
        var location = anchor.getProtectionDomain().getCodeSource().getLocation();
        Set<String> types = new HashSet<>();
        try (var jar = new JarFile(Path.of(location.toURI()).toFile())) {
            for (var entry : Collections.list(jar.entries())) {
                if (!entry.getName().endsWith(".class")) continue;
                try (var input = jar.getInputStream(entry)) {
                    var model = ClassFile.of().parse(input.readAllBytes());
                    for (var item : model.constantPool()) {
                        if (item instanceof Utf8Entry text) {
                            var match = TYPE.matcher(text.stringValue());
                            while (match.find()) {
                                String type = match.group().replace('/', '.');
                                if (anchor == AnnotationTransactionAttributeSource.class
                                        && type.equals("jakarta.transaction.Transactional")
                                        && optionalSpringConsumer(entry.getName())) continue;
                                if (types.add(type)) Class.forName(type, false, LOADER);
                            }
                        } else if (item instanceof MemberRefEntry ref
                                && ref.owner().asInternalName().startsWith("jakarta/transaction/")) {
                            verifyMember(ref);
                        }
                    }
                }
            }
        }
        return types;
    }

    // Spring detects the absent annotation conditionally. Review new consumers on upgrades.
    private static boolean optionalSpringConsumer(String path) {
        return switch (path) {
            case "org/springframework/transaction/annotation/AnnotationTransactionAttributeSource.class",
                 "org/springframework/transaction/annotation/JtaTransactionAnnotationParser.class",
                 "org/springframework/transaction/annotation/TransactionBeanRegistrationAotProcessor.class",
                 "org/springframework/transaction/annotation/TransactionManagementConfigurationSelector.class",
                 "org/springframework/transaction/config/AnnotationDrivenBeanDefinitionParser.class" -> true;
            default -> false;
        };
    }

    private static void verifyMember(MemberRefEntry ref) throws ReflectiveOperationException {
        Class<?> owner = Class.forName(ref.owner().asInternalName().replace('/', '.'), false, LOADER);
        String name = ref.name().stringValue();
        String descriptor = ref.type().stringValue();
        if (ref instanceof FieldRefEntry) {
            assertThat(owner.getField(name).getType().descriptorString()).isEqualTo(descriptor);
        } else {
            var type = MethodType.fromMethodDescriptorString(descriptor, LOADER);
            if ("<init>".equals(name)) {
                MethodHandles.publicLookup().findConstructor(owner, type);
            } else {
                MethodHandles.publicLookup().findVirtual(owner, name, type);
            }
        }
    }
}
