/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmTokenFilter;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.DateFullOrPartial;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.OmdCds;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PatientRecord;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.PersonNameSimple;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportContent;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.ReportsReceived.OBRContent;
import io.github.carlos_emr.carlos.hospitalReportManager.xsd.TransactionInformation;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import jakarta.xml.bind.JAXBContext;
import jakarta.xml.bind.JAXBException;
import jakarta.xml.bind.Unmarshaller;
import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.xml.XMLConstants;
import javax.xml.datatype.XMLGregorianCalendar;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.sax.SAXSource;
import org.apache.logging.log4j.Logger;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXNotRecognizedException;
import org.xml.sax.SAXNotSupportedException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.XMLFilterImpl;

/**
 * Clean-room reader for historical OntarioMD HRM 1.1.2 reports.
 *
 * <p>Provides XXE-hardened SAX/JAXB parsing with JDK 25 entity limits, bounded file
 * reading with {@link PathValidationUtils} path validation, incremental streaming Base64
 * {@code <Content>/<Media>} spooling into validated files inside {@code mediaSpoolDirectory},
 * corrected {@code <OBRContent>} index bounds checking ({@code o} vs {@code obr.size()}), and
 * null-safe {@link DateFullOrPartial} conversion.</p>
 *
 * @since 2026-12-20
 */
public class ReadHRMFile {

    /** Maximum permitted HRM XML file size, enforced before reading bytes. */
    public static final int MAX_HRM_FILE_BYTES = HRMReportParser.MAX_STORED_REPORT_BYTES;

    private static final Logger logger = MiscUtils.getLogger();

    private static final String[] JDK_XML_LIMIT_PROPERTIES = {
            "http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit",
            "http://www.oracle.com/xml/jaxp/properties/totalEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxGeneralEntitySizeLimit",
            "http://www.oracle.com/xml/jaxp/properties/elementAttributeLimit",
            "http://www.oracle.com/xml/jaxp/properties/maxElementDepth"
    };

    private static final String[] JDK_XML_LIMIT_VALUES = {
            "1000",
            "50000000",
            "50000000",
            "1000",
            "100"
    };

    private static final java.util.concurrent.atomic.AtomicReference<JAXBContext> CACHED_CONTEXT =
            new java.util.concurrent.atomic.AtomicReference<>();

    private final List<ReportsReceived> reportsReceived;
    private final List<TransactionInformation> transactionInformation;
    private final Map<Integer, File> spooledMediaFiles = new HashMap<>();
    private boolean unreadable;
    private boolean tooLarge;

    /**
     * Parses an HRM XML file keeping any binary {@code <Media>} payloads in memory.
     *
     * @param hrmFile String path to the HRM XML file
     */
    public ReadHRMFile(String hrmFile) {
        this(hrmFile, null);
    }

    /**
     * Parses an HRM XML file, optionally streaming Base64 {@code <Content>/<Media>} payloads
     * directly into validated spool files inside {@code mediaSpoolDirectory}.
     *
     * @param hrmFile             String path to the HRM XML file
     * @param mediaSpoolDirectory File optional existing directory into which binary media is spooled
     */
    public ReadHRMFile(String hrmFile, File mediaSpoolDirectory) {
        List<ReportsReceived> parsedReports = Collections.emptyList();
        List<TransactionInformation> parsedTransactions = Collections.emptyList();

        if (hrmFile == null || hrmFile.isBlank()) {
            this.unreadable = false;
            this.reportsReceived = parsedReports;
            this.transactionInformation = parsedTransactions;
            return;
        }

        File validatedSpoolDir = null;
        if (mediaSpoolDirectory != null) {
            try {
                validatedSpoolDir = PathValidationUtils.validateConfiguredDirectory(
                        mediaSpoolDirectory.getPath(), "HRM media spool directory");
            } catch (SecurityException e) {
                this.unreadable = true;
                this.reportsReceived = parsedReports;
                this.transactionInformation = parsedTransactions;
                return;
            }
        }

        File validatedInputFile;
        try {
            validatedInputFile = validateInputFilePath(hrmFile);
        } catch (SecurityException e) {
            this.unreadable = true;
            this.reportsReceived = parsedReports;
            this.transactionInformation = parsedTransactions;
            logger.warn("Rejected unsafe HRM export file path");
            return;
        }

        Path path = validatedInputFile.toPath();
        if (!Files.exists(path)) {
            this.unreadable = false;
            this.reportsReceived = parsedReports;
            this.transactionInformation = parsedTransactions;
            return;
        }

        if (!Files.isRegularFile(path) || !Files.isReadable(path)) {
            this.unreadable = true;
            this.reportsReceived = parsedReports;
            this.transactionInformation = parsedTransactions;
            return;
        }

        try {
            if (Files.size(path) > MAX_HRM_FILE_BYTES) {
                this.tooLarge = true;
                throw new IOException("HRM export file exceeds the size limit");
            }
            OmdCds root = parseHardened(path, validatedSpoolDir);
            PatientRecord record = root.getPatientRecord();
            if (record == null) {
                discardMediaFiles();
                this.unreadable = true;
            } else {
                List<ReportsReceived> rr = record.getReportsReceived();
                List<TransactionInformation> ti = record.getTransactionInformation();
                parsedReports = rr == null ? Collections.emptyList() : rr;
                parsedTransactions = ti == null ? Collections.emptyList() : ti;
                this.unreadable = false;
            }
        } catch (IOException | SAXException | ParserConfigurationException | JAXBException | RuntimeException e) {
            discardMediaFiles();
            this.unreadable = true;
            logger.warn("Unable to read or parse HRM export file: {}", e.getClass().getSimpleName());
        }

        this.reportsReceived = parsedReports;
        this.transactionInformation = parsedTransactions;
    }

    /**
     * Deletes all temporary media files spooled by this reader and clears the spool map.
     */
    public void discardMediaFiles() {
        for (File spooled : spooledMediaFiles.values()) {
            if (spooled != null) {
                try {
                    Files.deleteIfExists(spooled.toPath());
                } catch (IOException ignored) {
                    logger.warn("Unable to delete spooled HRM media file during cleanup");
                }
            }
        }
        spooledMediaFiles.clear();
    }

    /**
     * Returns whether the source HRM XML file failed to open, validate, or unmarshal.
     *
     * @return boolean {@code true} when the file could not be read
     */
    public boolean isUnreadable() {
        return unreadable;
    }

    /**
     * Returns whether the file was not read because it exceeds {@link #MAX_HRM_FILE_BYTES}.
     *
     * @return boolean {@code true} when {@link #isUnreadable()} is due to the size of the file
     */
    public boolean isTooLarge() {
        return tooLarge;
    }

    /**
     * Returns the total number of {@code <ReportsReceived>} elements parsed from the file.
     *
     * @return int number of received reports
     */
    public int getReportsReceivedTotal() {
        return reportsReceived.size();
    }

    /**
     * Returns the {@link ReportsReceived} element at index {@code r}, or {@code null} when out of bounds.
     *
     * @param r int zero-based report index
     * @return ReportsReceived element or {@code null}
     */
    public ReportsReceived getReportsReceived(int r) {
        if (r < 0 || r >= reportsReceived.size()) {
            return null;
        }
        return reportsReceived.get(r);
    }

    /**
     * Returns the spooled binary media file for report index {@code r}, or {@code null} when
     * no media was spooled for that report.
     *
     * @param r int zero-based report index
     * @return File spooled media file or {@code null}
     */
    public File getReportMediaFile(int r) {
        if (r < 0 || r >= reportsReceived.size()) {
            return null;
        }
        return spooledMediaFiles.get(Integer.valueOf(r));
    }

    /**
     * Returns author physician name fields ({@code "firstname"}, {@code "lastname"}) for report {@code r}.
     *
     * @param r int zero-based report index
     * @return HashMap of author fields, or {@code null} when out of bounds or absent
     */
    public HashMap<String, String> getReportAuthorPhysician(int r) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null) {
            return null;
        }
        PersonNameSimple author = report.getAuthorPhysician();
        if (author == null) {
            return null;
        }
        HashMap<String, String> map = new HashMap<>();
        putIfNotNull(map, "firstname", author.getFirstName());
        putIfNotNull(map, "lastname", author.getLastName());
        return map.isEmpty() ? null : map;
    }

    /**
     * Returns text or in-memory binary media content for report {@code r} under keys
     * {@code "textcontent"} and/or {@code "media"}.
     *
     * @param r int zero-based report index
     * @return HashMap of content fields, or {@code null} when out of bounds or absent
     */
    public HashMap<String, Object> getReportContent(int r) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null) {
            return null;
        }
        ReportContent content = report.getContent();
        if (content == null) {
            return null;
        }
        HashMap<String, Object> map = new HashMap<>();
        if (content.getTextContent() != null) {
            map.put("textcontent", content.getTextContent());
        }
        if (content.getMedia() != null) {
            map.put("media", content.getMedia().clone());
        }
        return map.isEmpty() ? null : map;
    }

    /**
     * Returns report dates ({@code "eventdatetime"}, {@code "receiveddatetime"}, {@code "revieweddatetime"})
     * converted null-safely from {@link DateFullOrPartial} nodes.
     *
     * @param r int zero-based report index
     * @return HashMap of resolved {@link Calendar} dates, or {@code null} when out of bounds or empty
     */
    public HashMap<String, Calendar> getReportDates(int r) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null) {
            return null;
        }
        HashMap<String, Calendar> map = new HashMap<>();
        putCalendarIfNotNull(map, "eventdatetime", toCalendar(report.getEventDateTime()));
        putCalendarIfNotNull(map, "receiveddatetime", toCalendar(report.getReceivedDateTime()));
        putCalendarIfNotNull(map, "revieweddatetime", toCalendar(report.getReviewedDateTime()));
        return map.isEmpty() ? null : map;
    }

    /**
     * Returns string metadata fields for report {@code r} using the exact CDS export key names.
     *
     * @param r int zero-based report index
     * @return HashMap of report string metadata, or {@code null} when out of bounds or empty
     */
    public HashMap<String, String> getReportStrings(int r) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null) {
            return null;
        }
        HashMap<String, String> map = new HashMap<>();
        if (report.getMedia() != null) {
            putIfNotNull(map, "media", report.getMedia().toString());
        }
        if (report.getFormat() != null) {
            putIfNotNull(map, "format", report.getFormat().toString());
        }
        putIfNotNull(map, "fileextension&version", report.getFileExtensionAndVersion());
        if (report.getClazz() != null) {
            putIfNotNull(map, "class", report.getClazz().toString());
        }
        putIfNotNull(map, "subclass", report.getSubClass());
        putIfNotNull(map, "reviewingohipphysicianid", report.getReviewingOHIPPhysicianId());
        putIfNotNull(map, "sendingfacility", report.getSendingFacility());
        putIfNotNull(map, "sendingfacilityreportnumber", report.getSendingFacilityReportNumber());
        putIfNotNull(map, "resultstatus", report.getResultStatus());
        return map.isEmpty() ? null : map;
    }

    /**
     * Returns the {@link OBRContent} item at index {@code o} within report {@code r},
     * checking bounds against {@code o} (not {@code r}) and guarding negative indices.
     *
     * @param r int zero-based report index
     * @param o int zero-based OBR observation index
     * @return OBRContent element, or {@code null} when either index is out of bounds
     */
    public OBRContent getReportOBRContent(int r, int o) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null) {
            return null;
        }
        List<OBRContent> obrList = report.getOBRContent();
        if (obrList == null || o < 0 || o >= obrList.size()) {
            return null;
        }
        return obrList.get(o);
    }

    /**
     * Returns the number of {@code <OBRContent>} entries in report {@code r}, or {@code 0} if out of bounds.
     *
     * @param r int zero-based report index
     * @return int number of OBR entries
     */
    public int getReportOBRContentTotal(int r) {
        ReportsReceived report = getReportsReceived(r);
        if (report == null || report.getOBRContent() == null) {
            return 0;
        }
        return report.getOBRContent().size();
    }

    /**
     * Returns string metadata fields for OBR item {@code o} of report {@code r} under keys
     * {@code "accompanyingsubclass"}, {@code "accompanyingmnemonic"}, and
     * {@code "accompanyingdescription"}.
     *
     * @param r int zero-based report index
     * @param o int zero-based OBR index
     * @return HashMap of OBR string fields, or {@code null} when out of bounds or empty
     */
    public HashMap<String, String> getReportOBRStrings(int r, int o) {
        OBRContent obr = getReportOBRContent(r, o);
        if (obr == null) {
            return null;
        }
        HashMap<String, String> map = new HashMap<>();
        putIfNotNull(map, "accompanyingsubclass", obr.getAccompanyingSubClass());
        putIfNotNull(map, "accompanyingmnemonic", obr.getAccompanyingMnemonic());
        putIfNotNull(map, "accompanyingdescription", obr.getAccompanyingDescription());
        return map.isEmpty() ? null : map;
    }

    /**
     * Returns the observation timestamp of OBR item {@code o} of report {@code r}, or {@code null}.
     *
     * @param r int zero-based report index
     * @param o int zero-based OBR index
     * @return Calendar observation date/time, or {@code null}
     */
    public Calendar getReportOBRObservationDateTime(int r, int o) {
        OBRContent obr = getReportOBRContent(r, o);
        if (obr == null) {
            return null;
        }
        return toCalendar(obr.getObservationDateTime());
    }

    /**
     * Returns {@code <MessageUniqueID>} for transaction index {@code r}, or {@code null} when out of bounds.
     *
     * @param r int zero-based transaction index
     * @return String message unique ID or {@code null}
     */
    public String getTransactionMessageUniqueID(int r) {
        if (r < 0 || r >= transactionInformation.size()) {
            return null;
        }
        TransactionInformation tx = transactionInformation.get(r);
        return tx == null ? null : tx.getMessageUniqueID();
    }

    /**
     * Null-safely converts an OntarioMD {@link DateFullOrPartial} node to a {@link Calendar}.
     * Returns {@code null} when the node or all four date fields are {@code null}.
     *
     * @param dateFullOrPartial DateFullOrPartial optional date node
     * @return Calendar resolved calendar, or {@code null}
     */
    static Calendar toCalendar(DateFullOrPartial dateFullOrPartial) {
        if (dateFullOrPartial == null) {
            return null;
        }
        XMLGregorianCalendar cal = dateFullOrPartial.getDateTime();
        if (cal == null) {
            cal = dateFullOrPartial.getFullDate();
        }
        if (cal == null) {
            cal = dateFullOrPartial.getYearMonth();
        }
        if (cal == null) {
            cal = dateFullOrPartial.getYearOnly();
        }
        return cal == null ? null : cal.toGregorianCalendar();
    }

    private OmdCds parseHardened(Path path, File mediaSpoolDirectory)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        try {
            return unmarshalFromStream(
                    new BoundedInputStream(Files.newInputStream(path), MAX_HRM_FILE_BYTES),
                    mediaSpoolDirectory);
        } catch (JAXBException | SAXException | IOException primaryFailure) {
            // Fall back to ISO-8859-1 transcoding only when the source file contains non-UTF-8 bytes.
            byte[] rawBytes = readBoundedBytes(path, MAX_HRM_FILE_BYTES);
            if (isValidUtf8(rawBytes)) {
                throw primaryFailure;
            }
            discardMediaFiles();
            byte[] utf8Bytes = new String(rawBytes, StandardCharsets.ISO_8859_1).getBytes(StandardCharsets.UTF_8);
            return unmarshalFromStream(new ByteArrayInputStream(utf8Bytes), mediaSpoolDirectory);
        }
    }

    private OmdCds unmarshalFromStream(InputStream rawStream, File mediaSpoolDirectory)
            throws IOException, SAXException, ParserConfigurationException, JAXBException {
        MediaSpoolingXmlFilter spoolFilter = null;
        try (InputStream input = rawStream) {
            XMLReader hardenedReader = createHardenedXmlReader();
            XMLReader activeReader;
            if (mediaSpoolDirectory != null) {
                spoolFilter = new MediaSpoolingXmlFilter(hardenedReader, mediaSpoolDirectory, spooledMediaFiles);
                activeReader = spoolFilter;
            } else {
                activeReader = hardenedReader;
            }

            SAXSource saxSource = new SAXSource(new HrmTokenFilter(activeReader), new InputSource(input));
            Unmarshaller unmarshaller = getOrInitContext().createUnmarshaller();
            Object result = unmarshaller.unmarshal(saxSource);
            if (!(result instanceof OmdCds omdCds)) {
                throw new JAXBException("Unexpected HRM XML root element");
            }
            return omdCds;
        } finally {
            if (spoolFilter != null) {
                spoolFilter.close();
            }
        }
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "hrmFile is rejected on null bytes or '..' traversal segments and validated through PathValidationUtils.resolveTrustedPath and validateExistingPath")
    private static File validateInputFilePath(String hrmFile) {
        if (hrmFile.indexOf('\0') >= 0 || containsTraversalSegment(hrmFile)) {
            throw new SecurityException("Unsafe HRM export file path rejected");
        }
        File rawFile = new File(hrmFile).getAbsoluteFile();
        File parentDir = rawFile.getParentFile();
        if (parentDir == null) {
            return PathValidationUtils.resolveTrustedPath(rawFile, "HRM export file");
        }
        File validatedParent = PathValidationUtils.resolveTrustedPath(parentDir, "HRM export parent directory");
        return PathValidationUtils.validateExistingPath(rawFile, validatedParent);
    }

    private static boolean containsTraversalSegment(String rawPath) {
        String normalized = rawPath.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static byte[] readBoundedBytes(Path path, int maxBytes) throws IOException {
        if (Files.size(path) > maxBytes) {
            throw new IOException("HRM export file exceeds maximum permitted byte size");
        }
        try (InputStream bounded = new BoundedInputStream(Files.newInputStream(path), maxBytes);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int read;
            while ((read = bounded.read(buf)) != -1) {
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static XMLReader createHardenedXmlReader() throws ParserConfigurationException, SAXException {
        SAXParserFactory spf = XmlUtils.createSecureSAXParserFactory();
        spf.setNamespaceAware(true);
        XMLReader reader = spf.newSAXParser().getXMLReader();
        reader.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        reader.setFeature("http://xml.org/sax/features/external-general-entities", false);
        reader.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        try {
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            reader.setProperty(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
            // Hardened features already disallow DOCTYPE and external entity resolution.
        }
        for (int i = 0; i < JDK_XML_LIMIT_PROPERTIES.length; i++) {
            try {
                reader.setProperty(JDK_XML_LIMIT_PROPERTIES[i], JDK_XML_LIMIT_VALUES[i]);
            } catch (SAXNotRecognizedException | SAXNotSupportedException ignored) {
                // Non-JDK SAX implementation may not expose Oracle JAXP limit properties.
            }
        }
        return reader;
    }

    private static JAXBContext getOrInitContext() throws JAXBException {
        JAXBContext current = CACHED_CONTEXT.get();
        if (current != null) {
            return current;
        }
        synchronized (ReadHRMFile.class) {
            current = CACHED_CONTEXT.get();
            if (current == null) {
                current = JAXBContext.newInstance(OmdCds.class);
                CACHED_CONTEXT.set(current);
            }
            return current;
        }
    }

    private static boolean isValidUtf8(byte[] bytes) {
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            decoder.decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private static void putIfNotNull(Map<String, String> target, String key, String value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    private static void putCalendarIfNotNull(Map<String, Calendar> target, String key, Calendar value) {
        if (value != null) {
            target.put(key, value);
        }
    }

    /**
     * InputStream wrapper enforcing a strict upper byte bound so oversized or growing files
     * can never be buffered unboundedly.
     */
    private static final class BoundedInputStream extends FilterInputStream {

        private final long maxBytes;
        private long totalRead;

        private BoundedInputStream(InputStream in, long maxBytes) {
            super(in);
            this.maxBytes = maxBytes;
        }

        @Override
        public int read() throws IOException {
            int value = super.read();
            if (value != -1) {
                totalRead++;
                if (totalRead > maxBytes) {
                    throw new IOException("HRM export stream exceeded maximum permitted byte size");
                }
            }
            return value;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int count = super.read(b, off, len);
            if (count > 0) {
                totalRead += count;
                if (totalRead > maxBytes) {
                    throw new IOException("HRM export stream exceeded maximum permitted byte size");
                }
            }
            return count;
        }
    }

    /**
     * Streaming SAX filter that intercepts {@code <ReportsReceived>/<Content>/<Media>} Base64
     * character streams and decodes them incrementally into validated files inside
     * {@code spoolDirectory}, preventing large binary attachments from being buffered on heap.
     */
    private static final class MediaSpoolingXmlFilter extends XMLFilterImpl implements AutoCloseable {

        private static final int BASE64_CHUNK_BYTES = 4096;

        private final File spoolDirectory;
        private final Map<Integer, File> spooledFiles;
        private int currentReportIndex = -1;
        private boolean inReportsReceived;
        private boolean inContent;
        private boolean spoolingMedia;
        private File activeSpoolFile;
        private OutputStream activeStream;
        private final byte[] base64Buffer = new byte[BASE64_CHUNK_BYTES];
        private int base64BufferPos;

        private MediaSpoolingXmlFilter(XMLReader parent, File spoolDirectory, Map<Integer, File> spooledFiles) {
            super(parent);
            this.spoolDirectory = spoolDirectory;
            this.spooledFiles = spooledFiles;
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {
            String elementName = resolveLocalName(localName, qName);
            if ("ReportsReceived".equals(elementName)) {
                currentReportIndex++;
                inReportsReceived = true;
                super.startElement(uri, localName, qName, atts);
                return;
            }
            if (inReportsReceived && "Content".equals(elementName)) {
                inContent = true;
                super.startElement(uri, localName, qName, atts);
                return;
            }
            if (inReportsReceived && inContent && "Media".equals(elementName) && !spoolingMedia) {
                openSpoolFile();
                spoolingMedia = true;
                // Forward empty <Media/> start/end to JAXB so content.getMedia() is byte[0], never null.
                super.startElement(uri, localName, qName, atts);
                return;
            }
            if (!spoolingMedia) {
                super.startElement(uri, localName, qName, atts);
            }
        }

        @Override
        public void characters(char[] ch, int start, int length) throws SAXException {
            if (!spoolingMedia) {
                super.characters(ch, start, length);
                return;
            }
            for (int i = start; i < start + length; i++) {
                char c = ch[i];
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') {
                    continue;
                }
                if (c > 127) {
                    closeAndFailSpool("Invalid non-ASCII Base64 character in HRM media");
                }
                base64Buffer[base64BufferPos++] = (byte) c;
                if (base64BufferPos == base64Buffer.length) {
                    flushBase64Buffer();
                }
            }
        }

        @Override
        public void endElement(String uri, String localName, String qName) throws SAXException {
            String elementName = resolveLocalName(localName, qName);
            if (spoolingMedia && "Media".equals(elementName)) {
                finishSpoolFile();
                super.endElement(uri, localName, qName);
                return;
            }
            if (spoolingMedia) {
                return;
            }
            if ("Content".equals(elementName)) {
                inContent = false;
            } else if ("ReportsReceived".equals(elementName)) {
                inReportsReceived = false;
                inContent = false;
            }
            super.endElement(uri, localName, qName);
        }

        @Override
        public void close() {
            boolean aborted = activeStream != null || spoolingMedia;
            if (activeStream != null) {
                try {
                    activeStream.close();
                } catch (IOException ignored) {
                    // Best-effort FD cleanup on parse failure.
                } finally {
                    activeStream = null;
                }
            }
            if (aborted && activeSpoolFile != null) {
                try {
                    Files.deleteIfExists(activeSpoolFile.toPath());
                } catch (IOException ignored) {
                    // Best-effort temp file cleanup on parse failure.
                }
                spooledFiles.remove(Integer.valueOf(currentReportIndex));
            }
            activeSpoolFile = null;
            spoolingMedia = false;
            base64BufferPos = 0;
        }

        private void openSpoolFile() throws SAXException {
            String safeName = "hrm_media_" + UUID.randomUUID() + "_" + currentReportIndex + ".bin";
            try {
                activeSpoolFile = PathValidationUtils.validatePath(safeName, spoolDirectory);
                // Register immediately so any parse failure cleans up the file deterministically.
                spooledFiles.put(Integer.valueOf(currentReportIndex), activeSpoolFile);
                activeStream = new BufferedOutputStream(Files.newOutputStream(activeSpoolFile.toPath()));
                base64BufferPos = 0;
            } catch (IOException | SecurityException e) {
                close();
                throw new SAXException("Failed to initialize HRM media spool file", e);
            }
        }

        private void flushBase64Buffer() throws SAXException {
            if (base64BufferPos == 0) {
                return;
            }
            try {
                byte[] chunk = base64BufferPos == base64Buffer.length
                        ? base64Buffer
                        : Arrays.copyOf(base64Buffer, base64BufferPos);
                byte[] decoded = Base64.getDecoder().decode(chunk);
                activeStream.write(decoded);
                base64BufferPos = 0;
            } catch (IllegalArgumentException | IOException e) {
                closeAndFailSpool("Failed to decode or write streamed HRM Base64 media");
            }
        }

        private void finishSpoolFile() throws SAXException {
            try {
                flushBase64Buffer();
                if (activeStream != null) {
                    activeStream.flush();
                    activeStream.close();
                    activeStream = null;
                }
                // Valid 0-byte <Media></Media> spool files remain registered in spooledFiles.
            } catch (IOException e) {
                closeAndFailSpool("Failed to finalize HRM media spool file");
            } finally {
                if (activeStream != null) {
                    try {
                        activeStream.close();
                    } catch (IOException ignored) {
                        // Best-effort FD cleanup.
                    }
                    activeStream = null;
                }
                spoolingMedia = false;
                activeSpoolFile = null;
                base64BufferPos = 0;
            }
        }

        private void closeAndFailSpool(String message) throws SAXException {
            close();
            throw new SAXException(message);
        }

        private static String resolveLocalName(String localName, String qName) {
            if (localName != null && !localName.isEmpty()) {
                return localName;
            }
            if (qName == null) {
                return "";
            }
            int colon = qName.indexOf(':');
            return colon >= 0 ? qName.substring(colon + 1) : qName;
        }
    }
}
