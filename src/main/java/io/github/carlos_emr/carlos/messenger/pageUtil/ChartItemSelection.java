/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.messenger.docxfer.send.MsgSendDocument;
import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Items of a chart that are ticked on a page. The page sends the whole list of items as {@code xmlDoc} (XML in Base64) and
 * one box {@code item0}, {@code item1}, … for each of them; the number is the {@code itemId} in the list.
 *
 * @param document the whole list, as it was sent
 * @param ticked the numbers of the ticked items
 */
record ChartItemSelection(String document, Set<String> ticked) {

    private static final String DOCUMENT = "xmlDoc";
    private static final String BOX = "item";

    static ChartItemSelection of(HttpServletRequest request) {
        return new ChartItemSelection(request.getParameter(DOCUMENT), Collections.list(request.getParameterNames()).stream()
                .filter(name -> name.matches(BOX + "[0-9]+") && "on".equals(request.getParameter(name)))
                .map(name -> name.substring(BOX.length()))
                .collect(Collectors.toUnmodifiableSet()));
    }

    /**
     * The list with the ticked items only, as XML.
     *
     * @throws ResponseStatusException 400 if there is no list or it cannot be read
     */
    String toXml() {
        if (document == null || document.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing xmlDoc");
        }
        String xml;
        try {
            xml = MsgCommxml.toXML(new MsgSendDocument().keep(MsgCommxml.decode64(document), ticked));
        } catch (RuntimeException unreadable) {
            MiscUtils.getLogger().warn("The items of a chart could not be read ({})", unreadable.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed xmlDoc");
        }
        if (xml == null || xml.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Malformed xmlDoc");
        }
        return xml;
    }
}
