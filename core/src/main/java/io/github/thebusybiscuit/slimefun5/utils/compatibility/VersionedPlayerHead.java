package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import com.cryptomorin.xseries.XMaterial;
import org.bukkit.Material;
import org.bukkit.SkullType;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Skull;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.profile.PlayerProfile;
import org.bukkit.profile.PlayerTextures;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import io.github.thebusybiscuit.slimefun5.api.MinecraftVersion;
import io.github.thebusybiscuit.slimefun5.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun5.utils.compatibility.MaterialCompat;

/**
 * Java-8 universal port: applies head textures across versions. The player-profile API (1.18+) is
 * reached reflectively via {@link ProfileCompat} (so legacy servers simply skip the texture path), and
 * the HTTP lookups use Java 8's {@link HttpURLConnection} instead of the 11+ {@code java.net.http} client.
 */
public final class VersionedPlayerHead {

    private static final String PROFILE_NAME = "CS-CoreLib";

    private static final byte LEGACY_FLOOR_SKULL_DATA = 1;

    private VersionedPlayerHead() {}

    public static @Nonnull ItemStack getItemStack(@Nonnull String base64) {
        // XMaterial#parseItem carries the legacy data value (SKULL_ITEM:3 = player head) on 1.8-1.12,
        // unlike parseMaterial() which drops it and would yield a skeleton skull (data 0).
        ItemStack item = XMaterial.PLAYER_HEAD.parseItem();

        if (item == null) {
            item = MaterialCompat.stack(XMaterial.PLAYER_HEAD);
        }

        SkullMeta meta = (SkullMeta) item.getItemMeta();

        applyTextureToMeta(meta, base64);

        item.setItemMeta(meta);
        return item;
    }

    public static void applyTextureToMeta(@Nonnull SkullMeta meta, @Nonnull String base64) {
        UUID uuid = UUID.nameUUIDFromBytes(base64.getBytes(StandardCharsets.UTF_8));
        PlayerProfile profile = ProfileCompat.createProfile(uuid, PROFILE_NAME);

        if (profile != null) {
            // Modern path (1.18+): the Bukkit PlayerProfile / PlayerTextures API.
            URL skinUrl = extractSkinUrl(base64);

            if (skinUrl != null) {
                PlayerTextures textures = profile.getTextures();
                textures.setSkin(skinUrl);
                profile.setTextures(textures);
                ProfileCompat.setOwnerProfile(meta, profile);
            }
        } else {
            // Legacy path (1.8-1.17): set the GameProfile "textures" property directly on the meta.
            applyLegacyTexture(meta, uuid, base64);
        }
    }

    /**
     * Applies a head texture on servers without the {@code PlayerProfile} API (pre-1.18) by reflectively
     * setting a {@code com.mojang.authlib.GameProfile} (with a {@code textures} property) on the
     * {@code CraftMetaSkull#profile} field. No-op if the server's internals don't match.
     *
     * @param meta
     *            The {@link SkullMeta} to modify
     * @param uuid
     *            A stable UUID derived from the texture
     * @param base64
     *            The base64-encoded textures value
     */
    private static void applyLegacyTexture(@Nonnull SkullMeta meta, @Nonnull UUID uuid, @Nonnull String base64) {
        try {
            Class<?> gameProfileClass = Class.forName("com.mojang.authlib.GameProfile");
            Class<?> propertyClass = Class.forName("com.mojang.authlib.properties.Property");

            Object gameProfile = gameProfileClass.getConstructor(UUID.class, String.class).newInstance(uuid, PROFILE_NAME);
            Object properties = gameProfileClass.getMethod("getProperties").invoke(gameProfile);
            Object property = propertyClass.getConstructor(String.class, String.class).newInstance("textures", base64);

            // PropertyMap extends Guava's ForwardingMultimap -> put(key, value)
            properties.getClass().getMethod("put", Object.class, Object.class).invoke(properties, "textures", property);

            setLegacyProfile(meta, gameProfileClass, gameProfile);
        } catch (Throwable e) {
            // Server internals differ - leave the head without a custom texture rather than crashing.
        }
    }

    /**
     * @implNote Where {@code CraftMetaSkull} also keeps a {@code serializedProfile} (1.15 to 1.17), only its own
     *           {@code setProfile} fills both; setting the field alone leaves that null, and two such heads then throw
     *           in {@code CraftMetaSkull#equalsCommon}, which disabled DynaTech's Vex Gem on 1.17.1.
     */
    private static void setLegacyProfile(@Nonnull SkullMeta meta, @Nonnull Class<?> gameProfileClass, @Nonnull Object gameProfile) throws ReflectiveOperationException {
        try {
            java.lang.reflect.Method setProfile = meta.getClass().getDeclaredMethod("setProfile", gameProfileClass);
            setProfile.setAccessible(true);
            setProfile.invoke(meta, gameProfile);
        } catch (NoSuchMethodException olderServer) {
            java.lang.reflect.Field profileField = meta.getClass().getDeclaredField("profile");
            profileField.setAccessible(true);
            profileField.set(meta, gameProfile);
        }
    }

    /**
     * Whether {@code block} is a head standing on the floor.
     *
     * @implNote Below 1.13 a floor head and a wall head are both {@code SKULL}, told apart by the data value.
     */
    public static boolean isFloorHead(@Nonnull Block block) {
        if (!hasLegacyHeads()) {
            return block.getType() == XMaterial.PLAYER_HEAD.parseMaterial();
        }

        return MaterialCompat.isPlacedHead(block.getType()) && BlockDataCompat.legacyFacing(block.getData()) == BlockFace.UP;
    }

    /**
     * Places a player head standing on the floor at {@code block}, turned to {@code rotation}.
     *
     * @param rotation
     *            The rotation in the sense of 1.13's {@code Rotatable#setRotation}
     *
     * @implNote Below 1.13 {@code XMaterial.PLAYER_HEAD} is the item {@code SKULL_ITEM}, which is no block; the
     *           placed head is {@code SKULL}, and {@link #rotateFloorHead(Block, BlockFace)} stands it on the floor.
     */
    public static void placeFloorHead(@Nonnull Block block, @Nonnull BlockFace rotation) {
        if (hasLegacyHeads()) {
            block.setType(Material.getMaterial("SKULL"));
        }

        rotateFloorHead(block, rotation);
    }

    /**
     * Turns the player head at {@code block} to {@code rotation}, standing it on the floor if it hangs on a wall, as
     * 1.13's block data does, and keeping its texture.
     *
     * @param rotation
     *            The rotation in the sense of 1.13's {@code Rotatable#setRotation}
     *
     * @implNote Below 1.13 a skull's data value says floor (1) or wall (2 to 5), and the tile entity's rotation only
     *           shows on the floor; setting the data value through the state keeps the tile entity.
     */
    public static void rotateFloorHead(@Nonnull Block block, @Nonnull BlockFace rotation) {
        if (!hasLegacyHeads()) {
            Object data = BlockDataCompat.createBlockData(XMaterial.PLAYER_HEAD.parseMaterial(), headData -> BlockDataCompat.set(headData, "setRotation", rotation));
            BlockDataCompat.setBlockData(block, data);
            return;
        }

        BlockState state = block.getState();

        if (state instanceof Skull) {
            Skull skull = (Skull) state;
            skull.setSkullType(SkullType.PLAYER);
            skull.setRotation(legacySkullRotation(rotation));
            skull.setRawData(LEGACY_FLOOR_SKULL_DATA);
            skull.update(true, false);
        }
    }

    private static boolean hasLegacyHeads() {
        return Slimefun.instance() != null && Slimefun.getMinecraftVersion().isBefore(MinecraftVersion.MINECRAFT_1_13);
    }

    /**
     * @implNote Both versions store the same rotation 0 to 15 in the skull's tile entity and place it by the same
     *           yaw formula, but 1.8.8's {@code CraftSkull} reads rotation 0 as NORTH where 1.13's
     *           {@code CraftRotatable} reads it as SOUTH, so the same rotation is the opposite face below 1.13.
     */
    @Nonnull
    static BlockFace legacySkullRotation(@Nonnull BlockFace rotation) {
        return rotation.getOppositeFace();
    }

    public static void setSkin(@Nonnull Block block, @Nonnull String base64, boolean sendBlockUpdate) {
        if (!MaterialCompat.isPlacedHead(block.getType())) {
            return;
        }

        UUID uuid = UUID.nameUUIDFromBytes(base64.getBytes(StandardCharsets.UTF_8));
        URL skinUrl = extractSkinUrl(base64);

        if (skinUrl != null) {
            PlayerProfile profile = ProfileCompat.createProfile(uuid, PROFILE_NAME);

            if (profile != null) {
                Skull skull = (Skull) block.getState();
                PlayerTextures textures = profile.getTextures();
                textures.setSkin(skinUrl);
                profile.setTextures(textures);
                ProfileCompat.setOwnerProfile(skull, profile);
                skull.update(sendBlockUpdate, false);
            }
        }
    }

    public static void setSkinFromHash(@Nonnull Block block, @Nonnull UUID uuid, @Nonnull String hashCode, boolean sendBlockUpdate) {
        if (!MaterialCompat.isPlacedHead(block.getType())) {
            return;
        }

        URL skinUrl = getTextureUrl(hashCode);

        if (skinUrl != null) {
            PlayerProfile profile = ProfileCompat.createProfile(uuid, PROFILE_NAME);

            if (profile != null) {
                Skull skull = (Skull) block.getState();
                PlayerTextures textures = profile.getTextures();
                textures.setSkin(skinUrl);
                profile.setTextures(textures);
                ProfileCompat.setOwnerProfile(skull, profile);
                skull.update(sendBlockUpdate, false);
            }
        }
    }

    public static @Nonnull String hashToBase64(@Nonnull String hashCode) {
        String value = "{\"textures\":{\"SKIN\":{\"url\":\"https://textures.minecraft.net/texture/" + hashCode + "\"}}}";
        return Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    public static @Nonnull CompletableFuture<String> fetchSkinTexture(@Nonnull UUID playerUuid) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String targetUrl = "https://sessionserver.mojang.com/session/minecraft/profile/"
                        + playerUuid.toString().replace("-", "") + "?unsigned=false";

                String body = httpGet(targetUrl, null);
                JsonObject obj = new JsonParser().parse(body).getAsJsonObject();

                if (obj.has("error")) {
                    throw new RuntimeException(obj.get("error").getAsString());
                }

                for (JsonElement el : obj.get("properties").getAsJsonArray()) {
                    if (el.isJsonObject() && el.getAsJsonObject().get("name").getAsString().equals("textures")) {
                        return el.getAsJsonObject().get("value").getAsString();
                    }
                }

                return null;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    public static @Nonnull CompletableFuture<UUID> lookupUUID(@Nonnull String username) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String targetUrl = "https://playerdb.co/api/player/minecraft/" + username;

                String body = httpGet(targetUrl, "Mozilla/5.0 Dough (+https://github.com/baked-libs/dough)");
                JsonObject jsonObject = new JsonParser().parse(body).getAsJsonObject();

                if (jsonObject.get("success").getAsBoolean()) {
                    JsonObject data = jsonObject.getAsJsonObject("data");
                    JsonObject player = data.getAsJsonObject("player");
                    return UUID.fromString(player.get("id").getAsString());
                }

                return null;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    /**
     * Java-8 HTTP GET via {@link HttpURLConnection} (the universal jar cannot use the 11+ HTTP client).
     * Reads the response body from the input stream, falling back to the error stream on a non-2xx
     * status so error JSON (e.g. Mojang's {@code {"error":...}}) is still returned to the caller.
     */
    @Nonnull
    private static String httpGet(@Nonnull String targetUrl, @Nullable String userAgent) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(targetUrl).openConnection();

        try {
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(30000);
            connection.setReadTimeout(30000);

            if (userAgent != null) {
                connection.setRequestProperty("user-agent", userAgent);
            }

            InputStream stream;
            try {
                stream = connection.getInputStream();
            } catch (IOException e) {
                stream = connection.getErrorStream();

                if (stream == null) {
                    throw e;
                }
            }

            try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int read;

                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }

                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    @Nullable
    private static URL getTextureUrl(@Nonnull String hashCode) {
        try {
            return URI.create("https://textures.minecraft.net/texture/" + hashCode).toURL();
        } catch (MalformedURLException e) {
            return null;
        }
    }

    @Nullable
    private static URL extractSkinUrl(@Nonnull String base64) {
        try {
            String decoded = new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
            JsonObject json = new JsonParser().parse(decoded).getAsJsonObject();
            String url = json.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
            return URI.create(url).toURL();
        } catch (Exception e) {
            return null;
        }
    }
}
