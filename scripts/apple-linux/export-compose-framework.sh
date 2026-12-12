#!/usr/bin/env bash
# Archive the Gradle-linked Debug iosSimulatorArm64 ComposeApp.framework (with Headers and Modules)
# that the xtool app build produced, for the XCUITest Swift Build.
# Usage: export-compose-framework.sh OUT_TAR
set -euo pipefail
out_tar=$1
fw=""
while read -r dir; do
  if [[ -d "$dir/Headers" && -d "$dir/Modules" && "$dir" == *imulator* && "$dir" == *ebug* ]]; then fw=$dir; break; fi
done < <(find composeApp/build -type d -name ComposeApp.framework -prune -print | sort)
if [[ -z "$fw" ]]; then
  echo '::error::No Gradle-linked Debug simulator ComposeApp.framework with Headers and Modules was found'
  exit 1
fi
echo "framework=$fw"
mkdir -p "$(dirname "$out_tar")"
tar -C "$(dirname "$fw")" -cf "$out_tar" ComposeApp.framework
