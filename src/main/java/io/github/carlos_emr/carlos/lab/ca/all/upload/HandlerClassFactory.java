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
import io.github.carlos_emr.carlos.utility.XmlUtils;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.DefaultHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.ExcellerisOntarioHandler;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;

import java.io.InputStream;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.utility.LogSafe;

public final class HandlerClassFactory {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String CONFIG_RESOURCE = "io/github/carlos_emr/carlos/lab/ca/all/upload/message_config.xml";
    private static final String DEFAULT_HANDLER_PACKAGE = "io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.";

    private HandlerClassFactory() {
        // don't instantiate
    }

    private static final class ConfigHolder {
        private static final Map<String, String> HANDLER_CLASSES = loadHandlerClasses();

        private static Map<String, String> loadHandlerClasses() {
            Map<String, String> mappings = new HashMap<>();
            try (InputStream is = HandlerClassFactory.class.getClassLoader().getResourceAsStream(CONFIG_RESOURCE)) {
                logger.info("HandlerClassFactory: Loading config from {}, stream is: {}", CONFIG_RESOURCE, is != null ? "valid" : "null");
                if (is == null) {
                    return Collections.emptyMap();
                }
                XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
                XmlDocument doc = parser.parse(is);
                XmlElement root = doc.getRootElement();
                List<XmlElement> items = root.getChildren();
                logger.info("HandlerClassFactory: Loaded {} handler configs", items.size());
                for (XmlElement e : items) {
                    String msgType = e.getAttributeValue("name");
                    String className = e.getAttributeValue("className");
                    if (msgType == null || className == null) {
                        continue;
                    }
                    String fqcn = className.indexOf('.') == -1 ? DEFAULT_HANDLER_PACKAGE + className : className;
                    mappings.put(msgType, fqcn);
                }
            } catch (Exception e) {
                logger.error("Could not parse config file", e);
            }
            return Collections.unmodifiableMap(mappings);
        }
    }

    /*
     *  Create and return the message handler corresponding to the message type
     */
    public static MessageHandler getHandler(String type) {
        logger.debug("HandlerClassFactory.getHandler: Getting handler for type: {}", LogSafe.sanitize(type)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe

        if (type == null || type.isEmpty()) {
            logger.debug("Type not specified using Default Handler");
            return (new DefaultHandler());
        }
        // ExcellerisON is built in: an unreadable or edited message_config.xml must not route its XML
        // envelopes to DefaultHandler, which would read the envelope as one HL7 message.
        if ("ExcellerisON".equals(type)) {
            return new ExcellerisOntarioHandler();
        }

        String msgHandler = ConfigHolder.HANDLER_CLASSES.getOrDefault(type, "");
        // create and return the message handler
        if (msgHandler.isEmpty()) {
            logger.warn("HandlerClassFactory.getHandler: No handler found for type '{}', using DefaultHandler", LogSafe.sanitize(type));
            return (new DefaultHandler());
        } else {
            try {
                logger.debug("HandlerClassFactory.getHandler: Attempting to create handler class: {}", LogSafe.sanitize(msgHandler));
                Class<?> classRef = Class.forName(msgHandler);
                MessageHandler mh = (MessageHandler) classRef.getDeclaredConstructor().newInstance();
                logger.debug("HandlerClassFactory.getHandler: Message handler '{}' created successfully", LogSafe.sanitize(msgHandler));
                return (mh);
            } catch (Exception e) {
                logger.error("HandlerClassFactory.getHandler: Could not create message handler: {}, Using default message handler instead", LogSafe.sanitize(msgHandler), e);
                return (new DefaultHandler());
            }
        }
    }

    // this method is added to get the DefaultHandler during Private/Decryption Key upload in HRM
    public static DefaultHandler getDefaultHandler() {
        logger.debug("Type not specified using Default Handler");
        return (new DefaultHandler());
    }

}
