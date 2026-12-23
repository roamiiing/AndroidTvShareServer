package ru.roamiiing.atsserver;

/** One physical key at a time. Input and timer calls are serialized here. */
final class KeySession {
    static final int TAP = 1, DOWN = 2, KEEP = 3, UP = 4, CANCEL = 5;
    static final int LEASE_MS = 850;

    interface Output {
        void emit(int code, long start, long now, boolean up, int repeat, boolean cancelled) throws Exception;
    }

    private final Output output;
    private final int delay, interval;
    private int key, repeat;
    private long id, start, next, renewed;

    KeySession(Output output, int delay, int interval) {
        this.output = output;
        this.delay = delay;
        this.interval = interval;
    }

    synchronized void accept(int action, int code, long press, long now) throws Exception {
        notifyAll();
        if (key != 0 && now - renewed >= LEASE_MS) release(now, true);
        if (action == TAP || action == DOWN) {
            if (action == DOWN && key == code && press == id) return;
            release(now, true);
            key = code;
            id = press;
            repeat = 0;
            start = renewed = now;
            next = now + delay;
            output.emit(key, start, now, false, 0, false);
            if (action == TAP) release(now, false);
        } else if (key == code && id == press) {
            if (action == KEEP) renewed = now;
            if (action == UP || action == CANCEL) release(now, action == CANCEL);
        }
    }

    // Sleep indefinitely when idle and only wake for a repeat, release or lease expiry.
    synchronized void awaitTimer() throws InterruptedException {
        while (key == 0) wait();
        long now = android.os.SystemClock.uptimeMillis();
        long deadline = renewed + LEASE_MS;
        if (renewed > start && now - renewed < 450) deadline = Math.min(deadline, next);
        if (deadline > now) wait(deadline - now);
    }

    synchronized void tick(long now) throws Exception {
        if (key == 0) return;
        if (now - renewed >= LEASE_MS) {
            release(now, true);
        } else if (now >= next && renewed > start && now - renewed < 450) {
            // A lost initial UP must not turn a single press into a long press.
            output.emit(key, start, now, false, ++repeat, false);
            next = now + interval;
        }
    }

    synchronized void release(long now, boolean cancelled) throws Exception {
        if (key == 0) return;
        int previous = key;
        key = 0;
        output.emit(previous, start, now, true, 0, cancelled);
    }
}
