package io.github.thebusybiscuit.slimefun5.utils.compatibility;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import com.cryptomorin.xseries.XMaterial;

import io.github.thebusybiscuit.slimefun5.utils.compatibility.packet.PacketReflect;

/**
 * Java-8 universal port: cross-version {@link Material} helpers for APIs added after 1.8.8.
 *
 * @author Slimefun (Java-8 port)
 */
public final class MaterialCompat {

    /**
     * Legacy-safe placeholder material. Materials introduced after the running server's version
     * resolve to {@code null} via {@link XMaterial#parseMaterial()}; substituting this keeps recipe
     * ingredients and items constructible on legacy instead of crashing in {@code new ItemStack(null)}.
     * {@code PAPER} exists on every supported Minecraft version.
     */
    private static final Material FALLBACK = Material.PAPER;

    /**
     * Sensible legacy substitutes for materials that don't exist on older servers, so an icon resolves
     * to something recognisable (e.g. NETHERITE_BLOCK -> DIAMOND_BLOCK on 1.8) instead of the placeholder.
     */
    private static final java.util.Map<XMaterial, XMaterial> LEGACY_SUBSTITUTES = buildLegacySubstitutes();

    private static java.util.Map<XMaterial, XMaterial> buildLegacySubstitutes() {
        java.util.Map<XMaterial, XMaterial> m = new java.util.EnumMap<>(XMaterial.class);
        m.put(XMaterial.NETHERITE_BLOCK, XMaterial.DIAMOND_BLOCK);
        m.put(XMaterial.NETHERITE_INGOT, XMaterial.DIAMOND);
        m.put(XMaterial.NETHERITE_SCRAP, XMaterial.IRON_NUGGET);
        m.put(XMaterial.ANCIENT_DEBRIS, XMaterial.NETHERRACK);
        m.put(XMaterial.BEEHIVE, XMaterial.DISPENSER);
        m.put(XMaterial.BEE_NEST, XMaterial.DISPENSER);
        m.put(XMaterial.HONEY_BLOCK, XMaterial.SLIME_BLOCK);
        m.put(XMaterial.BARREL, XMaterial.CHEST);
        m.put(XMaterial.BLAST_FURNACE, XMaterial.FURNACE);
        m.put(XMaterial.SMOKER, XMaterial.FURNACE);
        m.put(XMaterial.CAMPFIRE, XMaterial.NETHERRACK);
        m.put(XMaterial.SMITHING_TABLE, XMaterial.CRAFTING_TABLE);
        m.put(XMaterial.CARTOGRAPHY_TABLE, XMaterial.CRAFTING_TABLE);
        m.put(XMaterial.FLETCHING_TABLE, XMaterial.CRAFTING_TABLE);
        m.put(XMaterial.LOOM, XMaterial.CRAFTING_TABLE);
        m.put(XMaterial.STONECUTTER, XMaterial.CRAFTING_TABLE);
        m.put(XMaterial.GRINDSTONE, XMaterial.ANVIL);
        m.put(XMaterial.LANTERN, XMaterial.GLOWSTONE);
        m.put(XMaterial.COMPOSTER, XMaterial.CHEST);
        m.put(XMaterial.MAGMA_BLOCK, XMaterial.NETHERRACK);
        m.put(XMaterial.LODESTONE, XMaterial.IRON_BLOCK);
        m.put(XMaterial.BLACKSTONE, XMaterial.COBBLESTONE);
        m.put(XMaterial.OBSERVER, XMaterial.PISTON);
        return m;
    }

    /**
     * A sensible substitute {@link Material} that exists on the running server for an {@link XMaterial}
     * that doesn't (e.g. {@code NETHERITE_BLOCK} -> {@code DIAMOND_BLOCK} on 1.8), or {@code null} if there
     * is no mapping. Used as a smarter fallback than a generic placeholder for guide/category icons.
     */
    @Nullable
    public static Material substitute(@Nonnull XMaterial xMaterial) {
        XMaterial sub = LEGACY_SUBSTITUTES.get(xMaterial);
        return sub != null ? sub.parseMaterial() : null;
    }

    private MaterialCompat() {}

    /**
     * The given materials this version has, as a mutable set: a {@code null} from {@link XMaterial#parseMaterial()}
     * is left out.
     */
    @Nonnull
    public static Set<Material> present(@Nullable Material... materials) {
        Set<Material> present = new HashSet<>();
        for (Material material : materials) {
            if (material != null) {
                present.add(material);
            }
        }
        return present;
    }

    /**
     * Builds an {@link ItemStack} from an {@link XMaterial}, substituting {@link #FALLBACK} when the
     * material does not exist on the running (legacy) server. Replaces the unsafe
     * {@code new ItemStack(xMaterial.parseMaterial())} idiom, which throws {@link NullPointerException}
     * on legacy servers where {@link XMaterial#parseMaterial()} returns {@code null}.
     *
     * @param xMaterial
     *            The {@link XMaterial} to resolve
     *
     * @return A non-null {@link ItemStack}, a {@link #isStandIn(ItemStack) stand-in} when the version lacks it
     */
    @Nonnull
    public static ItemStack stack(@Nonnull XMaterial xMaterial) {
        return stack(xMaterial, 1);
    }

    /**
     * Amount-aware variant of {@link #stack(XMaterial)}.
     *
     * @param xMaterial
     *            The {@link XMaterial} to resolve
     * @param amount
     *            The stack size
     *
     * @return A non-null {@link ItemStack} of the given amount
     *
     * @implNote {@link XMaterial#parseItem()} carries the legacy data value on 1.8 to 1.12 (SKULL_ITEM:3 is a player
     *           head, wool and dye colours), which {@link XMaterial#parseMaterial()} drops.
     */
    @Nonnull
    public static ItemStack stack(@Nonnull XMaterial xMaterial, int amount) {
        ItemStack item = xMaterial.parseItem();
        if (item != null) {
            item.setAmount(amount);
            return item;
        }
        return standIn(xMaterial, amount);
    }

    @Nonnull
    static ItemStack standIn(@Nonnull XMaterial xMaterial, int amount) {
        Material material = substitute(xMaterial);
        return new StandInItemStack(material != null ? material : FALLBACK, amount);
    }

    /**
     * Whether {@code item} was built by {@link #stack(XMaterial)} for an {@link XMaterial} the running version
     * lacks, so it only shows a substitute or {@link #FALLBACK} and is no item of this version.
     */
    public static boolean isStandIn(@Nullable ItemStack item) {
        return item instanceof StandInItemStack;
    }

    /**
     * Version-safe replacement for {@code Material#isAir()} (added in 1.13). Resolved by name so it
     * works on every version: {@code AIR} on all, plus {@code CAVE_AIR}/{@code VOID_AIR} on 1.13+.
     */
    public static boolean isAir(@Nullable Material material) {
        if (material == null) {
            return true;
        }

        switch (material.name()) {
            case "AIR":
            case "CAVE_AIR":
            case "VOID_AIR":
                return true;
            default:
                return false;
        }
    }

    /**
     * Reflective {@code Material#isInteractable()} (added in 1.13). Returns {@code false} on older
     * servers, where the distinction is unavailable.
     */
    public static boolean isInteractable(@Nullable Material material) {
        return Boolean.TRUE.equals(ReflectionCompat.invoke(material, "isInteractable"));
    }

    /**
     * Whether {@code material} exists as an item: {@code Material#isItem()} from 1.13; before that, whether the
     * server can make an item of it at all, because 1.8 to 1.12 have block-only materials ({@code CAULDRON},
     * {@code BURNING_FURNACE}, the double slabs) that reach a client as an empty slot.
     */
    public static boolean isItem(@Nullable Material material) {
        Object result = ReflectionCompat.invoke(material, "isItem");
        if (result instanceof Boolean) {
            return (Boolean) result;
        }
        if (material == null || PacketReflect.asNmsParamType() == null) {
            return material != null;
        }
        return PacketReflect.asNms(new ItemStack(material)) != null;
    }

    /**
     * The material {@code material} is held as on this version: itself when it is an item, else the item XMaterial
     * knows for the same thing (1.8's {@code WOOD_DOOR} for the {@code WOODEN_DOOR} block, {@code CARROT_ITEM} for
     * the {@code CARROT} crop), or {@code null} when the version has no item for it.
     */
    @Nullable
    public static Material itemForm(@Nonnull Material material) {
        if (isItem(material)) {
            return material;
        }

        String name = itemFormName(material.name(), MaterialCompat::isItemName);
        return name == null ? null : Material.getMaterial(name);
    }

    private static boolean isItemName(@Nonnull String name) {
        Material material = Material.getMaterial(name);
        return material != null && isItem(material);
    }

    /**
     * @implNote Takes names rather than materials so a test can answer {@code isItemName} as 1.8 would; the
     *           XMaterial named like the block goes first, so 1.8's {@code CARROT} crop finds {@code CARROT_ITEM}
     *           before the {@code CARROTS} entry that only names the crop again.
     */
    @Nullable
    static String itemFormName(@Nonnull String name, @Nonnull Predicate<String> isItemName) {
        for (XMaterial candidate : namesakes(name)) {
            if (isItemName.test(candidate.name())) {
                return candidate.name();
            }

            String[] legacy = candidate.getLegacy();
            for (int i = legacy.length - 1; i >= 0; i--) {
                if (isItemName.test(legacy[i])) {
                    return legacy[i];
                }
            }
        }

        return null;
    }

    @Nonnull
    private static List<XMaterial> namesakes(@Nonnull String name) {
        List<XMaterial> namesakes = new ArrayList<>();

        for (XMaterial candidate : XMaterial.values()) {
            if (candidate.name().equals(name)) {
                namesakes.add(0, candidate);
            } else if (Arrays.asList(candidate.getLegacy()).contains(name)) {
                namesakes.add(candidate);
            }
        }

        return namesakes;
    }

    /**
     * Reflective {@code Material#isLegacy()} (1.13+). Returns {@code false} on older servers, which have
     * no legacy-material concept.
     */
    public static boolean isLegacy(@Nullable Material material) {
        return Boolean.TRUE.equals(ReflectionCompat.invoke(material, "isLegacy"));
    }

    /**
     * Reflective {@code Material#isFuel()} (1.13+). Returns {@code false} on older servers, where the
     * distinction is unavailable.
     */
    public static boolean isFuel(@Nullable Material material) {
        return Boolean.TRUE.equals(ReflectionCompat.invoke(material, "isFuel"));
    }

    /**
     * Whether the given {@link Material} is a vanilla furnace, treating the legacy lit-furnace material
     * as equivalent. On 1.8-1.12 an actively burning/smelting furnace is a <em>separate</em> material,
     * {@code BURNING_FURNACE} (id 62), distinct from the unlit {@code FURNACE} (id 61); the 1.13
     * flattening merged them into {@code FURNACE} with a {@code lit} block state. Code that gated on
     * {@code type == Material.FURNACE} therefore silently ignored any lit furnace on legacy servers
     * (breaking the {@link io.github.thebusybiscuit.slimefun5.implementation.items.blocks.EnhancedFurnace}
     * speed/efficiency/fortune, which only act while it is burning). Blast furnaces and smokers are
     * deliberately excluded (exact name match).
     *
     * @param material
     *            The {@link Material} (may be {@code null})
     *
     * @return Whether it is a vanilla furnace (lit or unlit) across versions
     */
    public static boolean isVanillaFurnace(@Nullable Material material) {
        if (material == null) {
            return false;
        }

        switch (material.name()) {
            case "FURNACE":
            case "BURNING_FURNACE": // 1.8-1.12 lit furnace, flattened into FURNACE on 1.13+
                return true;
            default:
                return false;
        }
    }

    /**
     * Whether a block of {@code material} may be a head hanging on a wall.
     *
     * @implNote Below 1.13 every placed head is {@code SKULL}, on the floor or on a wall alike, and only its data
     *           value tells them apart, so there this holds for a floor head too.
     */
    public static boolean isWallHead(@Nullable Material material) {
        return material != null && (material == XMaterial.PLAYER_WALL_HEAD.parseMaterial() || "SKULL".equals(material.name()));
    }

    /**
     * Whether a block of {@code material} is a placed head, on the floor or on a wall.
     *
     * @implNote Below 1.13 {@code XMaterial.PLAYER_HEAD} and {@code PLAYER_WALL_HEAD} resolve to the item
     *           {@code SKULL_ITEM}, which no block ever is; a placed head there is {@code SKULL}, which every skull
     *           kind shares (skeleton and creeper included), while from 1.13 this matches player heads only.
     */
    public static boolean isPlacedHead(@Nullable Material material) {
        return material != null && (material == XMaterial.PLAYER_HEAD.parseMaterial() || isWallHead(material));
    }

    /**
     * Whether the given {@link Material} can be placed as a block, version-aware.
     * <p>
     * On 1.13+ this is just {@link Material#isBlock()}. On legacy versions (pre-1.13) some placeable
     * blocks only have an <em>item</em> form whose {@code isBlock()} returns {@code false} - most
     * importantly {@code SKULL_ITEM} (player/mob heads), which Slimefun uses for the vast majority of
     * its machine blocks, and the cauldron, brewing stand and flower pot items, whose placed forms are
     * separate block-only materials. Those are treated as placeable here so such machines can register
     * and function on 1.8-1.12 instead of being rejected.
     *
     * @param material
     *            The {@link Material} (may be {@code null})
     *
     * @return Whether it can be placed as a block
     */
    public static boolean isPlaceableBlock(@Nullable Material material) {
        if (material == null) {
            return false;
        }

        if (material.isBlock()) {
            return true;
        }

        // Legacy item-form materials that are nonetheless placeable as blocks.
        switch (material.name()) {
            case "SKULL_ITEM": // player/mob heads (the placed form is SKULL)
            case "CAULDRON_ITEM":
            case "BREWING_STAND_ITEM":
            case "FLOWER_POT_ITEM":
                return true;
            default:
                return false;
        }
    }
}
