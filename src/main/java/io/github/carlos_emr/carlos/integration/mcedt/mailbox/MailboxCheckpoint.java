/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.mcedt.mailbox;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.apache.commons.lang3.StringUtils;

/**
 * Remembers, for each MCEDT billing number, the newest ministry file the automatic download has
 * fetched. Every file with a higher number is still to be downloaded.
 *
 * <p>The numbers are kept in the file named by {@code mcedt.last.downloadedID.file}, in the inbox,
 * one {@code billing number=file number} on a line. Each billing number needs its own: with one for
 * the whole clinic, a file fetched for one billing number hid the older files of another whose list
 * could not be read that day.</p>
 *
 * @since 2026-12-25
 */
final class MailboxCheckpoint {
    /** Two downloads at once must not each write the file without the other's number. */
    private static final Object LOCK = new Object();

    private MailboxCheckpoint() {
    }

    /** The newest file fetched for a billing number; zero when none was. */
    static BigInteger newest(String serviceId) throws IOException {
        synchronized (LOCK) {
            return read().getOrDefault(serviceId, BigInteger.ZERO);
        }
    }

    /** Records a fetched file. A file older than the one recorded, downloaded a second time, changes nothing. */
    static void advance(String serviceId, BigInteger resourceId) throws IOException {
        synchronized (LOCK) {
            Map<String, BigInteger> newest = read();
            newest.merge(serviceId, resourceId, BigInteger::max);
            List<String> lines = newest.entrySet().stream()
                    .map(entry -> entry.getKey() + "=" + entry.getValue()).toList();
            Files.write(file().toPath(), lines, StandardCharsets.UTF_8);
        }
    }

    private static Map<String, BigInteger> read() throws IOException {
        Map<String, BigInteger> newest = new TreeMap<>();
        File file = file();
        if (!file.exists()) {
            return newest;
        }
        for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            int separator = line.lastIndexOf('=');
            String number = line.substring(separator + 1).trim();
            if (!StringUtils.isNumeric(number)) {
                continue;
            }
            if (separator >= 0) {
                newest.put(line.substring(0, separator), new BigInteger(number));
            } else {
                // Written by a version that kept one number for the clinic: every billing number
                // continues from there.
                for (String serviceId : ActionUtils.getServiceIds()) {
                    newest.putIfAbsent(serviceId, new BigInteger(number));
                }
            }
        }
        return newest;
    }

    // FindSecBugs PATH_TRAVERSAL_IN: configured inbox directory and generated state filename are validated before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "configured inbox directory and generated state filename are validated before use")
    private static File file() {
        File inboxDir = PathValidationUtils.validateConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("ONEDT_INBOX"), "ONEDT_INBOX");
        String name = CarlosProperties.getInstance().getProperty("mcedt.last.downloadedID.file");
        return PathValidationUtils.validateGeneratedChildPath(name, inboxDir);
    }
}
