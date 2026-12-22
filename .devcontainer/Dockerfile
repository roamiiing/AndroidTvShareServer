FROM debian:trixie-slim

# Java работает на родной архитектуре. Утилиты Google для Linux собраны под x86-64.
RUN dpkg --add-architecture amd64 && apt-get update \
    && apt-get install -y --no-install-recommends \
        ca-certificates curl git make openjdk-21-jdk-headless socat unzip \
        libc6:amd64 libstdc++6:amd64 zlib1g:amd64 \
    && rm -rf /var/lib/apt/lists/*

ENV ANDROID_HOME=/opt/android-sdk
ENV PATH=${ANDROID_HOME}/cmdline-tools/latest/bin:${ANDROID_HOME}/platform-tools:${PATH}
RUN mkdir -p "$ANDROID_HOME/cmdline-tools" \
    && curl -fsSL --retry 3 https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip -o /tmp/tools.zip \
    && unzip -q /tmp/tools.zip -d /tmp \
    && mv /tmp/cmdline-tools "$ANDROID_HOME/cmdline-tools/latest" \
    && rm /tmp/tools.zip
RUN yes | sdkmanager "platform-tools" "platforms;android-36" "build-tools;35.0.0" \
    && test -f "$ANDROID_HOME/platforms/android-36/android.jar" \
    && test -x "$ANDROID_HOME/build-tools/35.0.0/aapt2" && adb version

# Gradle ищет сервер ADB на localhost. В OrbStack он работает на Mac.
CMD ["socat", "TCP-LISTEN:5037,bind=127.0.0.1,reuseaddr,fork", "TCP:host.docker.internal:5037"]
