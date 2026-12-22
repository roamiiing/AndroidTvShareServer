.PHONY: up build test tv connect android-test run

# С Mac команды сборки выполняются через Dev Container CLI.
ifeq ($(shell uname -s),Darwin)
EXEC = devcontainer exec --workspace-folder .
up:
	devcontainer up --workspace-folder .
tv:
	./scripts/tv $(TV_ARGS)
else
up tv:
	@echo "Запускай make $@ на Mac" >&2; exit 1
endif

DEVICE ?= emulator-5554
ADB = $(EXEC) adb -s $(DEVICE)

build:
	$(EXEC) ./gradlew assembleDebug

test:
	$(EXEC) ./gradlew testDebugUnitTest

connect:
	$(ADB) get-state
	$(ADB) shell getprop sys.boot_completed | grep -q '^1'

android-test: connect
	$(EXEC) env ANDROID_SERIAL=$(DEVICE) ./gradlew connectedDebugAndroidTest

run: connect build
	$(ADB) install -r app/build/outputs/apk/debug/app-debug.apk
	$(ADB) shell am start -W -n ru.roamiiing.atsserver/.MainActivity
