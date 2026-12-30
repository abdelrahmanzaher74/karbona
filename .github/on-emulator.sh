#!/bin/bash
# Starts a real office next to the emulator, then runs the tests that need a phone.
set -e
java -jar office/build/libs/karbona-office.jar --demo --port 8080 --data office-data < /dev/null > office.log 2>&1 &
trap "kill $!" EXIT # a program left behind would keep the job open
timeout 30 bash -c 'until grep -q "Saved in" office.log; do sleep 0.5; done'
export OFFICE_PASSWORD=$(sed -n 's/.*Office password: *\([A-Z0-9-]*\).*/\1/p' office.log)
code=$(sed -n 's/.*Code for the phone: *\([A-Z0-9-]*\).*/\1/p' office.log)

./gradlew :app:connectedDebugAndroidTest "-Pandroid.testInstrumentationRunnerArguments.officeCode=$code"
python3 .github/office.py report
python3 .github/try-release.py "$(python3 .github/office.py code)"
