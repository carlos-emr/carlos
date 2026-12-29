/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.HandlerInterceptor;

import io.github.carlos_emr.carlos.app.mvc.PagePath;

/**
 * Refuses the addresses of BC billing in another province before a controller or a page reads the
 * provincial tables.
 *
 * @since 2026-11-09
 */
public final class BcBillingProvinceInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        String address = PagePath.of(request);
        boolean bcOnly = address.startsWith("/billing/CA/BC/") || "/quickBillingBC".equals(address)
                || "/saveQuickBillingBC".equals(address);
        return !bcOnly || BcBillingRequestGuards.requireBcProvince(response);
    }
}
