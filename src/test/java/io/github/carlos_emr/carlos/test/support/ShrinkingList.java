/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.test.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A recorded list of what still breaks a rule. A new line fails the test, and so does a line that is no longer true, so
 * the list can only get shorter.
 *
 * @param file the list: comments that begin with {@code #}, then one sorted line for each case
 * @since 2026-12-31
 */
public record ShrinkingList(Path file) {

    /** With this property set to {@code true}, lines that are done are taken off the list, unless there are new ones. */
    public static final String SHORTEN = "carlos.shortenLists";

    /** With this property set to {@code true}, new lines take the place of lines that are done. That run fails and names both. */
    public static final String RENAME = "carlos.renameInLists";

    /** @param found every case that breaks the rule now */
    public void compare(Set<String> found) throws IOException {
        compare(found, Boolean.getBoolean(SHORTEN), Boolean.getBoolean(RENAME));
    }

    void compare(Set<String> found, boolean shorten, boolean rename) throws IOException {
        List<String> all = Files.readAllLines(file);
        Set<String> added = new TreeSet<>(found);
        all.forEach(added::remove);
        Set<String> done = all.stream().filter(line -> !line.startsWith("#") && !found.contains(line)).collect(Collectors.toCollection(TreeSet::new));

        if (rename && !added.isEmpty() && added.size() <= done.size()) {
            write(all, found);
            throw new AssertionError("%nTaken off %s:%n%s%nRecorded in their place. Each may only be one of them with another name:%n%s%nThe next run passes."
                    .formatted(file, lines(done), lines(added)));
        }
        if (shorten && added.isEmpty()) {
            write(all, found);
        } else if (!added.isEmpty() || !done.isEmpty()) {
            throw new AssertionError("%nNew, to be repaired in the code, or recorded with -D%s=true if it only has another name:%n%s%nDone, to be taken off %s with -D%s=true:%n%s"
                    .formatted(RENAME, lines(added), file, SHORTEN, lines(done)));
        }
    }

    private void write(List<String> before, Set<String> lines) throws IOException {
        Files.write(file, Stream.concat(before.stream().filter(line -> line.startsWith("#")), lines.stream().sorted()).toList());
    }

    private static String lines(Set<String> lines) {
        return lines.isEmpty() ? "  nothing" : "  " + String.join("%n  ".formatted(), lines);
    }
}
