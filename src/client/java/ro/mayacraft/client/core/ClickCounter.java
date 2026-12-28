package ro.mayacraft.client.core;

import java.util.ArrayDeque;

/** Numara apasarile din ultima secunda. */
public final class ClickCounter {
    private final ArrayDeque<Long> clicks = new ArrayDeque<>();

    public void click(long nowMs) {
        clicks.addLast(nowMs);
    }

    public int count(long nowMs) {
        while (!clicks.isEmpty() && nowMs - clicks.peekFirst() >= 1000) clicks.removeFirst();
        return clicks.size();
    }
}
