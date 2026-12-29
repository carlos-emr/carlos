/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.ObjectProvider;

/**
 * A bean that this server may have to do without: one that is created on first use and whose settings may
 * be missing or wrong. The page then says so or leaves that part out, instead of failing as a whole.
 *
 * @since 2026-12-29
 */
public final class OptionalBean {

    private static final Logger logger = MiscUtils.getLogger();

    private OptionalBean() {
    }

    /**
     * The bean, created now if this is its first use.
     *
     * @return {@code null} when the bean is not defined or cannot be created; the reason is logged
     */
    public static <T> T orNull(ObjectProvider<T> bean) {
        try {
            return bean.getIfAvailable();
        } catch (RuntimeException failure) {
            logger.warn("An optional service is not available: {}", LogSafe.exceptionTrace(failure));
            return null;
        }
    }
}
