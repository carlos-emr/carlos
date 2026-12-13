/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.TypeListResult;
import ca.ontario.health.edt.UpdateRequest;
import ca.ontario.health.edt.UploadData;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.*;

/**
 * Defines utility methods for action classes.
 */
public class ActionUtils {

    /** An EDT resource id as the selection forms post it: ASCII digits and nothing else. */
    private static final Pattern RESOURCE_ID = Pattern.compile("[0-9]+");

    static Detail getDetails(HttpServletRequest request) {
        Detail result = (Detail) request.getSession().getAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST);
        return result;
    }

    static void setDetails(HttpServletRequest request, Detail detail) {
        request.getSession().setAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST, detail); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
    }

    static void removeDetails(HttpServletRequest request) {
        request.getSession().removeAttribute(McedtConstants.SESSION_KEY_RESOURCE_LIST);
    }

    static void clearUpdateList(HttpServletRequest request) {
        clear(request.getSession(), SESSION_KEY_MCEDT_UPDATES);
    }

    static List<UpdateRequest> getUpdateList(HttpServletRequest request) {
        return getUpdateList(request.getSession());
    }

    static List<UpdateRequest> getUpdateList(HttpSession session) {
        return getSessionList(session, SESSION_KEY_MCEDT_UPDATES);
    }

    static List<UploadData> getUploadList(HttpServletRequest request) {
        return getUploadList(request.getSession());
    }

    static void clearUploadList(HttpServletRequest request) {
        clear(request.getSession(), SESSION_KEY_MCEDT_UPLOADS);
    }

    static List<UploadData> getUploadList(HttpSession session) {
        return getSessionList(session, SESSION_KEY_MCEDT_UPLOADS);
    }

    private static void clear(HttpSession session, String sessionKey) {
        session.removeAttribute(sessionKey);
    }

    private static <T> List<T> getSessionList(HttpSession session, String sessionKey) {
        @SuppressWarnings("unchecked")
        List<T> result = (List<T>) session.getAttribute(sessionKey);
        if (result == null) {
            result = new ArrayList<T>();
            session.setAttribute(sessionKey, result); // nosemgrep: tainted-session-from-http-request -- initialized empty list, not from user input
        }
        return result;
    }

    /**
     * Reads the posted EDT resource ids, in request order.
     *
     * <p>Ids are kept as {@link BigInteger} so one larger than an {@code int} reaches the EDT
     * service intact. A value that is blank, signed, padded or not plain ASCII digits is refused
     * with {@link McedtResourceIdException}, which the {@code integration} Struts package answers
     * with HTTP 400; every caller reads the ids before it calls the service or writes a byte.</p>
     *
     * @param request HttpServletRequest the MCEDT request carrying {@code resourceId} values
     * @return List&lt;BigInteger&gt; the ids; empty when none was posted
     * @throws McedtResourceIdException when a posted id is not a whole number
     */
    public static List<BigInteger> getResourceIds(HttpServletRequest request) {
        String[] resourceIds = request.getParameterValues(REQUEST_ATTR_KEY_RESOURCE_ID);

        List<BigInteger> ids = new ArrayList<BigInteger>();
        if (resourceIds == null) {
            return ids;
        }

        for (String i : resourceIds) {
            // new BigInteger alone would also take "+1", "-1" and non-ASCII digits, and throws
            // NumberFormatException (an HTTP 500) for anything else.
            if (i == null || !RESOURCE_ID.matcher(i).matches()) {
                throw new McedtResourceIdException();
            }
            ids.add(new BigInteger(i));
        }
        return ids;
    }

    static TypeListResult getTypeList(HttpServletRequest request) {
        return (TypeListResult) request.getSession().getAttribute(McedtConstants.SESSION_KEY_TYPE_LIST);
    }

    static void setTypeList(HttpServletRequest request, TypeListResult result) {
        request.getSession().setAttribute(McedtConstants.SESSION_KEY_TYPE_LIST, result); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
    }

    static void removeTypeList(HttpServletRequest request) {
        request.getSession().removeAttribute(McedtConstants.SESSION_KEY_TYPE_LIST);
    }
}
