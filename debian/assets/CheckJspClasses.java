// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors

package io.github.carlos_emr.carlos.deb;

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.NestMembersAttribute;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/**
 * Checks cached JSP classes for short writes and missing companions before
 * Tomcat starts, without loading the generated servlets or their dependencies.
 *
 * @since 2026-12-29
 */
public final class CheckJspClasses {
    private CheckJspClasses() {
    }

    /**
     * Checks one batch of generated classes. A zero exit status permits reuse.
     * Any nonzero status tells the launcher to discard the entire JSP cache.
     *
     * @param paths String[] paths to class files selected by the Tomcat launcher
     */
    public static void main(String[] paths) {
        ClassFile reader = ClassFile.of();
        try {
            for (String path : paths) {
                check(reader, Path.of(path));
            }
        } catch (IOException | IllegalArgumentException failure) {
            System.err.println("carlos-emr: unreadable or incomplete JSP classes, rebuilding the cache");
            System.exit(1);
        }
    }

    private static void check(ClassFile reader, Path file) throws IOException {
        // Parsing is lazy. Read through the final attribute table, even
        // when there are no nested classes.
        var model = reader.parse(file);
        for (var attribute : model.attributes()) {
            // Running out of inodes can leave the servlet intact but a
            // companion class missing altogether. Nestmates share a package.
            if (attribute instanceof NestMembersAttribute nest) {
                for (var member : nest.nestMembers()) {
                    String name = Path.of(member.asInternalName()).getFileName() + ".class";
                    if (!Files.isRegularFile(file.resolveSibling(name), LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Missing JSP companion class");
                    }
                }
            }
        }
    }
}
