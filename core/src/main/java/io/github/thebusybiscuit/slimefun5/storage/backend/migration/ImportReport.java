package io.github.thebusybiscuit.slimefun5.storage.backend.migration;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nonnull;

/** What of a player's flat files did not get into the database. */
public final class ImportReport {

    private final List<Integer> takenBackpacks = new ArrayList<>();
    private final List<String> refused = new ArrayList<>();

    /** The numbers of the backpacks the database already has one of, with other contents. */
    @Nonnull
    public List<Integer> getTakenBackpacks() {
        return takenBackpacks;
    }

    /** The entries whose values the database does not accept, each with its reason. */
    @Nonnull
    public List<String> getRefused() {
        return refused;
    }
}
