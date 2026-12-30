# eChart response writer replay

Use this probe for [#7772](https://github.com/carlos-emr/carlos/issues/7772) to separate
filter work from database reads, JSP rendering and network waits. It generates all text
in memory. It accepts no chart, URL or input file.

From the repository root on JDK 25, run the following on both revisions. For a revision
without the probe, use the same Java source file from this directory by absolute path.

```sh
mvn -B -ntp test-compile dependency:build-classpath -DincludeScope=test -Dmdep.outputFile=target/probe.cp
java -Xms2g -Xmx2g -XX:+UseG1GC -XX:+UseCompactObjectHeaders \
  -cp "target/test-classes:target/classes:$(cat target/probe.cp)" \
  scripts/echart-response/ResponseWriterProbe.java
```

Use fresh JVMs and reverse their order in the second pair. Keep logging settings
identical. For quiet runs, point Log4j2 at a local configuration with the root
level off. The CSRF filter normally warns when a large HTML fragment has no
closing head or body tag.

Each row measures **one filter**. The CSRF filter runs on a forward with the
shipped CSRFGuard configuration. The sanitizer runs on a successful request.
Both receive the same prebuilt character array at each chunk size. In the real
chain the sanitizer can receive very different writes after CSRF capture and
replay. Do not sum the two rows to estimate request cost.

Before timing, the probe verifies the entire output using a Spring mock response.
Timed iterations send output to null writers and streams. They still include
filter setup per request, response wrapping, any encoding performed by the
filter itself, writes and a final flush. The CSV shows UTF-16 code units, calls
to the input writer, median thread CPU in microseconds and median thread
allocation in bytes over 31 responses after 150 small or 25 large warmups.
The two sizes approximate 20 and 2,890 notes. The 1,048,576-character case
matches the former buffer directive in `ChartNotesAjax.jsp`.

Use an installed application for last-byte latency, throughput, concurrent
worker CPU, heap use and failed-render checks. A faster replay alone cannot
establish a faster Load All.
