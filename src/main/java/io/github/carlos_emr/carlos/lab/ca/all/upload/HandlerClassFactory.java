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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


/*
 * HandlerClassFactory.java
 *
 * Created on May 23, 2007, 11:52 AM
 *
 * To change this template, choose Tools | Template Manager
 * and open the template in the editor.
 */
package io.github.carlos_emr.carlos.lab.ca.all.upload;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlDocument;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlElement;
import io.github.carlos_emr.carlos.utility.xml.tree.XmlTreeParser;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;

import java.io.IOException;
import java.io.InputStream;
import org.xml.sax.SAXException;
import java.lang.reflect.Constructor;
import java.util.function.Supplier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import io.github.carlos_emr.carlos.utility.LogSafe;

public final class HandlerClassFactory {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String CONFIG_RESOURCE = "io/github/carlos_emr/carlos/lab/ca/all/upload/message_config.xml";
    private static final String DEFAULT_HANDLER_PACKAGE = "io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.";
    private static final String HL7_UPLOAD_HANDLER_PACKAGE = "io.github.carlos_emr.carlos.integration.hl7.handlers.upload.";

    private HandlerClassFactory() {
        // don't instantiate
    }

    private static final HandlerRegistry HANDLERS = new HandlerRegistry(
            () -> HandlerClassFactory.class.getClassLoader().getResourceAsStream(CONFIG_RESOURCE));

    // A non-null handler keeps file cleanup and checksum rollback in each upload's
    // normal rejection path. Never dispatch a configuration failure as generic HL7.
    private static final MessageHandler UNAVAILABLE = new MessageHandler() {
        @Override
        public String parse(LoggedInInfo info, String service,
                            String fileName, int fileId, String ipAddress) {
            return null;
        }

        @Override
        public String getRejectionReason() {
            return "Lab handler unavailable. Check the lab configuration and retry the upload.";
        }
    };

    /** Only a fully validated configuration survives the request that read it. */
    static final class HandlerRegistry {
        private final Supplier<InputStream> source;
        private Map<String, Constructor<? extends MessageHandler>> constructors;

        HandlerRegistry(Supplier<InputStream> source) {
            this.source = source;
        }

        private synchronized Map<String, Constructor<? extends MessageHandler>> configuration() throws IOException, SAXException {
            if (constructors == null) {
                constructors = loadHandlerConstructors(source.get());
            }
            return constructors;
        }

        MessageHandler handlerFor(String type) {
            try {
                return instantiateHandler(configuration().get(type), type);
            } catch (IOException | SAXException | RuntimeException | LinkageError failure) {
                logger.error("Could not load lab handler configuration. The next upload will retry.", failure);
                return UNAVAILABLE;
            }
        }
    }

    static Map<String, Constructor<? extends MessageHandler>> loadHandlerConstructors(InputStream is) throws IOException, SAXException {
        if (is == null) {
            throw new IllegalStateException("Missing lab message configuration");
        }
        Map<String, Constructor<? extends MessageHandler>> mappings = new HashMap<>();
        try (InputStream stream = is) {
            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            XmlDocument doc = parser.parse(stream);
            XmlElement root = doc.getRootElement();
            List<XmlElement> items = root.getChildren();
            logger.info("HandlerClassFactory: Loaded {} handler configs", items.size());
            for (XmlElement e : items) {
                String msgType = e.getAttributeValue("name");
                String className = e.getAttributeValue("className");
                if (msgType == null || msgType.isBlank() || className == null || className.isBlank()) {
                    throw new IllegalStateException("Missing lab handler name or class");
                }
                String fqcn = className.indexOf('.') == -1 ? DEFAULT_HANDLER_PACKAGE + className : className;
                Constructor<? extends MessageHandler> constructor = resolveHandlerConstructor(fqcn);
                if (constructor == null || mappings.putIfAbsent(msgType, constructor) != null) {
                    throw new IllegalStateException("Invalid or duplicate lab handler mapping");
                }
            }
        }
        if (mappings.isEmpty()) {
            throw new IllegalStateException("Empty lab message configuration");
        }
        return Map.copyOf(mappings);
    }

    static Constructor<? extends MessageHandler> resolveHandlerConstructor(String fqcn) {
        if (fqcn == null || (!fqcn.startsWith(DEFAULT_HANDLER_PACKAGE) && !fqcn.startsWith(HL7_UPLOAD_HANDLER_PACKAGE))) {
            logger.warn("HandlerClassFactory: Ignoring handler class outside allowed packages: {}", LogSafe.sanitize(fqcn));
            return null;
        }
        try {
            Class<?> classRef = Class.forName(fqcn, false, HandlerClassFactory.class.getClassLoader()); // nosemgrep: java.lang.security.audit.unsafe-reflection.unsafe-reflection, unsafe-reflection -- fqcn is loaded from classpath message_config.xml and restricted to allowed CARLOS handler packages above
            if (!MessageHandler.class.isAssignableFrom(classRef)) {
                logger.warn("HandlerClassFactory: Configured class does not implement MessageHandler: {}", LogSafe.sanitize(fqcn));
                return null;
            }
            return classRef.asSubclass(MessageHandler.class).getConstructor();
        } catch (ReflectiveOperationException | SecurityException e) {
            logger.error("HandlerClassFactory: Could not resolve message handler class: {}", LogSafe.sanitize(fqcn), e);
            return null;
        }
    }

    static MessageHandler instantiateHandler(Constructor<? extends MessageHandler> constructor, String type) {
        if (constructor == null) {
            logger.warn("HandlerClassFactory.getHandler: No handler found for type '{}', using DefaultHandler", LogSafe.sanitize(type));
            return new DefaultHandler();
        }
        try {
            logger.debug("HandlerClassFactory.getHandler: Attempting to create handler class: {}", LogSafe.sanitize(constructor.getDeclaringClass().getName()));
            MessageHandler mh = constructor.newInstance();
            logger.debug("HandlerClassFactory.getHandler: Message handler '{}' created successfully", LogSafe.sanitize(constructor.getDeclaringClass().getName()));
            return mh;
        } catch (ReflectiveOperationException | LinkageError e) {
            logger.error("Could not create configured lab handler: {}",
                    LogSafe.sanitize(constructor.getDeclaringClass().getName()), e);
            return UNAVAILABLE;
        }
    }

    /*
     *  Create and return the message handler corresponding to the message type
     */
    public static MessageHandler getHandler(String type) {
        logger.debug("HandlerClassFactory.getHandler: Getting handler for type: {}", LogSafe.sanitize(type)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

        if (type == null || type.isEmpty()) {
            logger.debug("Type not specified using Default Handler");
            return new DefaultHandler();
        }
        // ExcellerisON is built in: an unreadable or edited message_config.xml must not route its XML
        // envelopes to DefaultHandler, which would read the envelope as one HL7 message.
        if ("ExcellerisON".equals(type)) {
            return new ExcellerisOntarioHandler();
        }

        return HANDLERS.handlerFor(type);
    }

    /**
     * Lists the lab types that have a reader of their own in message_config.xml.
     *
     * @return the configured names; empty when the configuration cannot be read
     */
    public static List<String> configuredTypes() {
        try (InputStream config = HandlerClassFactory.class.getClassLoader().getResourceAsStream(CONFIG_RESOURCE)) {
            return XmlUtils.createSecureXmlTreeParser().parse(config).getRootElement().getChildren().stream()
                    .map(handler -> handler.getAttributeValue("name")).filter(Objects::nonNull).toList();
        } catch (Exception e) {
            logger.error("Could not read the configured lab types", e);
            return List.of();
        }
    }

    // this method is added to get the DefaultHandler during Private/Decryption Key upload in HRM
    public static DefaultHandler getDefaultHandler() {
        logger.debug("Type not specified using Default Handler");
        return new DefaultHandler();
    }

}
