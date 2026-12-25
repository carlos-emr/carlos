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
import java.util.List;
import java.util.Objects;
import io.github.carlos_emr.carlos.utility.LogSafe;

public final class HandlerClassFactory {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String MESSAGE_CONFIG = "io/github/carlos_emr/carlos/lab/ca/all/upload/message_config.xml";

    private HandlerClassFactory() {
        // don't instantiate
    }

    /*
     *  Create and return the message handler corresponding to the message type
     */
    public static MessageHandler getHandler(String type) {
        XmlDocument doc = null;
        String msgType;
        String msgHandler = "";

        logger.info("HandlerClassFactory.getHandler: Getting handler for type: {}", LogSafe.sanitize(type)); // NOSONAR javasecurity:S5145 — sanitized with LogSafe
        
        if (type == null || type.equals("")) {
            logger.debug("Type not specified using Default Handler");
            return (new DefaultHandler());
        }
        // ExcellerisON is built in: an unreadable or edited message_config.xml must not route its XML
        // envelopes to DefaultHandler, which would read the envelope as one HL7 message.
        if ("ExcellerisON".equals(type)) {
            return new ExcellerisOntarioHandler();
        }
        try (InputStream is = HandlerClassFactory.class.getClassLoader().getResourceAsStream(MESSAGE_CONFIG)) {
            logger.info("HandlerClassFactory.getHandler: Loading config from io/github/carlos_emr/carlos/lab/ca/all/upload/message_config.xml, stream is: {}", is != null ? "valid" : "null");

            XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
            doc = parser.parse(is);
            XmlElement root = doc.getRootElement();

            @SuppressWarnings("unchecked")
            List items = root.getChildren();
            logger.info("HandlerClassFactory.getHandler: Found {} handler configs", items.size());
            for (int i = 0; i < items.size(); i++) {
                XmlElement e = (XmlElement) items.get(i);
                msgType = e.getAttributeValue("name");
                String className = e.getAttributeValue("className");
                logger.debug("HandlerClassFactory.getHandler: Checking handler - name: {}, className: {}, looking for: {}", LogSafe.sanitize(msgType), LogSafe.sanitize(className), LogSafe.sanitize(type));
                if (msgType.equals(type) && (className.indexOf(".") == -1)) {
                    msgHandler = "io.github.carlos_emr.carlos.lab.ca.all.upload.handlers." + e.getAttributeValue("className");
                    logger.info("HandlerClassFactory.getHandler: Found matching handler for {}, will use class: {}", LogSafe.sanitize(type), LogSafe.sanitize(msgHandler));
                }
                if (msgType.equals(type) && (className.indexOf(".") != -1)) {
                    msgHandler = className;
                    logger.info("HandlerClassFactory.getHandler: Found matching handler for {}, will use fully qualified class: {}", LogSafe.sanitize(type), LogSafe.sanitize(msgHandler));
                }
            }
        } catch (Exception e) {
            logger.error("Could not parse config file", e);
        }
        // create and return the message handler
        if (msgHandler.equals("")) {
            logger.warn("HandlerClassFactory.getHandler: No handler found for type '{}', using DefaultHandler", LogSafe.sanitize(type));
            return (new DefaultHandler());
        } else {
            try {
                logger.info("HandlerClassFactory.getHandler: Attempting to create handler class: {}", LogSafe.sanitize(msgHandler));
                @SuppressWarnings("unchecked")
                Class classRef = Class.forName(msgHandler);
                MessageHandler mh = (MessageHandler) classRef.newInstance();
                logger.info("HandlerClassFactory.getHandler: Message handler '{}' created successfully", LogSafe.sanitize(msgHandler));
                return (mh);
            } catch (Exception e) {
                logger.error("HandlerClassFactory.getHandler: Could not create message handler: {}, Using default message handler instead", LogSafe.sanitize(msgHandler), e);
                return (new DefaultHandler());
            }
        }
    }

    /**
     * Lists the lab types that have a reader of their own in message_config.xml.
     *
     * @return the configured names; empty when the configuration cannot be read
     */
    public static List<String> configuredTypes() {
        try (InputStream config = HandlerClassFactory.class.getClassLoader().getResourceAsStream(MESSAGE_CONFIG)) {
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
        return (new DefaultHandler());
    }

}
