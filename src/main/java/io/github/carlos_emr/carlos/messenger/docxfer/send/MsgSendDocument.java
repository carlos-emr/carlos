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


package io.github.carlos_emr.carlos.messenger.docxfer.send;

import java.util.Set;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;

/**
 * Takes the items of a chart that were not ticked out of the list that is sent with a message.
 *
 * @since 2002
 */
public class MsgSendDocument {

    /**
     * Keeps the ticked items and those that cannot be removed. A table without any item goes as well.
     *
     * @param document the list as XML
     * @param ticked the {@code itemId} of each ticked item
     * @throws NullPointerException if the text is not XML
     */
    public Document keep(String document, Set<String> ticked) {
        Document list = MsgCommxml.parseXML(document);
        Element root = list.getDocumentElement();
        // From the end: the lists of the DOM shrink with each element that is removed.
        NodeList items = root.getElementsByTagName("item");
        for (int i = items.getLength() - 1; i >= 0; i--) {
            Element item = (Element) items.item(i);
            if (!"false".equals(item.getAttribute("removable")) && !ticked.contains(item.getAttribute("itemId"))) {
                item.getParentNode().removeChild(item);
            }
        }
        NodeList tables = root.getElementsByTagName("table");
        for (int i = tables.getLength() - 1; i >= 0; i--) {
            Element table = (Element) tables.item(i);
            if (!table.hasChildNodes()) {
                table.getParentNode().removeChild(table);
            }
        }
        return list;
    }
}
