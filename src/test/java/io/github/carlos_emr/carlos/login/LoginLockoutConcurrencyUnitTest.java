/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import io.github.carlos_emr.carlos.webserv.WsUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Concurrency regression tests proving that parallel login bursts across both web
 * ({@link LoginCheckLogin#isBlockAndReserve}) and SOAP ({@link WsUtils}) cannot bypass
 * {@code login_max_failed_times} (including {@code login_max_failed_times=1}) via the
 * check-then-act window while BCrypt executes (#6778).
 *
 * @since 2026-12-06
 */
@Isolated
@Tag("unit")
@Tag("login")
@Tag("security")
@DisplayName("Login lockout concurrency atomicity")
class LoginLockoutConcurrencyUnitTest extends CarlosUnitTestBase {

    private static final String WAN_IP = "203.0.113.88";
    private static final String USER = "ConcurrentLockUser";
    private static final String[] TOUCHED_PROPERTIES = {
            "login_lock", "login_max_failed_times", "login_max_duration", "login_local_ip",
            "mandatory_password_reset"
    };

    private final Map<String, String> previousProperties = new HashMap<>();

    @BeforeEach
    void setUp() {
        CarlosProperties props = CarlosProperties.getInstance();
        for (String key : TOUCHED_PROPERTIES) {
            previousProperties.put(key, props.getProperty(key));
        }
        props.setProperty("login_lock", "true");
        props.setProperty("login_max_failed_times", "3");
        props.setProperty("login_max_duration", "10");
        props.setProperty("login_local_ip", "10.255");
        props.setProperty("mandatory_password_reset", "true");
        clearLocks();
    }

    @AfterEach
    void tearDown() {
        CarlosProperties props = CarlosProperties.getInstance();
        previousProperties.forEach((key, value) -> {
            if (value == null) {
                props.remove(key);
            } else {
                props.setProperty(key, value);
            }
        });
        previousProperties.clear();
        clearLocks();
    }

    private static void clearLocks() {
        LoginList.getLoginListInstance().remove(WAN_IP);
        new LoginCheckLogin().unlock(USER);
    }

    @Test
    @DisplayName("should allow at most login_max_failed_times parallel password checks under concurrent burst")
    void shouldCapParallelAttempts_whenBurstExceedsMaxFailedTimes() throws Exception {
        int maxFailed = 3;
        int threads = 20;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch allReservedEntered = new CountDownLatch(maxFailed);
        CountDownLatch releaseBcrypt = new CountDownLatch(1);
        AtomicInteger bcryptExecutions = new AtomicInteger();
        AtomicInteger blockedCount = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    await(startGate);
                    LoginCheckLogin check = new LoginCheckLogin();
                    if (check.isBlockAndReserve(WAN_IP, USER)) {
                        blockedCount.incrementAndGet();
                        return;
                    }
                    try {
                        bcryptExecutions.incrementAndGet();
                        allReservedEntered.countDown();
                        await(releaseBcrypt);
                        check.updateLoginList(WAN_IP, USER);
                    } finally {
                        check.releaseReservedAttempt();
                    }
                }));
            }
            startGate.countDown();
            assertThat(allReservedEntered.await(5, TimeUnit.SECONDS)).isTrue();
            // Brief yield so all remaining threads hit isBlockAndReserve while the 3 slots are in flight.
            Thread.sleep(50);
            releaseBcrypt.countDown();
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(bcryptExecutions.get()).isEqualTo(maxFailed);
        assertThat(blockedCount.get()).isEqualTo(threads - maxFailed);
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isTrue();
    }

    @Test
    @DisplayName("should enforce single-attempt lockout immediately when login_max_failed_times is 1")
    void shouldBlockAfterSingleAttempt_whenMaxFailedTimesIsOne() throws Exception {
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "1");
        int threads = 10;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch finishFirst = new CountDownLatch(1);
        AtomicInteger admitted = new AtomicInteger();
        AtomicInteger blocked = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    await(startGate);
                    LoginCheckLogin check = new LoginCheckLogin();
                    if (check.isBlockAndReserve(WAN_IP, USER)) {
                        blocked.incrementAndGet();
                        return;
                    }
                    try {
                        admitted.incrementAndGet();
                        firstEntered.countDown();
                        await(finishFirst);
                        check.updateLoginList(WAN_IP, USER);
                    } finally {
                        check.releaseReservedAttempt();
                    }
                }));
            }
            startGate.countDown();
            assertThat(firstEntered.await(5, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(50);
            finishFirst.countDown();
            for (Future<?> f : futures) {
                f.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(admitted.get()).isEqualTo(1);
        assertThat(blocked.get()).isEqualTo(threads - 1);
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isTrue();
    }

    @Test
    @DisplayName("should release reserved slot and leave lock list clean when login succeeds")
    void shouldReleaseSlotAndLeaveLockListClean_whenLoginSucceeds() {
        LoginCheckLogin check = new LoginCheckLogin();
        assertThat(check.isBlockAndReserve(WAN_IP, USER)).isFalse();
        // Pure in-flight reservation must not appear as a locked account on the Unlock screen.
        assertThat(new LoginCheckLogin().findLockList()).doesNotContain(USER);

        check.releaseReservedAttempt();

        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isFalse();
        assertThat(new LoginCheckLogin().findLockList()).doesNotContain(USER);
    }

    @Test
    @DisplayName("should enforce atomic lockout cap across concurrent SOAP password attempts")
    void shouldCapParallelSoapPasswordAttempts_underConcurrentBurst() throws Exception {
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        int maxFailed = 3;
        int threads = 15;
        CountDownLatch startGate = new CountDownLatch(1);
        CountDownLatch allAdmitted = new CountDownLatch(maxFailed);
        CountDownLatch finishChecks = new CountDownLatch(1);
        AtomicInteger verifierCalls = new AtomicInteger();

        ProviderDao providers = mock(ProviderDao.class);
        Provider active = new Provider();
        active.setProviderNo("88");
        active.setStatus("1");
        when(providers.getProvider("88")).thenReturn(active);

        AccountLivenessResolver liveness = mock(AccountLivenessResolver.class);
        when(liveness.isLoginLive(88)).thenReturn(true);

        SecurityManager passwords = mock(SecurityManager.class);
        when(passwords.validatePassword(anyString(), any(Security.class))).thenAnswer(inv -> {
            verifierCalls.incrementAndGet();
            allAdmitted.countDown();
            await(finishChecks);
            return false;
        });

        // Mockito.mockStatic(SpringUtils.class) is thread-local to the test thread, so worker
        // threads resolve beans through SpringUtils.beanFactory directly. Install a thread-safe
        // StaticListableBeanFactory for the duration of this isolated concurrent burst test.
        StaticListableBeanFactory beanFactory = new StaticListableBeanFactory();
        beanFactory.addBean("providerDao", providers);
        beanFactory.addBean("accountLivenessResolver", liveness);
        beanFactory.addBean("soapTokenService", mock(SoapTokenService.class));
        beanFactory.addBean("securityManager", passwords);

        Security account = new Security();
        account.setId(88);
        account.setUserName(USER);
        account.setProviderNo("88");
        account.setPassword("{bcrypt}$2b$10$dummyhashvaluefortestonly00000000000000000000000000");
        account.setBExpireset(0);
        account.setBLocallockset(0);
        account.setBRemotelockset(0);
        account.setForcePasswordReset(Boolean.FALSE);

        BeanFactory previousFactory = (BeanFactory) ReflectionTestUtils.getField(SpringUtils.class, "beanFactory");
        ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", beanFactory);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    await(startGate);
                    MockHttpServletRequest req = new MockHttpServletRequest();
                    req.setRemoteAddr(WAN_IP);
                    return WsUtils.checkAuthenticationAndSetLoggedInInfo(req, USER, account, "FAKE-wrong");
                }));
            }
            startGate.countDown();
            assertThat(allAdmitted.await(5, TimeUnit.SECONDS)).isTrue();
            Thread.sleep(50);
            finishChecks.countDown();
            for (Future<Boolean> f : futures) {
                assertThat(f.get(5, TimeUnit.SECONDS)).isFalse();
            }
        } finally {
            pool.shutdownNow();
            ReflectionTestUtils.setField(SpringUtils.class, "beanFactory", previousFactory);
        }

        assertThat(verifierCalls.get()).isEqualTo(maxFailed);
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isTrue();
    }

    @Test
    @DisplayName("should bypass reservation on LAN, block when maxFailedTimes <= 0, fall back to defaults on blank properties, and handle concurrent unlock")
    void shouldHandleEdgeCases_forAtomicLockoutReservation() {
        // LAN client bypasses lockout reservation
        LoginCheckLogin lanCheck = new LoginCheckLogin();
        assertThat(lanCheck.isBlockAndReserve("10.255.1.5", USER)).isFalse();
        lanCheck.releaseReservedAttempt();

        // maxFailedTimes <= 0 blocks immediately
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "0");
        assertThat(new LoginCheckLogin().isBlockAndReserve(WAN_IP, USER)).isTrue();

        // Blank/missing properties fall back to defaults cleanly
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "   ");
        CarlosProperties.getInstance().remove("login_max_duration");
        LoginCheckLogin defaultCheck = new LoginCheckLogin();
        assertThat(defaultCheck.isBlockAndReserve(WAN_IP, USER)).isFalse();
        // Before auth(), lb is null -> isPasswordHashUpgradeNeeded() is false
        assertThat(defaultCheck.isPasswordHashUpgradeNeeded()).isFalse();

        // Admin unlocks account while attempt is in flight -> commit releases pending without re-locking
        new LoginCheckLogin().unlock(USER);
        defaultCheck.updateLoginList(WAN_IP, USER);
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isFalse();

        // Releasing a slot when entry still has committed failures preserves the entry
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "3");
        LoginCheckLogin failFirst = new LoginCheckLogin();
        assertThat(failFirst.isBlockAndReserve(WAN_IP, USER)).isFalse();
        failFirst.updateLoginList(WAN_IP, USER);
        LoginCheckLogin succeedSecond = new LoginCheckLogin();
        assertThat(succeedSecond.isBlockAndReserve(WAN_IP, USER)).isFalse();
        succeedSecond.releaseReservedAttempt();
        assertThat(new LoginCheckLogin().findLockList()).contains(USER);

        // Admin unlocks while an attempt is in flight and that attempt then succeeds (releases)
        LoginCheckLogin unlockedWhileInFlight = new LoginCheckLogin();
        assertThat(unlockedWhileInFlight.isBlockAndReserve(WAN_IP, USER)).isFalse();
        new LoginCheckLogin().unlock(USER);
        unlockedWhileInFlight.releaseReservedAttempt();
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isFalse();

        // Calling isBlockAndReserve twice on the same instance releases the first slot without leaking pending
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "1");
        LoginCheckLogin doubleReserve = new LoginCheckLogin();
        assertThat(doubleReserve.isBlockAndReserve(WAN_IP, USER)).isFalse();
        assertThat(doubleReserve.isBlockAndReserve(WAN_IP, USER)).isFalse();
        doubleReserve.releaseReservedAttempt();
        assertThat(new LoginCheckLogin().isBlock(WAN_IP, USER)).isFalse();

        // Malformed non-numeric lockout properties fall back to defaults instead of throwing HTTP 500
        CarlosProperties.getInstance().setProperty("login_max_failed_times", "not-a-number");
        CarlosProperties.getInstance().setProperty("login_max_duration", "bad-mins");
        CarlosProperties.getInstance().setProperty("login_lock", "false");
        LoginCheckLogin malformedProps = new LoginCheckLogin();
        assertThat(malformedProps.isBlockAndReserve(WAN_IP, USER)).isFalse();
        malformedProps.updateLoginList(WAN_IP, USER);
        // 1 failure below default max_failed_times=3 -> entry exists in IP mode but is not blocked
        assertThat(new LoginCheckLogin().isBlock(WAN_IP)).isFalse();
        new LoginCheckLogin().unlock(WAN_IP);
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new AssertionError("Timed out waiting on test latch");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted waiting on test latch", e);
        }
    }
}
