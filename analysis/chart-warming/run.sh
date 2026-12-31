#!/bin/sh
# Run from this directory with the four dependency jars under LIBS.
set -eu
: "${REPLAY_PASSWORD:?provision the disposable fixture first}"
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
cp="$out:${LIBS:?set LIBS}/*:${RESOURCES:-../../src/main/resources}"
javac -d "$out" -cp "$cp" Replay.java ReplayTest.java
java -cp "$cp" ReplayTest
echo 'arm,size,run,opens,loads,hits,pm_hits,unused,invalidated,skipped,sql,prime_us,p50_us,p95_us,am_us,pm_us,probe95_us,pool95_us,cpu_ms,wall_us,heap_kib,peak_rows,gc,rss_kib,duplicates,errors'
for size in 16 64; do
    for arm in A B C D15 D5 E; do
        java -Xms128m -Xmx256m -cp "$cp" Replay "$arm" "$size"
    done
done
