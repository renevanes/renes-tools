#!/usr/bin/env bash
# shellcheck disable=SC2034
# Inladen vanuit de twee builds en de JVM-tests.
KEEPASS_JARS=("$T/keepass/kotpass-0.13.0.jar" "$T/keepass/okio-jvm-3.15.0.jar" "$T/keepass/kotlin-stdlib-2.1.21.jar")
KEEPASS_CP="$(IFS=:; echo "${KEEPASS_JARS[*]}")"
