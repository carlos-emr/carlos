/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.Writer;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;

import com.sun.management.ThreadMXBean;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletOutputStream;
import org.springframework.mock.web.DelegatingServletOutputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.app.CsrfGuardScriptInjectionFilter;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;

/** Standalone synthetic fragment replay for #7772. No JSP, database or socket in timed runs. */
public final class ResponseWriterProbe {
    private static final ThreadMXBean THREAD = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static final int SAMPLES = 31;

    private ResponseWriterProbe() {
    }

    public static void main(String[] args) throws Exception {
        var sanitizer = new ResponseSanitizationFilter();
        sanitizer.init(null);
        var injection = new CsrfGuardScriptInjectionFilter();
        try (var csrf = CsrfGuardFixture.loadShippedConfiguration()) {
            if (!csrf.guard().isEnabled()) {
                throw new IllegalStateException("CSRFGuard must be enabled");
            }
            System.out.println("filter,chars,chunk,calls,median_cpu_us,median_alloc_bytes");
            for (int notes : new int[]{20, 2890}) {
                String note = "<div class=\"note\">" + "<span>FAKE café &amp; 文</span>\n".repeat(80) + "</div>\n";
                String fragment = note.repeat(notes) + "<div hidden data-note-batch></div>";
                for (int chunk : new int[]{64, 8192, 1024 * 1024}) {
                    measure(injection, DispatcherType.FORWARD, fragment, chunk);
                    measure(sanitizer, DispatcherType.REQUEST, fragment, chunk);
                }
            }
        }
    }

    private static void measure(Filter filter, DispatcherType dispatch, String fragment, int chunk) throws Exception {
        var request = new MockHttpServletRequest("POST", "/carlos/CaseManagementViewNotesPage");
        request.setContextPath("/carlos");
        request.setDispatcherType(dispatch);
        char[] page = fragment.toCharArray();
        FilterChain render = (req, res) -> {
            if (res instanceof MockHttpServletResponse) {
                throw new AssertionError("Filter did not wrap the response");
            }
            res.setContentType("text/html;charset=UTF-8");
            PrintWriter writer = res.getWriter();
            for (int pos = 0; pos < page.length; pos += chunk) {
                writer.write(page, pos, Math.min(chunk, page.length - pos));
            }
            writer.flush();
        };
        var check = new MockHttpServletResponse();
        filter.doFilter(request, check, render);
        if (!fragment.equals(check.getContentAsString())) {
            throw new AssertionError("Fragment changed during replay");
        }

        var sink = new MockHttpServletResponse() {
            private final ServletOutputStream stream = new DelegatingServletOutputStream(OutputStream.nullOutputStream());
            private final PrintWriter writer = new PrintWriter(Writer.nullWriter());

            @Override
            public ServletOutputStream getOutputStream() {
                return stream;
            }

            @Override
            public PrintWriter getWriter() {
                return writer;
            }
        };
        long[] cpu = new long[SAMPLES];
        long[] allocated = new long[SAMPLES];
        int warmups = page.length < 100_000 ? 150 : 25;
        for (int i = -warmups; i < SAMPLES; i++) {
            long before = THREAD.getCurrentThreadCpuTime();
            long bytes = THREAD.getCurrentThreadAllocatedBytes();
            filter.doFilter(request, sink, render);
            if (i >= 0) {
                cpu[i] = THREAD.getCurrentThreadCpuTime() - before;
                allocated[i] = THREAD.getCurrentThreadAllocatedBytes() - bytes;
            }
        }
        Arrays.sort(cpu);
        Arrays.sort(allocated);
        System.out.printf(Locale.ROOT, "%s,%d,%d,%d,%.1f,%d%n", filter.getClass().getSimpleName(),
                page.length, chunk, Math.ceilDiv(page.length, chunk), cpu[SAMPLES / 2] / 1000.0, allocated[SAMPLES / 2]);
    }
}
