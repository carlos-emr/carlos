/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.util.JDBCUtil;
import io.github.carlos_emr.carlos.util.JDBCUtil.XmlImportException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** One transaction owns every row of a legacy form archive. */
@Service
@Transactional(rollbackFor = Exception.class)
public class FormXmlImportService {
    private final EncounterFormDao forms;
    private final OriginalFormTable originals;

    public FormXmlImportService(EncounterFormDao forms, OriginalFormTable originals) {
        this.forms = forms;
        this.originals = originals;
    }

    /** The records of a form belong to an installed form, or are closed. A row from outside would be a visit that nobody saved. */
    public static final class NotImportable extends XmlImportException {
        private static final long serialVersionUID = 1L;
        private final String table;

        NotImportable(String table) {
            super("Records of an installed form cannot be imported from an archive");
            this.table = table;
        }

        /** Name of the table, which is the name of the form in the archive. */
        public String table() {
            return table;
        }
    }

    private void requireImportable(String table) throws NotImportable {
        try {
            originals.requireWritable(table);
        } catch (StaleFormRevisionException _) {
            throw new NotImportable(table);
        }
    }

    /** @return generated row ID, or null on an exact duplicate */
    public Long importEntry(InputStream input, String name) throws XmlImportException {
        var request = JDBCUtil.readImportRequest(input, name);
        requireImportable(request.target().formName());
        return append(request);
    }

    private Long append(JDBCUtil.FormImportRequest request) throws XmlImportException {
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
        } catch (DateTimeParseException _) {
            throw new XmlImportException("Invalid local form edit time");
        }
    }

    /**
     * Preflight every entry before the first insert, then recheck inside the same transaction.
     * Only identities are retained between passes. The caller owns the ZipFile.
     * @return number of validated entries, including unchanged replays
     */
    public int importArchive(ZipFile archive) throws IOException, XmlImportException {
        if (archive.size() > 1000) throw new XmlImportException("Too many form XML entries");
        int remaining = 64 * 1024 * 1024;
        var identities = new HashSet<JDBCUtil.FormImportTarget>();
        var importable = new HashSet<String>();
        var entries = archive.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            try (InputStream input = archive.getInputStream(entry)) {
                byte[] xml = readEntry(input, remaining);
                remaining -= xml.length;
                var request = JDBCUtil.readImportRequest(new java.io.ByteArrayInputStream(xml), entry.getName());
                var target = request.target();
                var time = requireUnambiguousTime(target.timeStamp(), ZoneId.systemDefault());
                var identity = new JDBCUtil.FormImportTarget(target.formName(),
                        new java.math.BigInteger(target.demographicNo()).toString(), time.format(LEGACY_TIME));
                if (!identities.add(identity)) throw new XmlImportException("Duplicate form XML identity");
                if (importable.add(target.formName())) requireImportable(target.formName());
                existing(request);
            }
        }
        remaining = 64 * 1024 * 1024;
        entries = archive.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            try (InputStream input = archive.getInputStream(entry)) {
                byte[] xml = readEntry(input, remaining);
                remaining -= xml.length;
                append(JDBCUtil.readImportRequest(new java.io.ByteArrayInputStream(xml), entry.getName()));
            }
        }
        return identities.size();
    }

    // Count actual expanded bytes on both passes, independently of ZIP metadata.
    private static byte[] readEntry(InputStream input, int remaining) throws IOException, XmlImportException {
        int limit = Math.min(remaining, 8 * 1024 * 1024);
        byte[] xml = input.readNBytes(limit + 1);
        if (xml.length > limit) throw new XmlImportException("Form XML exceeds the import size limit");
        return xml;
    }
}
