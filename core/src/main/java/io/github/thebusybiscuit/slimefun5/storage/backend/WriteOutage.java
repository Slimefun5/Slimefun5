package io.github.thebusybiscuit.slimefun5.storage.backend;

import java.util.HashSet;
import java.util.Set;
import java.util.logging.Level;

import javax.annotation.ParametersAreNonnullByDefault;

import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/** Logs once that writing fails and once that it works again, however many blocks and saves lie between. */
@ParametersAreNonnullByDefault
public final class WriteOutage {

    /** The flat files, which several classes write. */
    public static final WriteOutage FILES = new WriteOutage();

    private final Set<String> failing = new HashSet<>();

    public synchronized void failed(String target, Throwable error) {
        if (failing.isEmpty()) {
            Slimefun.logger().log(Level.SEVERE, error, () -> "Could not write to " + target + ". What is not written is kept and tried again with every save, but it is lost if the server stops before that works. This is said once, until it does.");
        }

        failing.add(target);
    }

    public synchronized void worked(String target) {
        if (failing.remove(target) && failing.isEmpty()) {
            Slimefun.logger().log(Level.INFO, "Writing to {0} works again.", target);
        }
    }
}
