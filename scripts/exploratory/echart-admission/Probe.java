// Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import com.sun.management.OperatingSystemMXBean;
import java.io.BufferedWriter;
import java.lang.instrument.Instrumentation;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Optional test JVM sampler for #7759. No class transformation, SQL, request data or remote JMX. */
public final class Probe {
    public static void premain(String file, Instrumentation instrumentation) {
        Thread.ofPlatform().daemon().name("chart-sampler").start(() -> {
            try (var writer = Files.newBufferedWriter(Path.of(file), StandardOpenOption.CREATE_NEW)) {
                sample(writer, dataSource(instrumentation));
            } catch (Exception failure) {
                throw new IllegalStateException("Chart sampling failed", failure);
            }
        });
    }

    // Wait for the application's own initialization in Tomcat's webapp class loader.
    private static Object dataSource(Instrumentation instrumentation) throws ReflectiveOperationException, InterruptedException {
        for (int i = 0; i < 240; i++) {
            Thread.sleep(1000);
            for (Class<?> type : instrumentation.getAllLoadedClasses()) {
                if (type.getName().equals("io.github.carlos_emr.carlos.utility.SpringUtils")
                        && type.getMethod("getBeanFactory").invoke(null) != null) {
                    return type.getMethod("getBean", String.class).invoke(null, "dataSource");
                }
            }
        }
        throw new IllegalStateException("No CARLOS data source");
    }

    private static void sample(BufferedWriter writer, Object pool) throws Exception {
        var os = ManagementFactory.getPlatformMXBean(OperatingSystemMXBean.class);
        var collectors = ManagementFactory.getGarbageCollectorMXBeans();
        var active = pool.getClass().getMethod("getNumActive");
        var waiting = pool.getClass().getMethod("getNumWaiters");
        writer.write("epochMs,cpuNs,collections,gcMs,active,waiting\n");
        while (true) {
            long count = collectors.stream().mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
            long ms = collectors.stream().mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
            writer.write(System.currentTimeMillis() + "," + os.getProcessCpuTime() + "," + count + "," + ms
                    + "," + active.invoke(pool) + "," + waiting.invoke(pool) + "\n");
            writer.flush();
            Thread.sleep(20);
        }
    }
}
