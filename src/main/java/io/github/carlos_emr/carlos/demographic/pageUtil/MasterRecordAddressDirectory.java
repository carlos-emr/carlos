/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

import com.google.common.base.Ascii;
import jakarta.annotation.PreDestroy;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;

/**
 * Read-only, application-scoped postal and civic directory. Only the ZIP directory is
 * retained. Each lookup streams a single partition and discards the query and results.
 */
@Service
public final class MasterRecordAddressDirectory implements AutoCloseable {
    private static final Pattern POSTAL = Pattern.compile("[A-Z][0-9][A-Z][0-9][A-Z][0-9]");
    private static final Pattern CIVIC = Pattern.compile("^([1-9][0-9]{0,8})(?=[A-Z]? )");
    private static final Pattern PROVINCE = Pattern.compile("[A-Z]{2}");
    private static final int LIMIT = 12;
    private final Path path;
    private ZipFile index;

    /** A civic suggestion. Unit numbers belong to the person entering the address. */
    public record Address(String address, String city, String province, String postal) { }

    /** Read from the Debian package, or a corresponding local index in a WAR deployment. */
    public MasterRecordAddressDirectory() {
        this(Path.of(System.getProperty("carlos.addressIndex", "/usr/share/carlos-emr/addresses.zip")));
    }

    MasterRecordAddressDirectory(Path path) {
        this.path = path;
    }

    private synchronized ZipFile directory() throws IOException {
        if (index == null) {
            ZipFile file = new ZipFile(path.toFile());
            try {
                if (file.getEntry("nar-202606-v1") == null) {
                    throw new IOException("Unsupported Canadian address index");
                }
            } catch (IOException | RuntimeException e) {
                try {
                    file.close();
                } catch (IOException suppressed) {
                    e.addSuppressed(suppressed);
                }
                throw e;
            }
            index = file;
        }
        return index;
    }

    /** Close the shared read-only reference file when the application is undeployed. */
    @Override
    @PreDestroy
    public synchronized void close() throws IOException {
        if (index != null) {
            ZipFile open = index;
            index = null;
            open.close();
        }
    }

    private static String fold(String value) {
        return Ascii.toUpperCase(StringUtils.stripAccents(value.strip()));
    }

    /**
     * Look up an exact postal code, optionally followed by a comma and civic prefix,
     * or a civic number and street prefix, optionally followed by a comma and city.
     * @param input search text, never a name or chart identifier
     * @param region two-letter Canadian province for street searches
     * @return up to twelve matches, preserving original accents and spelling
     * @throws IOException if the installed reference cannot be read
     * @throws IllegalArgumentException for incomplete or malformed searches
     */
    public List<Address> search(String input, String region) throws IOException {
        if (input == null || input.length() > 120 || input.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException();
        }
        String[] parts = fold(input).split(",", 2);
        String term = parts[0].strip();
        String extra = parts.length == 2 ? parts[1].strip() : "";
        String code = term.replace(" ", "");
        boolean postal = POSTAL.matcher(code).matches();
        String key;
        if (postal) {
            key = code.substring(0, 3);
        } else {
            var civic = CIVIC.matcher(term);
            if (region == null || !PROVINCE.matcher(region).matches() || !civic.find()
                    || term.length() < civic.end() + 3) {
                throw new IllegalArgumentException();
            }
            String number = civic.group();
            key = region + number.substring(Math.max(0, number.length() - 3));
        }
        ZipFile file = directory();
        var entry = file.getEntry(key);
        if (entry == null) {
            return List.of();
        }
        List<Address> matches = new ArrayList<>(LIMIT);
        try (var reader = new BufferedReader(new InputStreamReader(file.getInputStream(entry), StandardCharsets.UTF_8))) {
            String line;
            while (matches.size() < LIMIT && (line = reader.readLine()) != null) {
                if (postal && !line.startsWith(code + "\t")) {
                    continue;
                }
                String[] fields = line.split("\t", -1);
                if (fields.length != 4 || !POSTAL.matcher(fields[0]).matches()
                        || !PROVINCE.matcher(fields[1]).matches() || fields[2].isBlank() || fields[3].isBlank()) {
                    throw new IOException("Invalid Canadian address record");
                }
                if (fold(fields[3]).startsWith(postal ? extra : term)
                        && (postal || fold(fields[2]).startsWith(extra))) {
                    String formatted = fields[0].substring(0, 3) + " " + fields[0].substring(3);
                    matches.add(new Address(fields[3], fields[2], fields[1], formatted));
                }
            }
        }
        return List.copyOf(matches);
    }
}
