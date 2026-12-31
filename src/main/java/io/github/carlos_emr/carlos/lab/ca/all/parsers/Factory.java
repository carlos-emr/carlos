/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Modifications by CARLOS Contributors, 2026.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


/*
 * Factory.java
 *
 * Created on June 4, 2007, 10:46 AM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */

package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

import com.google.common.base.Ascii;
import org.apache.commons.codec.binary.Base64;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.apache.logging.log4j.Logger;
import org.xml.sax.SAXException;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import org.springframework.core.io.ClassPathResource;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import io.github.carlos_emr.carlos.utility.XmlUtils;

import io.github.carlos_emr.CarlosProperties;

public final class Factory {

    private static Logger logger = MiscUtils.getLogger();

    private static final String MESSAGE_CONFIG = "io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml";
    private static final BundledMappings BUNDLED = new BundledMappings();

    /** Keep configuration only. Every caller constructs and initializes its own handler. */
    static final class BundledMappings {
        // The shipped mapping is under 2 KiB. Parse larger local replacements live.
        private static final int MAX_CACHED_BYTES = 64 * 1024;
        private final AtomicReference<MappingSnapshot> current = new AtomicReference<>();

        String resolve(InputStream input, String type) throws IOException, SAXException {
            byte[] xml = input.readNBytes(MAX_CACHED_BYTES + 1);
            if (xml.length > MAX_CACHED_BYTES) {
                return liveMapping(elements(new SequenceInputStream(new ByteArrayInputStream(xml), input)), type);
            }
            MappingSnapshot snapshot = snapshot(xml);
            // Keep the legacy per-type behavior of incomplete local edits. Retry on the next read.
            return snapshot == null ? liveMapping(elements(new ByteArrayInputStream(xml)), type)
                    : snapshot.classes.get(type);
        }

        private MappingSnapshot snapshot(byte[] xml) throws IOException, SAXException {
            MappingSnapshot snapshot = current.get();
            if (snapshot != null && Arrays.equals(snapshot.xml, xml)) return snapshot;
            return load(xml);
        }

        private synchronized MappingSnapshot load(byte[] xml) throws IOException, SAXException {
            MappingSnapshot snapshot = current.get();
            if (snapshot == null || !Arrays.equals(snapshot.xml, xml)) {
                Map<String, String> classes = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                for (XmlElement entry : elements(new ByteArrayInputStream(xml))) {
                    if (entry.getAttributeValue("name") == null || entry.getAttributeValue("className") == null) {
                        return null;
                    }
                    classes.put(entry.getAttributeValue("name"), qualifiedClass(entry));
                }
                snapshot = new MappingSnapshot(xml, classes);
                current.set(snapshot);
            }
            return snapshot;
        }
    }

    /** One immutable mapping per version of the bundled XML. A page can use it for both cache keys and parsing. */
    public static final class MappingSnapshot {
        private final byte[] xml;
        private final Map<String, String> classes;

        private MappingSnapshot(byte[] xml, Map<String, String> classes) {
            this.xml = xml;
            this.classes = Collections.unmodifiableMap(classes);
        }

        private String handlerClass(String type) {
            return type == null ? null : classes.get(type.trim());
        }

        public MessageHandler getHandler(String segmentId) {
            return Factory.storedHandler(segmentId, this);
        }

        /** Only the bundled Dynacare parser can skip assembling previous deliveries for OBR-7. */
        public String serviceDate(Hl7TextMessage message) {
            String type = message.getType();
            if (type != null && Ascii.equalsIgnoreCase("GDML", type.trim())
                    && GDMLHandler.class.getName().equals(handlerClass(type))) {
                String body = decodeHL7Body(message);
                return body == null ? null : GDMLHandler.selectedServiceDate(body);
            }
            MessageHandler handler = getHandler(message);
            return handler == null ? null : handler.getServiceDate();
        }

        public MessageHandler getHandler(Hl7TextMessage message) {
            return Factory.storedHandler(message, this);
        }
    }

    /** Read once per page. A live override or unavailable mapping requires ordinary uncached handler lookup. */
    public static MappingSnapshot bundledSnapshot() {
        try {
            String setting = CarlosProperties.getInstance().getProperty("LAB_TYPES");
            if (setting != null && !setting.isEmpty()) return null;
            Path path = bundledPath(Factory.class.getClassLoader());
            if (path == null) return null;
            try (InputStream input = openMapping(path)) {
                byte[] xml = input.readNBytes(BundledMappings.MAX_CACHED_BYTES + 1);
                if (xml.length > BundledMappings.MAX_CACHED_BYTES) return null;
                MappingSnapshot snapshot = BUNDLED.snapshot(xml);
                if (snapshot == null) logger.warn("Incomplete HL7 configuration, using live handler lookups");
                return snapshot;
            }
        } catch (IOException | SAXException | RuntimeException failure) {
            logger.warn("Cannot cache HL7 configuration, using live handler lookups ({})", failure.getClass().getSimpleName());
            return null;
        }
    }

    private static List<XmlElement> elements(InputStream input) throws IOException, SAXException {
        return XmlUtils.createSecureXmlTreeParser().parse(input).getRootElement().getChildren();
    }

    static Path bundledPath(ClassLoader loader) {
        try {
            return new ClassPathResource(MESSAGE_CONFIG, loader).getFile().toPath();
        } catch (IOException invalid) {
            logger.error("Could not resolve the bundled HL7 configuration path", invalid);
            return null;
        }
    }

    private static InputStream openMapping(Path configuration) throws IOException {
        return Files.newInputStream(PathValidationUtils.validateConfiguredFile(
                configuration.toString(), "message configuration file").toPath());
    }

    private static String qualifiedClass(XmlElement entry) {
        String name = entry.getAttributeValue("className");
        return name.indexOf('.') < 0 ? Factory.class.getPackageName() + "." + name : name;
    }

    private static String liveMapping(List<XmlElement> entries, String type) {
        String match = null;
        for (XmlElement entry : entries) {
            if (String.CASE_INSENSITIVE_ORDER.compare(entry.getAttributeValue("name"), type) == 0) {
                match = qualifiedClass(entry);
            }
        }
        return match;
    }

    private Factory() {
        // static methods no need for instance
    }

    /**
     * Find the HL7 lab corresponding to segmentID and return its MessageHandler,
     * or null when the record is missing or cannot be parsed. IDs from legacy
     * PathNet and other lab stores must not be passed to this factory.
     */
    public static MessageHandler getHandler(String segmentID) {
        return storedHandler(segmentID, null);
    }

    private static MessageHandler storedHandler(String segmentID, MappingSnapshot snapshot) {
        try {
            Hl7TextMessageDao hl7TextMessageDao = (Hl7TextMessageDao) SpringUtils.getBean(Hl7TextMessageDao.class);
            return storedHandler(hl7TextMessageDao.find(Integer.parseInt(segmentID)), snapshot);
        } catch (Exception e) {
            logger.error("Could not retrieve lab for segmentID(" + segmentID + ")", e);
        }

        return null;
    }


    public static MessageHandler getHandler(Hl7TextMessage hl7TextMessage) {
        return storedHandler(hl7TextMessage, null);
    }

    private static MessageHandler storedHandler(Hl7TextMessage hl7TextMessage, MappingSnapshot snapshot) {
        try {
            String hl7Body = decodeHL7Body(hl7TextMessage);
            return hl7Body == null ? null : getHandler(hl7TextMessage.getType(), hl7Body, BUNDLED, hl7TextMessage.getId(), snapshot);
        } catch (Exception e) {
            logger.error("Could not create handler for stored HL7 message: {}", LogSafe.exceptionTrace(e));
        }
        return null;
    }

    private static String decodeHL7Body(Hl7TextMessage hl7TextMessage) {
        if (hl7TextMessage == null) {
            logger.warn("HL7 message was not found; cannot read or parse it");
            return null;
        }
        String encodedBody = hl7TextMessage.getBase64EncodedeMessage();
        if (encodedBody == null || encodedBody.isBlank()) {
            logger.warn("HL7 message {} has no encoded body; cannot read or parse it", hl7TextMessage.getId());
            return null;
        }
        return new String(Base64.decodeBase64(encodedBody), StandardCharsets.UTF_8);
    }

    public static String getHL7Body(String segmentID) {
        String ret = null;
        try {
            Hl7TextMessageDao hl7TextMessageDao = (Hl7TextMessageDao) SpringUtils.getBean(Hl7TextMessageDao.class);
            Hl7TextMessage hl7TextMessage = hl7TextMessageDao.find(Integer.parseInt(segmentID));

            ret = decodeHL7Body(hl7TextMessage);
        } catch (Exception e) {
            logger.error("Could not retrieve lab for segmentID(" + segmentID + ")", e);
        }
        return ret;
    }

    /*
     * Create and return the message handler corresponding to the message type
     */
    public static MessageHandler getHandler(String type, String hl7Body) {
        return getHandler(type, hl7Body, BUNDLED);
    }

    static MessageHandler getHandler(String type, String hl7Body, BundledMappings bundled) {
        return getHandler(type, hl7Body, bundled, null, null);
    }

    private static MessageHandler getHandler(String type, String hl7Body, BundledMappings bundled, Integer selectedLab,
                                             MappingSnapshot snapshot) {
        if (hl7Body == null || hl7Body.isBlank()) {
            logger.warn("HL7 message body is missing; cannot create a message handler");
            return null;
        }
        // Imported CDS results require the precision-preserving adapter even when an existing
        // installation overrides LAB_TYPES with a configuration predating this built-in type.
        if ("CARLOS-CDS".equals(type)) {
            try {
                MessageHandler handler = new CdsLaboratoryMessageParser();
                handler.init(hl7Body);
                return handler;
            } catch (ca.uhn.hl7v2.HL7Exception invalid) {
                logger.error("Could not parse a stored CDS laboratory result");
                return null;
            }
        }
        boolean ontario = type != null && "ExcellerisON".equals(type.trim());
        boolean olis = type != null && "OLIS_HL7".equals(type.trim().toUpperCase(Locale.ROOT));
        try {
            String msgHandler = snapshot == null ? liveHandlerClass(type, bundled)
                    : snapshot.handlerClass(type);
            if (msgHandler == null) {
                if (ontario) return ontarioHandler(hl7Body);
                if (olis) return olisHandler(hl7Body);
                logger.warn("No message handler specified for type: " + type + ". Using default message handler instead.");
                MessageHandler mh = new DefaultGenericHandler();
                mh.init(hl7Body);
                return mh;
            } else {
                try {
                    Class<?> classRef = Class.forName(msgHandler);
                    MessageHandler mh = (MessageHandler) classRef.newInstance();
                    logger.debug("Message handler '" + msgHandler + "' created successfully");
                    if (mh instanceof GDMLHandler gdml) gdml.init(hl7Body, selectedLab);
                    else if (mh instanceof BioTestHandler bioTest && selectedLab != null) bioTest.init(hl7Body, selectedLab);
                    else mh.init(hl7Body);
                    if (ontario && !"ExcellerisON".equals(mh.getMsgType())) {
                        // Only the Ontario parser may read these reports; say why every one of
                        // them is now unreadable instead of failing silently.
                        logger.error("The message configuration maps ExcellerisON to " + msgHandler
                                + ", which does not read Ontario reports; ExcellerisON reports cannot be"
                                + " shown until it names ExcellerisOntarioHandler or the LAB_TYPES override is removed");
                        return null;
                    }
                    if (olis && !OlisHl7DisplayHandler.MSG_TYPE.equals(mh.getMsgType())) {
                        logger.error("The message configuration maps OLIS_HL7 to " + msgHandler
                                + ", which does not read OLIS reports; OLIS_HL7 reports cannot be"
                                + " shown until it names OlisHl7DisplayHandler or the LAB_TYPES override is removed");
                        return null;
                    }
                    return (mh);
                } catch (ClassNotFoundException e) {
                    if (ontario) {
                        logger.error("The configured ExcellerisON parser could not read this report");
                        return null;
                    }
                    if (olis) {
                        logger.error("The configured OLIS_HL7 parser could not read this report");
                        return null;
                    }
                    logger.warn("Could not find message handler: " + msgHandler + ". Using default message handler instead.");
                    MessageHandler mh = new DefaultGenericHandler();
                    mh.init(hl7Body);
                    return (mh);
                } catch (Exception e1) {
                    if (GDMLHandler.class.getName().equals(msgHandler)
                            || ExceptionUtils.indexOfType(e1, GDMLHandler.IncompleteHistoryException.class) >= 0) {
                        logger.error("Could not read GDML report and its patient history: {}", io.github.carlos_emr.carlos.utility.LogSafe.exceptionTrace(e1));
                        return null;
                    }
                    if (ontario) {
                        logger.error("The configured ExcellerisON parser could not read this report");
                        return null;
                    }
                    if (olis) {
                        logger.error("The configured OLIS_HL7 parser could not read this report");
                        return null;
                    }
                    // The HL7 parser quotes the start of a message it cannot read in its exception.
                    logger.error("Could not create message handler: {}. Using default message handler instead. {}", msgHandler, LogSafe.exceptionTrace(e1));
                    MessageHandler mh = new DefaultGenericHandler();
                    mh.init(hl7Body);
                    return (mh);
                }
            }
        } catch (NoSuchFileException e) {
            logger.error("Could not default Message configuration file ", e);
        } catch (Exception e) {
            if (ontario) logger.error("Could not parse ExcellerisON report");
            else if (olis) logger.error("Could not parse OLIS_HL7 report");
            else logger.error("Could not create message handler: {}", LogSafe.exceptionTrace(e));
        }

        return null;
    }

    // LAB_TYPES is administrator-supplied configuration and passes the configured-file validator.
    private static String liveHandlerClass(String type, BundledMappings bundled) throws IOException, SAXException {
        Path override = null;
        String setting = CarlosProperties.getInstance().getProperty("LAB_TYPES");
        if (setting != null && !setting.isEmpty()) {
            try {
                override = PathValidationUtils.validateConfiguredFile(setting, "LAB_TYPES").toPath();
            } catch (SecurityException invalid) {
                logger.error("Configured LAB_TYPES override is invalid; using default message configuration instead", invalid);
            }
        }

        Path configuration = override;
        if (configuration == null) {
            configuration = bundledPath(Factory.class.getClassLoader());
            if (configuration == null) {
                return null;
            }
        }

        try (InputStream input = openMapping(configuration)) {
            if (type == null) return null;
            type = type.trim();
            // An exploded deployment can replace its bundled XML between requests. Compare its bytes
            // before reusing a parse. Administrator overrides are always opened and parsed live.
            return override == null ? bundled.resolve(input, type) : liveMapping(elements(input), type);
        }
    }

    private static MessageHandler ontarioHandler(String body) throws ca.uhn.hl7v2.HL7Exception {
        MessageHandler handler = new ExcellerisOntarioHandler();
        handler.init(body);
        return handler;
    }

    private static MessageHandler olisHandler(String body) throws ca.uhn.hl7v2.HL7Exception {
        MessageHandler handler = new OlisHl7DisplayHandler();
        handler.init(body);
        return handler;
    }
}
