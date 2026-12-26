set shell := ["bash", "-euo", "pipefail", "-c"]

export JAVA_HOME := env("JAVA_HOME", "/home/linuxbrew/.linuxbrew/opt/openjdk@21")
export ANDROID_HOME := env("ANDROID_HOME", home_directory() / "Android/Sdk")
export PATH := JAVA_HOME / "bin" + ":" + ANDROID_HOME / "platform-tools" + ":" + home_directory() / ".local/bin" + ":" + env("PATH")

app := "com.dugoutrelief.wear"
image := "system-images;android-36;android-wear-signed;x86_64"

# List the recipes
default:
    @just --list

# Install the tools this repo needs: Java 21 and the Android CLI
pre-install:
    brew install openjdk@21
    curl -fsSL "https://dl.google.com/android/cli/latest/{{ if os() == "macos" { "darwin" } else { "linux" } }}_{{ if arch() == "aarch64" { "arm64" } else { "x86_64" } }}/install.sh" | bash

# Install the Android SDK packages, with the emulator (several GB)
install: install-sdk
    android --no-metrics --sdk="$ANDROID_HOME" sdk install platform-tools emulator cmdline-tools/latest {{ replace(image, ";", "/") }}

# Only what a build needs, as CI does
install-sdk:
    android --no-metrics --sdk="$ANDROID_HOME" sdk install platforms/android-37.2 build-tools/37.0.0

# Rules and link tests: seconds, no Android
test:
    ./gradlew :core:test

# The link against the relay's own code: Dugout Relief running locally
test-relay url="http://localhost:8000":
    RELAY="{{ url }}/api/v1/watch/" ./gradlew :core:test --rerun --tests '*RealRelayTest'

# The screen: every touch, on the JVM
test-app:
    ./gradlew :app:testDebugUnitTest

# Formatting and Android lint
lint:
    ./gradlew ktlintCheck :app:lintDebug

# Fix formatting
fix:
    ./gradlew ktlintFormat

# Every preview as a PNG in build/shots: no emulator
shots:
    ./gradlew -q :app:compileDebugKotlin
    rm -rf build/shots
    android --no-metrics preview render app --output=build/shots \
        $(android --no-metrics preview list app --format=json | grep -oP '"methodFqn": "\K[^"]+' | sort -u | sed 's/^/--fqn=/')

# The debug app
build:
    ./gradlew :app:assembleDebug

# Everything CI runs
check:
    ./gradlew ktlintCheck :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
    just shots

# The app for Google Play: unsigned, unless UPLOAD_KEYSTORE and UPLOAD_KEYSTORE_PASSWORD are set
bundle:
    ./gradlew :app:bundleRelease

# Start an emulator, headless: small (192dp) or large (227dp)
emu size="small":
    #!/usr/bin/env bash
    set -euo pipefail
    if ! test -w /dev/kvm; then echo "No access to /dev/kvm: see README, Build it" >&2; exit 1; fi
    name=wear_{{ size }}
    if ! "$ANDROID_HOME/emulator/emulator" -list-avds | grep -qx "$name"; then
        echo no | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd -n "$name" -d wearos_{{ size }}_round -k "{{ image }}"
    fi
    serial=$(just _serial {{ size }})
    if ! adb devices | grep -q "^$serial"; then
        mkdir -p build
        nohup "$ANDROID_HOME/emulator/emulator" -avd "$name" -port "${serial#emulator-}" \
            -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect >"build/$name.log" 2>&1 &
    fi
    adb -s "$serial" wait-for-device
    timeout 180 bash -c "until [ \"\$(adb -s $serial shell getprop sys.boot_completed | tr -d '\r')\" = 1 ]; do sleep 2; done"
    echo "$serial is up"

# Build, install and open the app on that emulator. With a local Dugout Relief: just dev small http://10.0.2.2:8000
dev size="small" relay="": (emu size)
    ./gradlew :app:assembleDebug {{ if relay == "" { "" } else { "-Prelay=" + relay } }}
    adb -s "$(just _serial {{ size }})" install -r app/build/outputs/apk/debug/app-debug.apk
    adb -s "$(just _serial {{ size }})" shell am start -W -n {{ app }}/.MainActivity

alias run := dev

# Follow the app's log on that emulator
logs size="small":
    adb -s "$(just _serial {{ size }})" logcat --pid="$(adb -s "$(just _serial {{ size }})" shell pidof {{ app }})"

# Save that emulator's screen as build/<size>.png
screen size="small":
    android --no-metrics screen capture --device="$(just _serial {{ size }})" --output=build/{{ size }}.png

# Stop that emulator
stop size="small":
    adb -s "$(just _serial {{ size }})" emu kill

_serial size:
    @echo emulator-{{ if size == "small" { "5570" } else if size == "large" { "5572" } else { error("small or large") } }}
