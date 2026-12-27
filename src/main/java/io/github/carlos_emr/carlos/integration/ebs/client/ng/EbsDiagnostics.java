/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import jakarta.xml.ws.handler.MessageContext;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Optional EBS diagnostics. Only the numeric response status may be read from the message. */
public final class EbsDiagnostics {
    private static final Logger LOGGER = LogManager.getLogger(EbsDiagnostics.class);

    private EbsDiagnostics() { }

    public static void record(boolean outbound, Map<String, ?> context) {
        if (outbound) {
            LOGGER.info("EBS request prepared");
        } else {
            Object status = context.get(MessageContext.HTTP_RESPONSE_CODE);
            LOGGER.info("EBS response processed: httpStatus={}",
                    status instanceof Integer code && code >= 100 && code <= 599 ? code : -1);
        }
    }
}
