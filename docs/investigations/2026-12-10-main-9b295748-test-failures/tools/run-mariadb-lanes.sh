#!/bin/bash
export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH
SP=${SP:?set SP to a scratch directory holding lanes.json}
cd "${CARLOS_SRC:-.}"
export CARLOS_TEST_MARIADB_DAO=true CARLOS_TEST_MARIADB_USER=root
tests() { python3 -c "import json;print(json.load(open('$SP/lanes.json'))['$1'])"; }
run() { # name line schema province url forks extra...
  name=$1; line=$2; schema=$3; prov=$4; url=$5; forks=$6; shift 6
  echo "=== LANE $name(11.8.8) start $(date +%T)" >> $SP/lanes-summary.log
  env CARLOS_TEST_MARIADB_SCHEMA=$schema ${prov:+CARLOS_TEST_MARIADB_PROVINCE=$prov} CARLOS_TEST_MARIADB_URL=$url \
    mvn -o -B -ntp test -Dcheckstyle.skip=true -Djacoco.skip=true -Dtest="$(tests $line)" -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false \
    "-Dgroups=spring-context | mariadb-native" -Dtest.forkCount=$forks -Dsurefire.reportNameSuffix=$name -Dtest.reportsDirectory=target/surefire-mariadb-$name "$@" > $SP/lane-$name.log 2>&1
  echo "=== LANE $name(11.8.8) end $(date +%T) rc=$?: $(grep -E 'Tests run:.*Skipped: [0-9]+$' $SP/lane-$name.log | tail -1)" >> $SP/lanes-summary.log
}
rm -f $SP/lanes-summary.log
run generated 425 generated "" jdbc:mariadb://127.0.0.1:3308/ 2 -DexcludedGroups=flyway-schema
run flyway-on 438 flyway on jdbc:mariadb://127.0.0.1:3308/ 1 -Dcarlos.test.schema.expected=flyway
run flyway-bc 452 flyway bc jdbc:mariadb://127.0.0.1:3308/ 1
run legacy-url 464 flyway "" jdbc:mysql://127.0.0.1:3308/ 1 -Dcarlos.test.schema.expected=flyway
echo ALL-LANES-DONE >> $SP/lanes-summary.log
