// SPDX-License-Identifier: AGPL-3.0-or-later
// Copyright (C) 2026 CARLOS Contributors

import java.io.IOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.attribute.NestMembersAttribute;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

/** Reject short writes without loading the generated servlets or their dependencies. */
public final class CheckJspClasses {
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
