/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import io.github.carlos_emr.CarlosProperties;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.apache.commons.lang3.Strings;

/**
 * Pages of one province, because they use its billing tables or its health services. In another province
 * their addresses do not exist: 404 for everybody, whatever their rights.
 *
 * @since 2026-12-29
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface OnlyInProvince {

    Province value();

    /** The provinces that have pages of their own. */
    enum Province {
        ONTARIO("ON"),
        BRITISH_COLUMBIA("BC");

        private final String region;

        Province(String region) {
            this.region = region;
        }

        /** Whether this installation bills in the province: that also decides which tables its database has. */
        public boolean isHere() {
            return Strings.CI.equals(region, CarlosProperties.getInstance().getProperty("billregion", "").trim());
        }
    }
}
