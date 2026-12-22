package io.github.thebusybiscuit.slimefun5.storage.backend.jdbc;

/**
 * {@link SqlDialect} for embedded H2, the only backend {@link JdbcBackend} currently supports.
 */
class H2Dialect implements SqlDialect {

    /**
     * @implNote No index on {@code world} alone, which the primary keys serve. H2 would search it for each row it writes
     *           into a table that was empty before, so importing 8000 menus took 20 seconds instead of 0.1.
     */
    private static final String[] DDL = {
        "CREATE TABLE IF NOT EXISTS storage_meta (k VARCHAR(64) PRIMARY KEY, v VARCHAR(255))",
        "CREATE TABLE IF NOT EXISTS block_data (world VARCHAR(255), x INT, y INT, z INT, sf_id VARCHAR(255), data CLOB, PRIMARY KEY(world,x,y,z))",
        "CREATE TABLE IF NOT EXISTS chunk_data (world VARCHAR(255), cx INT, cz INT, data CLOB, PRIMARY KEY(world,cx,cz))",
        "CREATE TABLE IF NOT EXISTS block_inventory (world VARCHAR(255), x INT, y INT, z INT, inv CLOB, PRIMARY KEY(world,x,y,z))",
        "CREATE TABLE IF NOT EXISTS universal_inventory (id VARCHAR(255) PRIMARY KEY, inv CLOB)",
        // A database made by 5.3.3 has them; this may go six months after the first full release that ships it
        "DROP INDEX IF EXISTS idx_block_data_world",
        "DROP INDEX IF EXISTS idx_block_inventory_world",
        "DROP INDEX IF EXISTS idx_chunk_data_world"
    };

    private static final String[] PLAYER_DDL = {
        "CREATE TABLE IF NOT EXISTS storage_meta (k VARCHAR(64) PRIMARY KEY, v VARCHAR(255))",
        "CREATE TABLE IF NOT EXISTS player_research (uuid VARCHAR(36), research_id INT, PRIMARY KEY(uuid,research_id))",
        "CREATE TABLE IF NOT EXISTS player_backpack (uuid VARCHAR(36), backpack_id INT, size INT, contents CLOB, PRIMARY KEY(uuid,backpack_id))",
        "CREATE TABLE IF NOT EXISTS player_waypoint (uuid VARCHAR(36), waypoint_id VARCHAR(255), name VARCHAR(255), world VARCHAR(255), x DOUBLE, y DOUBLE, z DOUBLE, yaw REAL, pitch REAL, PRIMARY KEY(uuid,waypoint_id))"
    };

    @Override
    public String[] ddl() {
        return DDL;
    }

    @Override
    public String[] playerDdl() {
        return PLAYER_DDL;
    }

    @Override
    public String upsertBlocks() {
        return "MERGE INTO block_data(world,x,y,z,sf_id,data) KEY(world,x,y,z) VALUES(?,?,?,?,?,?)";
    }

    @Override
    public String upsertChunks() {
        return "MERGE INTO chunk_data(world,cx,cz,data) KEY(world,cx,cz) VALUES(?,?,?,?)";
    }

    @Override
    public String upsertBlockInventory() {
        return "MERGE INTO block_inventory(world,x,y,z,inv) KEY(world,x,y,z) VALUES(?,?,?,?,?)";
    }

    @Override
    public String upsertUniversalInventory() {
        return "MERGE INTO universal_inventory(id,inv) KEY(id) VALUES(?,?)";
    }

    @Override
    public String upsertMeta() {
        return "MERGE INTO storage_meta(k,v) KEY(k) VALUES(?,?)";
    }
}
