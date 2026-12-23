package ru.roamiiing.atsserver;

import android.os.SystemClock;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Method;

/** Runs under app_process on TVs with local ADB enabled. Only the owning ADB stream can send commands. */
public final class KeyDaemon {
    private final Object manager;
    private final Method inject;

    private KeyDaemon() throws Exception {
        // Newer Android versions require a Context for InputManager. The shell
        // process has none, so use the global service when it is available.
        Class<?> type;
        try {
            type = Class.forName("android.hardware.input.InputManagerGlobal");
        } catch (ClassNotFoundException legacy) {
            type = Class.forName("android.hardware.input.InputManager");
        }
        manager = type.getMethod("getInstance").invoke(null);
        inject = type.getMethod("injectInputEvent", InputEvent.class, int.class);
    }

    static boolean allowed(int code) {
        return code == 3 || code == 4 || code == 82 || (code >= 19 && code <= 23);
    }

    private void emit(int code, long start, long now, boolean up, int repeat, boolean cancelled) throws Exception {
        int flags = cancelled ? KeyEvent.FLAG_CANCELED : repeat == 1 ? KeyEvent.FLAG_LONG_PRESS : 0;
        KeyEvent event = new KeyEvent(start, now, up ? KeyEvent.ACTION_UP : KeyEvent.ACTION_DOWN,
                code, repeat, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, flags, InputDevice.SOURCE_DPAD);
        // Same wait-for-finish mode as Android 9's input keyevent.
        if (!Boolean.TRUE.equals(inject.invoke(manager, event, 2))) throw new IOException("Key rejected");
    }

    public static void main(String[] args) throws Exception {
        KeyDaemon device = new KeyDaemon();
        DataInputStream input = new DataInputStream(System.in);
        int delay = Integer.parseInt(args[0]);
        int interval = Integer.parseInt(args[1]);
        KeySession session = new KeySession(device::emit, delay, interval);
        Thread timer = new Thread(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    session.awaitTimer();
                    session.tick(SystemClock.uptimeMillis());
                } catch (InterruptedException stopped) {
                    return;
                } catch (Exception failure) {
                    try { session.release(SystemClock.uptimeMillis(), true); } catch (Exception ignored) {}
                }
            }
        }, "ats-key-repeat");
        timer.setDaemon(true);
        timer.start();
        try {
            System.out.println("ATS_READY");
            System.out.flush();
            while (true) {
                int action = input.readUnsignedByte();
                int key = input.readUnsignedByte();
                long id = input.readLong();
                if (action < KeySession.TAP || action > KeySession.CANCEL || !allowed(key)) break;
                session.accept(action, key, id, SystemClock.uptimeMillis());
                System.out.println("ATS_OK");
                System.out.flush();
            }
        } catch (EOFException disconnected) {
            // The server exited or disconnected.
        } finally {
            timer.interrupt();
            session.release(SystemClock.uptimeMillis(), true);
        }
    }
}
