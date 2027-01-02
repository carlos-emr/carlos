/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/**
 * The compiled classes of the application, and which code a call in one of them can reach. Names are written as in a
 * class file: {@code io/github/carlos_emr/carlos/log/LogAction}.
 *
 * @since 2026-12-31
 */
final class CompiledClasses {

    private static final String OBJECT = "java/lang/Object";

    private final Map<String, Path> files = new TreeMap<>();
    private final Map<String, Set<String>> supertypes = new HashMap<>();
    private final Map<String, Set<String>> subtypes = new HashMap<>();
    private final Map<String, Set<String>> objects = new HashMap<>();
    private final Set<String> abstractTypes = new HashSet<>();
    private final Map<String, ClassNode> read = new HashMap<>();

    /** A method with the class that declares it. */
    record Code(ClassNode owner, MethodNode method) {
    }

    /** @param besides classes of a test that are looked at as if they belonged to the application, with the classes inside them */
    CompiledClasses(Class<?>... besides) {
        add(folder(PageDispatcherServlet.class), "");
        for (Class<?> one : besides) {
            add(folder(one), name(one));
        }
        files.forEach(this::readHeader);
    }

    static String name(Class<?> type) {
        return type.getName().replace('.', '/');
    }

    Set<String> names() {
        return files.keySet();
    }

    boolean has(String type) {
        return files.containsKey(type);
    }

    ClassNode node(String type) {
        return read.computeIfAbsent(type, name -> {
            ClassNode node = new ClassNode();
            reader(files.get(name)).accept(node, ClassReader.SKIP_FRAMES);
            return node;
        });
    }

    /** Everything that a type is, itself included; the classes of libraries end the search. */
    Set<String> supertypes(String type) {
        Set<String> found = new LinkedHashSet<>();
        List<String> open = new ArrayList<>(List.of(type));
        while (!open.isEmpty()) {
            String next = open.removeFirst();
            if (found.add(next)) {
                open.addAll(supertypes.getOrDefault(next, Set.of()));
            }
        }
        return found;
    }

    boolean is(String type, String supertype) {
        return supertypes(type).contains(supertype);
    }

    /** The classes of which an object of this type can be. */
    Set<String> objectsOf(String type) {
        return objects.computeIfAbsent(type, wanted -> {
            Set<String> found = new TreeSet<>();
            List<String> open = new ArrayList<>(List.of(wanted));
            Set<String> seen = new LinkedHashSet<>();
            while (!open.isEmpty()) {
                String next = open.removeLast();
                if (seen.add(next)) {
                    open.addAll(subtypes.getOrDefault(next, Set.of()));
                    if (!abstractTypes.contains(next)) {
                        found.add(next);
                    }
                }
            }
            return found;
        });
    }

    /** The code that runs when a method is called on an object of this class, found as the JVM does; null for code of a library. */
    Code code(String type, String name, String descriptor) {
        for (String at = type; has(at); at = node(at).superName) {
            for (MethodNode method : node(at).methods) {
                if (method.name.equals(name) && method.desc.equals(descriptor)) {
                    return (method.access & Opcodes.ACC_ABSTRACT) == 0 ? new Code(node(at), method) : null;
                }
            }
        }
        for (String inherited : supertypes(type)) {
            if (has(inherited) && (node(inherited).access & Opcodes.ACC_INTERFACE) != 0) {
                for (MethodNode method : node(inherited).methods) {
                    if (method.name.equals(name) && method.desc.equals(descriptor) && (method.access & Opcodes.ACC_ABSTRACT) == 0) {
                        return new Code(node(inherited), method);
                    }
                }
            }
        }
        return null;
    }

    private void add(Path folder, String start) {
        try (Stream<Path> all = Files.walk(folder)) {
            all.filter(file -> file.toString().endsWith(".class")).forEach(file -> {
                String name = folder.relativize(file).toString().replace('\\', '/').replaceFirst("\\.class$", "");
                if (name.equals(start) || start.isEmpty() || name.startsWith(start + "$")) {
                    files.put(name, file);
                }
            });
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private void readHeader(String name, Path file) {
        ClassReader header = reader(file);
        Set<String> above = new LinkedHashSet<>();
        if (header.getSuperName() != null && !header.getSuperName().equals(OBJECT)) {
            above.add(header.getSuperName());
        }
        above.addAll(Arrays.asList(header.getInterfaces()));
        if ((header.getAccess() & Opcodes.ACC_ABSTRACT) != 0) {
            abstractTypes.add(name);
        }
        supertypes.put(name, above);
        above.forEach(type -> subtypes.computeIfAbsent(type, _ -> new TreeSet<>()).add(name));
    }

    private static ClassReader reader(Path file) {
        try {
            return new ClassReader(Files.readAllBytes(file));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static Path folder(Class<?> type) {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
