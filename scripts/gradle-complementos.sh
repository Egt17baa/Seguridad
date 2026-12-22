#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (C) 2026 Egt17baa. Additional terms (GNU GPL v3, section 7): see NOTICE.
# 3.0, part P: gets the plugins of the build before the real Gradle calls. `help` only configures: no test and no compilation of
# the app runs here, so none is ever tried again. It is tried 3 times, and only when Gradle says that a download failed. The
# checksums (gradle/verification-metadata.xml) are checked as always, and a mismatch is never tried again.
# ESPERA: the seconds before the second try, twice that before the third (the tests use 0).
set -euo pipefail
cd "$(dirname "$0")/.."
wait="${ESPERA:-20}"
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
for try in 1 2 3; do
  if ./gradlew help --no-daemon 2>&1 | tee "$log"; then exit 0; fi
  if grep -q 'Dependency verification failed' "$log"; then exit 1; fi
  if ! grep -qE "^Plugin \[id: .*\] was not found in any of the following sources:|Could not (GET|HEAD) 'https://" "$log"; then exit 1; fi
  if [ "$try" = 3 ]; then break; fi
  echo "A download failed (try $try of 3)."
  sleep "$((wait * try))"
done
echo "The plugins could not be downloaded in 3 tries." >&2
exit 1
