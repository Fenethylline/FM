#!/usr/bin/env bash
# Compiles and tests core:common using only the jars shipped inside a Gradle install (no network).
set -euo pipefail
cd "$(dirname "$0")/.."
LIB="${GRADLE_LIB:-/opt/gradle/lib}"
OUT="$(mktemp -d)"
trap 'rm -rf "$OUT"' EXIT
STD=$(ls "$LIB"/kotlin-stdlib-[0-9]*.jar)
JUNIT="$(ls "$LIB"/junit-4*.jar):$(ls "$LIB"/hamcrest-core*.jar)"
# Archive formats: the jars Gradle itself ships are enough for the tests.
Z="$(ls "$LIB"/commons-compress-*.jar):$(ls "$LIB"/commons-io-*.jar):$(ls "$LIB"/commons-lang3-*.jar):$(ls "$LIB"/commons-codec-*.jar)"
java -cp "$LIB/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 17 \
  -classpath "$STD:$JUNIT:$Z" -d "$OUT" core/common/src
java -cp "$OUT:$STD:$JUNIT:$Z" org.junit.runner.JUnitCore app.nova.core.common.CommonTest app.nova.core.common.FileOpsTest app.nova.core.common.ArchiveTest app.nova.core.common.SecurityTest app.nova.core.common.ThemeCodeTest app.nova.core.common.ResponsiveTest app.nova.core.common.TagTest app.nova.core.common.EditTest app.nova.core.common.CutoutTest app.nova.core.common.FlacTest app.nova.core.common.ArchivesTest app.nova.core.common.ExtraFormatsTest app.nova.core.common.Mp4TagsTest app.nova.core.common.SortOpenedTest
