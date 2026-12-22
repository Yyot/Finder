package echen0719.blockfinder.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

import echen0719.blockfinder.screens.blockConfig;
import echen0719.blockfinder.screens.menuScreen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class BlockScanner {
    private static final Minecraft client = Minecraft.getInstance();

    public static java.util.Map<Block, List<BlockPos>> foundBlocks = new java.util.concurrent.ConcurrentHashMap<>(); // for concurrent scanning safety
    /* private static ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable);
        thread.setDaemon(true); // jvm exits when daemon = true
        thread.setName("block-scanner");
        return thread;
    }); */

    private static ExecutorService executor = Executors.newFixedThreadPool(
        Math.max(4, Runtime.getRuntime().availableProcessors() - 1),runnable -> { // from 4 to saving one core
            Thread thread = new Thread(runnable);
            thread.setDaemon(true); // jvm exits when daemon = true
            thread.setName("block-scanner");
            return thread;
        }
    );

    // auto rescan states
    public static boolean autoRescan = false;
    public static boolean autoRescanReady = false;
    public static BlockPos lastPlayerCenter = null;
    public static volatile boolean isScanning = false;

    // concurrent map for scans
    private static final java.util.Set<Block> activeScans = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static void onBlockUpdate(BlockPos position, BlockState newState) {
        // Defense in depth: never collect or update block results on a multiplayer server
        // unless the explicit local allow_multiplayer.txt opt-in is active.
        if (ClientHooks.isBlockScanningDisabled() || newState == null) return;
        Block newBlock = newState.getBlock();

        // if new state of block is true, remove that
        for (blockConfig config : menuScreen.getActivePool()) {
            if (config == null || config.block == null) continue;
            List<BlockPos> positions = BlockScanner.foundBlocks.get(config.block);
            if (positions != null) {
                positions.remove(position);
            }
        }

        // and then add the new state
        for (blockConfig config : menuScreen.getActivePool()) {
            if (config == null || config.block == null) continue;
            if (newBlock == config.block) {
                int radius;
                try {
                    radius = Integer.parseInt(config.radius.trim());
                } 
                catch (NumberFormatException e) {
                    continue;
                }

                // this is to fix the issue of blocks being updated outside of the radius
                BlockPos scanCenter = BlockScanner.lastPlayerCenter;
                if (scanCenter == null || 
                Math.abs(position.getX() - scanCenter.getX()) > radius || 
                Math.abs(position.getZ() - scanCenter.getZ()) > radius) {
                    continue;
                }

                List<BlockPos> positions = BlockScanner.foundBlocks.get(newBlock);
                if (positions == null) continue;
                
                synchronized (positions) {
                    if (!positions.contains(position)) {
                        positions.add(position);
                    }
                }
                break;
            }
        }
    }

    public static void scan(int blockRadius, Block targetBlock, int minY, int maxY) {
        // Enforce the multiplayer restriction at the scanner boundary, not only in the UI.
        // This prevents future callers, stale UI callbacks, and auto-rescan paths from bypassing it.
        if (ClientHooks.isBlockScanningDisabled()) {
            foundBlocks.clear();
            autoRescanReady = false;
            return;
        }

        if (client.level == null || client.player == null || activeScans.contains(targetBlock)) {
            System.out.print("Ended the scan or block has already been scanned!");
            return;
        }

        isScanning = true;
        activeScans.add(targetBlock);
        System.out.print("Started the scan!");

        lastPlayerCenter = client.player.blockPosition();
        BlockPos playerCenter = client.player.blockPosition();
        int playerX = playerCenter.getX();
        int playerZ = playerCenter.getZ();

        int minChunkX = (playerX - blockRadius) >> 4;
        int maxChunkX = (playerX + blockRadius) >> 4;
        int minChunkZ = (playerZ - blockRadius) >> 4;
        int maxChunkZ = (playerZ + blockRadius) >> 4;

        int playerCenterChunkX = playerCenter.getX() >> 4;
        int playerCenterChunkZ = playerCenter.getZ() >> 4; // seems like 4 bit shift is better than /16

        List<LevelChunk> chunksToScan = new ArrayList<>();

        for (int x = minChunkX; x <= maxChunkX; x++) {
            for (int z = minChunkZ; z <= maxChunkZ; z++) {
                if (client.level.hasChunk(x, z)) {
                    LevelChunk chunk = client.level.getChunk(x, z);
                    if (chunk != null && !chunk.isEmpty()) {
                        chunksToScan.add(chunk);
                    }
                }
            }
        }

        List<BlockPos> tempPositions = Collections.synchronizedList(new java.util.ArrayList<>());

        executor.submit(() -> {
            for (LevelChunk chunk : chunksToScan) {
                scanInChunk(chunk, targetBlock, playerCenter, blockRadius, minY, maxY, tempPositions);
            }

            foundBlocks.put(targetBlock, tempPositions);

            String blockName = targetBlock.getName().getString();
            System.out.println("Completed! Found " + tempPositions.size() + " " + blockName + " blocks.");

            activeScans.remove(targetBlock);
            if (activeScans.isEmpty()) {
                isScanning = false;
            }
        });
    }

    public static void scanInChunk(LevelChunk chunk, Block targetBlock, BlockPos playerCenter, int blockRadius, int minY, int maxY, List<BlockPos> currentList) {
        int chunkMinX = chunk.getPos().getMinBlockX();
        int chunkMinZ = chunk.getPos().getMinBlockZ();

        int playerX = playerCenter.getX();
        int playerZ = playerCenter.getZ();

        // the docs say that this is better when performing many computations at a time
        BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();

        for (int y = minY; y <= maxY; y++) { // this is like n^3, idk what else to do though
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    int worldX = chunkMinX + x;
                    int worldZ = chunkMinZ + z;

                    // skips if not within blockRadius before getting info
                    if (Math.abs(worldX - playerX) > blockRadius) continue;
                    if (Math.abs(worldZ - playerZ) > blockRadius) continue;

                    position.set(worldX, y, worldZ);
                    BlockState state = chunk.getBlockState(position);

                    if (state.is(targetBlock)) {
                        currentList.add(position.immutable()); // world position and thread safe?
                    }
                }
            }
        }

        // too many prints
        // System.out.println("Done for " + chunk.getPos().x() + ", " + chunk.getPos().z() + "!");
    }

    public static void remove(Block block) {
        foundBlocks.remove(block);
    }   
}
