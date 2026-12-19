/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.form.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.zip.ZipFile;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;

import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.JDBCUtil.XmlImportException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One transaction owns every row of a legacy form archive. */
@Service
@Transactional(rollbackFor = Exception.class)
public class FormXmlImportService {
    private final EncounterFormDao forms;

    public FormXmlImportService(EncounterFormDao forms) {
        this.forms = forms;
    }

    /** @return generated row ID, or null on an exact duplicate */
    public Long importEntry(InputStream input, String name) throws XmlImportException {
        var request = JDBCUtil.readImportRequest(input, name);
        if (existing(request)) return null;
        var target = request.target();
        long id = forms.insertImportedRow(target.formName(), target.demographicNo(), target.timeStamp(), request.values());
        // A permissive SQL mode or trigger can silently change an otherwise valid import.
        if (!existing(request)) {
            throw new XmlImportException("Imported native revision could not be verified");
        }
        return id;
    }

    private boolean existing(JDBCUtil.FormImportRequest request) throws XmlImportException {
        var target = request.target();
        var zone = ZoneId.systemDefault();
        long epoch = requireUnambiguousTime(target.timeStamp(), zone).atZone(zone).toEpochSecond();
        return forms.matchesImportedRow(target.formName(), target.demographicNo(), target.timeStamp(),
                request.values(), request.explicitNulls(), epoch);
    }

    private static final DateTimeFormatter LEGACY_TIME = DateTimeFormatter.ofPattern("uuuuMMddHHmmss",
            java.util.Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private static final DateTimeFormatter ISO_TIME = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss",
            java.util.Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /** Legacy XML has no offset. A gap or overlap cannot identify a revision without the source database. */
    static LocalDateTime requireUnambiguousTime(String stamp, ZoneId zone) throws XmlImportException {
        try {
            LocalDateTime time = LocalDateTime.parse(stamp, stamp.length() == 14 ? LEGACY_TIME : ISO_TIME);
            if (zone.getRules().getValidOffsets(time).size() != 1) {
                throw new XmlImportException("Ambiguous or missing local edit time. Reconcile with the source database.");
            }
            return time;
        } catch (DateTimeParseException failure) {
            throw new XmlImportException("Invalid local form edit time");
        }
    }

    /**
     * Preflight every entry before the first insert, then recheck inside the same transaction.
     * Only identities are retained between passes. The caller owns the ZipFile.
     * @return number of validated entries, including unchanged replays
     */
    public int importArchive(ZipFile archive) throws IOException, XmlImportException {
        var identities = new HashSet<JDBCUtil.FormImportTarget>();
        var entries = archive.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            try (InputStream input = archive.getInputStream(entry)) {
                var request = JDBCUtil.readImportRequest(input, entry.getName());
                var target = request.target();
                var time = requireUnambiguousTime(target.timeStamp(), ZoneId.systemDefault());
                var identity = new JDBCUtil.FormImportTarget(target.formName(),
                        new java.math.BigInteger(target.demographicNo()).toString(), time.format(LEGACY_TIME));
                if (!identities.add(identity)) throw new XmlImportException("Duplicate form XML identity");
                existing(request);
            }
        }
        entries = archive.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            try (InputStream input = archive.getInputStream(entry)) {
                importEntry(input, entry.getName());
            }
        }
        return identities.size();
    }
}
