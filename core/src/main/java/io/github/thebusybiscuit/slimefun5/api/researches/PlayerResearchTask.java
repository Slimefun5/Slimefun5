package io.github.thebusybiscuit.slimefun5.api.researches;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.apache.commons.lang.Validate;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import io.github.thebusybiscuit.slimefun5.api.events.ResearchUnlockEvent;
import io.github.thebusybiscuit.slimefun5.api.player.PlayerProfile;
import io.github.thebusybiscuit.slimefun5.core.guide.options.SlimefunGuideSettings;
import io.github.thebusybiscuit.slimefun5.core.services.sounds.SoundEffect;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.FireworkUtils;

/**
 * A {@link PlayerResearchTask} is run when a {@link Player} unlocks a {@link Research}.
 * 
 * @author TheBusyBiscuit
 * 
 * @see Research
 * @see ResearchUnlockEvent
 * @see PlayerProfile
 *
 */
public class PlayerResearchTask implements Consumer<PlayerProfile> {

    private static final int[] RESEARCH_PROGRESS = { 23, 44, 57, 92 };
    private static final String PLACEHOLDER = "%research%";

    private final Research research;
    private final boolean isInstant;
    private final boolean isPaid;
    private final Consumer<Player> callback;

    /**
     * This constructs a new {@link PlayerResearchTask}.
     * 
     * @param research
     *            The {@link Research} to unlock
     * @param isInstant
     *            Whether to unlock this {@link Research} instantaneously
     * @param isPaid
     *            Whether the {@link Player} pays for this {@link Research}
     * @param callback
     *            The callback to run when the task has completed
     */
    PlayerResearchTask(@Nonnull Research research, boolean isInstant, boolean isPaid, @Nullable Consumer<Player> callback) {
        Validate.notNull(research, "The Research must not be null");

        this.research = research;
        this.isInstant = isInstant;
        this.isPaid = isPaid;
        this.callback = callback;
    }

    @Override
    public void accept(PlayerProfile profile) {
        Player p = profile.getPlayer();

        if (p == null || profile.hasUnlocked(research) || !reserve(p)) {
            return;
        }

        if (!releaseUnless(p, () -> isAccepted(p))) {
            return;
        }

        if (isInstant) {
            Slimefun.runSync(() -> unlockInstantly(p, profile));
        } else if (Bukkit.isPrimaryThread()) {
            startLearning(p, profile);
        } else {
            Slimefun.runSync(() -> startLearning(p, profile));
        }
    }

    private boolean isAccepted(@Nonnull Player p) {
        ResearchUnlockEvent event = new ResearchUnlockEvent(p, research);
        Bukkit.getPluginManager().callEvent(event);
        return !event.isCancelled();
    }

    /**
     * Marks the {@link Player} as researching. An instant unlock that costs nothing needs no mark, as a command
     * may give many researches at once.
     */
    private boolean reserve(@Nonnull Player p) {
        return !needsReservation() || Slimefun.getRegistry().getCurrentlyResearchingPlayers().add(p.getUniqueId());
    }

    private void release(@Nonnull Player p) {
        if (needsReservation()) {
            Slimefun.getRegistry().getCurrentlyResearchingPlayers().remove(p.getUniqueId());
        }
    }

    private boolean releaseUnless(@Nonnull Player p, @Nonnull BooleanSupplier step) {
        boolean isSuccessful = false;

        try {
            isSuccessful = step.getAsBoolean();
        } finally {
            if (!isSuccessful) {
                release(p);
            }
        }

        return isSuccessful;
    }

    private boolean needsReservation() {
        return isPaid || !isInstant;
    }

    private boolean pay(@Nonnull Player p, @Nonnull PlayerProfile profile) {
        return !isPaid || p.isOnline() && !profile.hasUnlocked(research) && ResearchPayment.charge(p, research);
    }

    private void unlockInstantly(@Nonnull Player p, @Nonnull PlayerProfile profile) {
        if (releaseUnless(p, () -> pay(p, profile))) {
            unlockResearch(p, profile);
        }
    }

    private void startLearning(@Nonnull Player p, @Nonnull PlayerProfile profile) {
        if (!releaseUnless(p, () -> pay(p, profile))) {
            return;
        }

        Slimefun.getRegistry().getPendingResearches().put(profile, research);
        Slimefun.runSync(() -> unlockResearch(p, profile), (RESEARCH_PROGRESS.length + 1) * 20L);
        Slimefun.getLocalization().sendMessage(p, "messages.research.start", true, msg -> msg.replace(PLACEHOLDER, research.getName(p)));
        sendProgress(p, 0, 5L);
        sendUpdateMessage(p);
    }

    private void sendUpdateMessage(@Nonnull Player p) {
        for (int i = 0; i < RESEARCH_PROGRESS.length; i++) {
            sendProgress(p, RESEARCH_PROGRESS[i], (i + 1) * 20L);
        }
    }

    private void sendProgress(@Nonnull Player p, int percentage, long delay) {
        Slimefun.runSync(() -> {
            SoundEffect.PLAYER_RESEARCHING_SOUND.playFor(p);
            Slimefun.getLocalization().sendMessage(p, "messages.research.progress", true, msg -> msg.replace(PLACEHOLDER, research.getName(p)).replace("%progress%", percentage + "%"));
        }, delay);
    }

    private void unlockResearch(@Nonnull Player p, @Nonnull PlayerProfile profile) {
        profile.setResearched(research, true);

        if (!isInstant) {
            Slimefun.getRegistry().getPendingResearches().remove(profile);
        }

        release(p);
        Slimefun.getLocalization().sendMessage(p, "messages.unlocked", true, msg -> msg.replace(PLACEHOLDER, research.getName(p)));
        onFinish(p);

        // Check if the Server and the Player have enabled fireworks for researches
        if (Slimefun.getRegistry().isResearchFireworkEnabled() && SlimefunGuideSettings.hasFireworksEnabled(p)) {
            FireworkUtils.launchRandom(p, 1);
        }
    }

    /**
     * This method is called when the {@link Research} successfully finished to unlock.
     * 
     * @param p
     *            The {@link Player} who has unlocked this {@link Research}
     */
    private void onFinish(@Nonnull Player p) {
        if (callback != null) {
            callback.accept(p);
        }
    }
}

