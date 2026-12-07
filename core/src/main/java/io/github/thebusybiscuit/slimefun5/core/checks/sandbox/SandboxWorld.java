package io.github.thebusybiscuit.slimefun5.core.checks.sandbox;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.annotation.Nonnull;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.world.WorldInitEvent;
import org.bukkit.event.world.WorldLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/**
 * A world held entirely in memory: every chunk is loaded, every block starts as air, whatever is dropped lies
 * there as an item entity and is also kept in {@link #drops()} so item counts can account for it, and its
 * players are the ones who {@link #join joined} it.
 */
public final class SandboxWorld {

    private static final int MAX_HEIGHT = 256;
    private static final long TICKS_PER_DAY = 24_000;

    private final String name;
    private final CheckGap gaps;
    private final UUID uid = UUID.randomUUID();
    private final World world;
    private final Map<BlockPosition, Block> blocks = new ConcurrentHashMap<>();
    private final Map<Long, Chunk> chunks = new ConcurrentHashMap<>();
    private final List<Drop> drops = new ArrayList<>();
    private final List<Entity> entities = new ArrayList<>();
    private final Map<Entity, Entity> vehicles = new IdentityHashMap<>();
    private final List<SandboxPlayer> players = new CopyOnWriteArrayList<>();
    private final Map<Object, Object> gameRules = new HashMap<>();
    private long time;
    private boolean storm;
    private boolean thundering;
    private int weatherDuration;
    private int thunderDuration;

    private SandboxWorld(String name, CheckGap gaps) {
        this.name = name;
        this.gaps = gaps;
        this.world = ProxyFacade.create(World.class, new Backing(), gaps);
    }

    /** A world no server knows of. */
    @Nonnull
    public static SandboxWorld create(@Nonnull String name, @Nonnull CheckGap gaps) {
        return new SandboxWorld(name, gaps);
    }

    /**
     * Creates the world, registers it with the server and announces it the way a loading world is announced.
     * Only for the harness: a registered world is visible to every plugin.
     */
    @Nonnull
    public static SandboxWorld load(@Nonnull String name, @Nonnull CheckGap gaps) {
        SandboxWorld sandbox = new SandboxWorld(name, gaps);
        sandbox.announce();
        return sandbox;
    }

    void announce() {
        serverWorlds().put(name.toLowerCase(Locale.ENGLISH), world);
        Bukkit.getPluginManager().callEvent(new WorldInitEvent(world));
        Bukkit.getPluginManager().callEvent(new WorldLoadEvent(world));
    }

    /** Takes a world {@link #announce} registered off the server again. */
    void unregister() {
        serverWorlds().remove(name.toLowerCase(Locale.ENGLISH), world);
    }

    @Nonnull
    public World world() {
        return world;
    }

    @Nonnull
    public CheckGap gaps() {
        return gaps;
    }

    @Nonnull
    public Block blockAt(int x, int y, int z) {
        return blocks.computeIfAbsent(new BlockPosition(x, y, z), position -> SandboxBlock.create(this, x, y, z));
    }

    /** One stack dropped into this world: where it fell and the item entity lying there. */
    private static final class Drop {

        private final ItemStack stack;
        private final Location location;
        private final Entity entity;

        Drop(ItemStack stack, Location location, Entity entity) {
            this.stack = stack;
            this.location = location;
            this.entity = entity;
        }

        boolean isNear(Location center, double reach) {
            return Math.abs(location.getX() - center.getX()) <= reach && Math.abs(location.getY() - center.getY()) <= reach && Math.abs(location.getZ() - center.getZ()) <= reach;
        }
    }

    /** Every stack dropped into this world and not cleared since, in order. */
    @Nonnull
    public List<ItemStack> drops() {
        List<ItemStack> stacks = new ArrayList<>();
        for (Drop drop : drops) {
            stacks.add(drop.stack);
        }
        return stacks;
    }

    /** The stacks in {@link #drops()} that were dropped no more than {@code reach} blocks from {@code center} on any axis. */
    @Nonnull
    public List<ItemStack> dropsNear(@Nonnull Location center, double reach) {
        List<ItemStack> near = new ArrayList<>();
        for (Drop drop : drops) {
            if (drop.isNear(center, reach)) {
                near.add(drop.stack);
            }
        }
        return near;
    }

    /** Takes the stacks {@link #dropsNear} would return out of {@link #drops()}, and their item entities out of the world. */
    public void removeDropsNear(@Nonnull Location center, double reach) {
        removeDrops(drop -> drop.isNear(center, reach));
    }

    /** Takes every stack out of {@link #drops()}, and their item entities out of the world. */
    public void clearDrops() {
        removeDrops(drop -> true);
    }

    private void removeDrops(Predicate<Drop> which) {
        for (Iterator<Drop> iterator = drops.iterator(); iterator.hasNext();) {
            Drop drop = iterator.next();
            if (which.test(drop)) {
                drop.entity.remove();
                iterator.remove();
            }
        }
    }

    /**
     * A player who is online in this world from now on.
     *
     * @param locale the client's locale, such as {@code de_de}; the language a plugin reads from the client
     */
    @Nonnull
    public SandboxPlayer join(@Nonnull String playerName, @Nonnull String locale) {
        SandboxPlayer player = new SandboxPlayer(playerName, locale, this);
        players.add(player);
        return player;
    }

    public void quit(@Nonnull SandboxPlayer player) {
        player.player().closeInventory();
        players.remove(player);
    }

    @Nonnull
    public List<SandboxPlayer> players() {
        return new ArrayList<>(players);
    }

    boolean isOnline(Player player) {
        for (SandboxPlayer online : players) {
            if (online.player() == player) {
                return true;
            }
        }
        return false;
    }

    void removeEntity(Entity entity) {
        entities.remove(entity);
        vehicles.remove(entity);
        vehicles.values().removeIf(vehicle -> vehicle == entity);
    }

    void mount(Entity passenger, Entity vehicle) {
        vehicles.put(passenger, vehicle);
    }

    void dismount(Entity passenger) {
        vehicles.remove(passenger);
    }

    Entity vehicleOf(Entity passenger) {
        return vehicles.get(passenger);
    }

    List<Entity> passengersOf(Entity vehicle) {
        List<Entity> passengers = new ArrayList<>();
        for (Map.Entry<Entity, Entity> ride : vehicles.entrySet()) {
            if (ride.getValue() == vehicle) {
                passengers.add(ride.getKey());
            }
        }
        return passengers;
    }

    /** Every entity, players included, within the given distance on each axis of {@code center}. */
    List<Entity> entitiesNear(Location center, double x, double y, double z, Predicate<Entity> filter) {
        List<Entity> near = new ArrayList<>();
        for (Entity entity : allEntities()) {
            Location location = entity.getLocation();
            if (location.getWorld() == world && Math.abs(location.getX() - center.getX()) <= x
                    && Math.abs(location.getY() - center.getY()) <= y && Math.abs(location.getZ() - center.getZ()) <= z
                    && (filter == null || filter.test(entity))) {
                near.add(entity);
            }
        }
        return near;
    }

    Chunk chunkAt(int chunkX, int chunkZ) {
        long key = ((long) chunkX << 32) ^ (chunkZ & 0xffffffffL);
        return chunks.computeIfAbsent(key, ignored -> ProxyFacade.create(Chunk.class, new ChunkBacking(chunkX, chunkZ), gaps));
    }

    private List<Player> onlinePlayers() {
        List<Player> online = new ArrayList<>();
        for (SandboxPlayer player : players) {
            online.add(player.player());
        }
        return online;
    }

    private List<Entity> allEntities() {
        List<Entity> all = new ArrayList<>(entities);
        all.addAll(onlinePlayers());
        return all;
    }

    /**
     * The entity type of a dropped item.
     *
     * @implNote Named {@code ITEM} from 1.20.5 on and {@code DROPPED_ITEM} before; core compiles against 1.8.
     */
    private static EntityType itemEntityType() {
        for (EntityType type : EntityType.values()) {
            if (type.name().equals("ITEM")) {
                return type;
            }
        }
        return EntityType.valueOf("DROPPED_ITEM");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> serverWorlds() {
        try {
            Field field = Bukkit.getServer().getClass().getDeclaredField("worlds");
            field.setAccessible(true);
            return (Map<String, Object>) field.get(Bukkit.getServer());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not reach the server's worlds", failure);
        }
    }

    private Location spawnLocation() {
        return new Location(world, 0.5, 64, 0.5);
    }

    private static final class BlockPosition {

        private final int x;
        private final int y;
        private final int z;

        BlockPosition(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof BlockPosition)) {
                return false;
            }
            BlockPosition position = (BlockPosition) other;
            return x == position.x && y == position.y && z == position.z;
        }

        @Override
        public int hashCode() {
            return (x * 31 + y) * 31 + z;
        }
    }

    /** The {@code World} calls Slimefun and its addons make. */
    final class Backing {

        String getName() {
            return name;
        }

        UUID getUID() {
            return uid;
        }

        Block getBlockAt(int x, int y, int z) {
            return blockAt(x, y, z);
        }

        Block getBlockAt(Location location) {
            return blockAt(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        }

        Chunk getChunkAt(int chunkX, int chunkZ) {
            return chunkAt(chunkX, chunkZ);
        }

        Chunk getChunkAt(Location location) {
            return chunkAt(location.getBlockX() >> 4, location.getBlockZ() >> 4);
        }

        Chunk getChunkAt(Block block) {
            return chunkAt(block.getX() >> 4, block.getZ() >> 4);
        }

        boolean isChunkLoaded(int chunkX, int chunkZ) {
            return true;
        }

        boolean isChunkLoaded(Chunk chunk) {
            return true;
        }

        boolean isChunkGenerated(int chunkX, int chunkZ) {
            return true;
        }

        boolean loadChunk(int chunkX, int chunkZ, boolean generate) {
            return true;
        }

        void loadChunk(int chunkX, int chunkZ) {}

        void loadChunk(Chunk chunk) {}

        Chunk[] getLoadedChunks() {
            return chunks.values().toArray(new Chunk[0]);
        }

        int getMaxHeight() {
            return MAX_HEIGHT;
        }

        int getMinHeight() {
            return 0;
        }

        int getSeaLevel() {
            return 63;
        }

        World.Environment getEnvironment() {
            return World.Environment.NORMAL;
        }

        Location getSpawnLocation() {
            return spawnLocation();
        }

        long getTime() {
            return time % TICKS_PER_DAY;
        }

        long getFullTime() {
            return time;
        }

        void setTime(long value) {
            time = time - time % TICKS_PER_DAY + value;
        }

        void setFullTime(long value) {
            time = value;
        }

        boolean hasStorm() {
            return storm;
        }

        void setStorm(boolean value) {
            storm = value;
        }

        boolean isThundering() {
            return thundering;
        }

        void setThundering(boolean value) {
            thundering = value;
        }

        int getWeatherDuration() {
            return weatherDuration;
        }

        void setWeatherDuration(int ticks) {
            weatherDuration = ticks;
        }

        int getThunderDuration() {
            return thunderDuration;
        }

        void setThunderDuration(int ticks) {
            thunderDuration = ticks;
        }

        /** Takes {@code Object}s because {@code GameRule} exists only from 1.13. */
        boolean setGameRule(Object rule, Object value) {
            gameRules.put(rule, value);
            return true;
        }

        Object getGameRuleValue(Object rule) {
            return gameRules.get(rule);
        }

        /** Every chunk of a sandbox world is always loaded, so a ticket changes nothing. */
        void removePluginChunkTickets(Plugin plugin) {}

        boolean addPluginChunkTicket(int chunkX, int chunkZ, Plugin plugin) {
            return true;
        }

        boolean removePluginChunkTicket(int chunkX, int chunkZ, Plugin plugin) {
            return true;
        }

        List<Player> getPlayers() {
            return onlinePlayers();
        }

        List<Entity> getEntities() {
            return allEntities();
        }

        Collection<Entity> getNearbyEntities(Location location, double x, double y, double z) {
            return entitiesNear(location, x, y, z, null);
        }

        @SuppressWarnings("unchecked")
        Collection<Entity> getNearbyEntities(Location location, double x, double y, double z, Predicate<?> filter) {
            return entitiesNear(location, x, y, z, (Predicate<Entity>) filter);
        }

        Entity spawnEntity(Location location, EntityType type) {
            Entity entity = SandboxEntity.spawn(SandboxWorld.this, type, location);
            entities.add(entity);
            return entity;
        }

        /** The 1.11+ overload that lets the caller set the entity up before it is added, as a real world does. */
        @SuppressWarnings({ "unchecked", "rawtypes" })
        Entity spawn(Location location, Class<?> entityClass, Consumer setup) {
            Entity entity = spawn(location, entityClass);
            setup.accept(entity);
            return entity;
        }

        Entity spawn(Location location, Class<?> entityClass) {
            for (EntityType type : EntityType.values()) {
                if (type.getEntityClass() == entityClass) {
                    return spawnEntity(location, type);
                }
            }
            throw new IllegalArgumentException("No entity type spawns " + entityClass.getName());
        }

        Item dropItem(Location location, ItemStack item) {
            return drop(location, item);
        }

        Item dropItemNaturally(Location location, ItemStack item) {
            return drop(location, item);
        }

        int getHighestBlockYAt(int x, int z) {
            for (int y = MAX_HEIGHT - 1; y > 0; y--) {
                if (blocks.containsKey(new BlockPosition(x, y, z)) && blockAt(x, y, z).getType() != Material.AIR) {
                    return y;
                }
            }
            return 0;
        }

        private Item drop(Location location, ItemStack item) {
            if (item == null || item.getType() == Material.AIR) {
                return null;
            }
            ItemStack dropped = item.clone();
            Item entity = (Item) spawnEntity(location, itemEntityType());
            entity.setItemStack(dropped.clone());
            drops.add(new Drop(dropped, location.clone(), entity));
            return entity;
        }

        @Override
        public String toString() {
            return "SandboxWorld{" + name + "}";
        }
    }

    final class ChunkBacking {

        private final int chunkX;
        private final int chunkZ;

        ChunkBacking(int chunkX, int chunkZ) {
            this.chunkX = chunkX;
            this.chunkZ = chunkZ;
        }

        World getWorld() {
            return world;
        }

        int getX() {
            return chunkX;
        }

        int getZ() {
            return chunkZ;
        }

        boolean isLoaded() {
            return true;
        }

        boolean load() {
            return true;
        }

        boolean load(boolean generate) {
            return true;
        }

        Block getBlock(int x, int y, int z) {
            return blockAt((chunkX << 4) + x, y, (chunkZ << 4) + z);
        }

        Entity[] getEntities() {
            return new Entity[0];
        }

        @Override
        public String toString() {
            return "SandboxChunk{" + name + " " + chunkX + "," + chunkZ + "}";
        }
    }
}
