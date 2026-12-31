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
package io.github.carlos_emr.carlos.integration.mcedt;

import ca.ontario.health.edt.Detail;
import ca.ontario.health.edt.EDTDelegate;
import ca.ontario.health.edt.ResponseResult;
import ca.ontario.health.edt.TypeListResult;
import ca.ontario.health.edt.UpdateRequest;
import ca.ontario.health.edt.UploadData;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.commons.lang3.ArrayUtils;

import static io.github.carlos_emr.carlos.integration.mcedt.McedtConstants.*;

/**
 * What the MCEDT pages read from a request and keep in the session.
 */
public class ActionUtils {

    /** An EDT resource id as the selection forms post it: ASCII digits and nothing else. */
    private static final Pattern RESOURCE_ID = Pattern.compile("\\d+");

    static Detail getDetails(HttpServletRequest request) {
        return (Detail) request.getSession().getAttribute(SESSION_KEY_RESOURCE_LIST);
    }

    static void setDetails(HttpServletRequest request, Detail detail) {
        request.getSession().setAttribute(SESSION_KEY_RESOURCE_LIST, detail); // nosemgrep: tainted-session-from-http-request -- MCEDT resource list from EDT service response
    }

    static void removeDetails(HttpServletRequest request) {
        request.getSession().removeAttribute(SESSION_KEY_RESOURCE_LIST);
    }

    static List<UpdateRequest> getUpdateList(HttpSession session) {
        return getSessionList(session, SESSION_KEY_MCEDT_UPDATES);
    }

    static List<UploadData> getUploadList(HttpSession session) {
        return getSessionList(session, SESSION_KEY_MCEDT_UPLOADS);
    }

    private static <T> List<T> getSessionList(HttpSession session, String sessionKey) {
        @SuppressWarnings("unchecked")
        List<T> result = (List<T>) session.getAttribute(sessionKey);
        if (result == null) {
            result = new ArrayList<>();
            session.setAttribute(sessionKey, result); // nosemgrep: tainted-session-from-http-request -- initialized empty list, not from user input
        }
        return result;
    }

    /**
     * Reads the posted EDT resource ids, in request order.
     *
     * <p>Ids are kept as {@link BigInteger} so one larger than an {@code int} reaches the EDT
     * service intact. A value that is blank, signed, padded or not plain ASCII digits is refused
     * with {@link McedtResourceIdException}, which {@link McedtFailures} answers with HTTP 400;
     * every caller reads the ids before it calls the service or writes a byte.</p>
     *
     * @param request HttpServletRequest the MCEDT request carrying {@code resourceId} values
     * @return List&lt;BigInteger&gt; the ids; empty when none was posted
     * @throws McedtResourceIdException when a posted id is not a whole number
     */
    public static List<BigInteger> getResourceIds(HttpServletRequest request) {
        List<BigInteger> ids = new ArrayList<>();
        for (String i : ArrayUtils.nullToEmpty(request.getParameterValues(REQUEST_ATTR_KEY_RESOURCE_ID))) {
            // new BigInteger alone would also take "+1", "-1" and non-ASCII digits, and throws
            // NumberFormatException (an HTTP 500) for anything else.
            if (i == null || !RESOURCE_ID.matcher(i).matches()) {
                throw new McedtResourceIdException();
            }
            ids.add(new BigInteger(i));
        }
        return ids;
    }

    /** The file types of the Ministry, asked for once per session; {@code null} with a message when it does not send them. */
    public static TypeListResult getTypeList(HttpServletRequest request, EDTDelegate delegate, PageMessages messages) {
        HttpSession session = request.getSession();
        TypeListResult types = (TypeListResult) session.getAttribute(SESSION_KEY_TYPE_LIST);
        if (types == null) {
            try {
                types = delegate.getTypeList();
                session.setAttribute(SESSION_KEY_TYPE_LIST, types); // nosemgrep: tainted-session-from-http-request -- MCEDT type list from EDT service response
            } catch (Exception e) {
                McedtMessageCreator.addFailure(messages, "resourceAction.getTypeList.fault", e);
            }
        }
        return types;
    }

    /** Whether the Ministry has done what it was asked to do with a file. */
    public static boolean isAccepted(ResponseResult answer) {
        return answer.getResult() != null && "IEDTS0001".equals(answer.getResult().getCode());
    }
}
