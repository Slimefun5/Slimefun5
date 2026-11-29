package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.lang.reflect.Field;

import javax.annotation.Nonnull;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;

/**
 * Makes the loaded {@link Slimefun} report another version, so logic gated on it runs on the mock server, which is
 * always the newest version.
 */
public final class SimulatedVersion {

    private SimulatedVersion() {}

    public static void set(@Nonnull MinecraftVersion version) throws ReflectiveOperationException {
        Field field = Slimefun.class.getDeclaredField("minecraftVersion");
        field.setAccessible(true);
        field.set(Slimefun.instance(), version);
    }
}
