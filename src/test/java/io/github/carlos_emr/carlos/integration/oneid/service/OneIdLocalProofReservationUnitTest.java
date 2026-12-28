/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.LoginList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The turns that the checks of one login's local proofs take. FAKE data only. */
@Isolated
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID local proof: one check at a time for each login")
class OneIdLocalProofReservationUnitTest {

    private static final String REMOTE_IP = "203.0.113.53";

    private final OneIdRateLimiter limiter = new OneIdRateLimiter();
    private final Map<String, Object> previousProperties = new HashMap<>();

    @BeforeEach
    void allowThreeWrongAnswers() {
        for (Map.Entry<String, String> property : Map.of("login_lock", "false", "login_local_ip", "",
                "login_max_failed_times", "3", "login_max_duration", "10").entrySet()) {
            previousProperties.put(property.getKey(), CarlosProperties.getInstance().get(property.getKey()));
            CarlosProperties.getInstance().setProperty(property.getKey(), property.getValue());
        }
    }

    @AfterEach
    void restore() {
        previousProperties.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().put(name, value);
            }
        });
        LoginList.getLoginListInstance().remove(REMOTE_IP);
    }

    @Test
    @DisplayName("should ask to try again, and count nothing, while another answer for the login is still being checked")
    void shouldAskToTryAgain_whileAnotherAnswerIsBeingChecked() {
        try (OneIdLocalProofReservation first = reserve(login(4253))) {
            assertThat(first.refusalCode()).isNull();
            for (int again = 0; again < 5; again++) {
                assertThat(refusal(login(4253))).isEqualTo(OneIdLocalProofReservation.BUSY);
            }
            // Those who waited kept no slot from two colleagues at the same address.
            try (OneIdLocalProofReservation second = reserve(login(4254));
                    OneIdLocalProofReservation third = reserve(login(4255))) {
                assertThat(second.refusalCode()).isNull();
                assertThat(third.refusalCode()).isNull();
            }
        }
        assertThat(refusal(login(4253))).isNull();
    }

    @Test
    @DisplayName("should refuse the next answer once the wrong ones have reached the limit of the address")
    void shouldRefuseTheNextAnswer_whenTheAddressLimitIsReached() {
        for (int wrong = 0; wrong < 3; wrong++) {
            try (OneIdLocalProofReservation reservation = reserve(login(4253))) {
                assertThat(reservation.refusalCode()).isNull();
                reservation.recordFailedAttempt();
            }
        }

        assertThat(refusal(login(4253))).isEqualTo(OneIdLocalProofReservation.LOCKED_OUT);
    }

    @Test
    @DisplayName("should refuse the next answer once the wrong ones have reached the limit of the login")
    void shouldRefuseTheNextAnswer_whenTheLoginLimitIsReached() {
        for (int wrong = 0; wrong < OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES; wrong++) {
            assertThat(refusal(login(4253))).isNull();
            limiter.recordLocalProofFailure(4253);
        }

        assertThat(refusal(login(4253))).isEqualTo(OneIdLocalProofReservation.LOCKED_OUT);
        assertThat(refusal(login(4254))).isNull();
    }

    private String refusal(Security login) {
        try (OneIdLocalProofReservation reservation = reserve(login)) {
            return reservation.refusalCode();
        }
    }

    private OneIdLocalProofReservation reserve(Security login) {
        return OneIdLocalProofReservation.reserve(limiter, login, REMOTE_IP, 1L);
    }

    private static Security login(int securityNo) {
        Security login = new Security();
        login.setSecurityNo(securityNo);
        login.setUserName("fakelogin" + securityNo);
        return login;
    }
}
