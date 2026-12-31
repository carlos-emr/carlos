/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.fax.core;

import io.github.carlos_emr.carlos.commn.model.FaxJob;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** Plain text for the encounter editor and the subsequent, separate transport confirmation. */
public final class EFormFaxRecord {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss XXX", Locale.ROOT);

    private EFormFaxRecord() {}

    public static String queued(String form, List<FaxJob> jobs) {
        String destinations = jobs.stream().map(EFormFaxRecord::recipient).collect(Collectors.joining(", "));
        return "eForm fax queued " + timestamp(jobs.getFirst().getStamp()) + " — " + field(form) + " — to " + destinations;
    }

    static String delivered(String form, FaxJob job, Date confirmed) {
        return "Automated fax record — delivery confirmed " + timestamp(confirmed) + " — " + field(form)
                + " — to " + recipient(job) + " (fax #" + job.getId() + ", queued " + timestamp(job.getStamp()) + ")";
    }

    private static String timestamp(Date date) {
        return TIME.format(date.toInstant().atZone(ZoneId.systemDefault()));
    }

    private static String recipient(FaxJob job) {
        String name = field(job.getRecipient());
        String number = field(job.getDestination());
        return name.isEmpty() ? number : name + " (" + number + ")";
    }

    // A free-text cover name must not be able to start a second chart entry.
    private static String field(String value) {
        return value == null ? "" : value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+", " ").strip();
    }
}
