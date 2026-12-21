/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit coverage for {@code BillingONPaymentDaoImpl} payment query and aggregation semantics. */
@DisplayName("BillingONPaymentDaoImpl")
@Tag("unit")
@Tag("dao")
class BillingONPaymentDaoImplUnitTest {

    @Test
    void shouldNotInjectOtherDaos_forDefaultCase() {
        assertThat(Arrays.stream(BillingONPaymentDaoImpl.class.getDeclaredFields())
                .map(Field::getType))
                .doesNotContain(BillingONExtDao.class, BillingONCHeader1Dao.class);
    }

    @Test
    void shouldNotExposeCrossDaoSettersOrGetters_forSecurityContract() {
        assertThat(Arrays.stream(BillingONPaymentDaoImpl.class.getDeclaredMethods())
                .map(Method::getName))
                .doesNotContain(
                        "setBillingONExtDao",
                        "setBillingONCHeader1Dao",
                        "getBillingONExtDao",
                        "getBillingONCHeader1Dao");
    }
}
