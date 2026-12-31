/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.web;

import io.github.carlos_emr.carlos.form.engine.lifecycle.FormRefusal;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import org.apache.logging.log4j.Logger;

/** The native form script expects JSON for every refusal, including failures before the record is read. */
final class NativeFormResponse {
    private static final Logger LOGGER = MiscUtils.getLogger();

    private NativeFormResponse() { }

    @FunctionalInterface
    interface Handler {
        void answer(LoggedInInfo user, HttpSession session, FormAddress address) throws FormRefusal, RequestRefused, IOException;
    }

    static void send(HttpServletRequest request, HttpServletResponse response, FormAudit audit, Handler handler) throws IOException {
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        HttpSession session = request.getSession(false);
        FormAddress address = FormAddress.NONE;
        try {
            address = FormAddress.of(request);
            handler.answer(user, session, address);
        } catch (RequestRefused refusal) {
            audit.write(user, FormAudit.Event.REFUSED, address, "invalid");
            JsonReply.refuse(response, refusal);
        } catch (FormRefusal refusal) {
            audit.write(user, FormAudit.Event.of(refusal), address, FormAudit.detail(refusal));
            JsonReply.refuse(response, refusal);
        } catch (SecurityException denied) {
            audit.write(user, FormAudit.Event.REFUSED, address, "denied");
            JsonReply.deny(response);
        } catch (RuntimeException failure) {
            LOGGER.error("Form request failed ({})", LogSafe.exceptionTrace(failure));
            if (response.isCommitted()) throw failure;
            response.resetBuffer();
            JsonReply.fail(response);
        }
    }
}
