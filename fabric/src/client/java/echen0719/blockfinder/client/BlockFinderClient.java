package echen0719.blockfinder.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.resources.Identifier;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.InputConstants;

import java.io.File;
import java.net.URI;
import java.util.List;
import java.util.ArrayList;

import org.lwjgl.sdl.SDLScancode;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;

import echen0719.blockfinder.screens.HUDInfo;
import echen0719.blockfinder.screens.menuScreen;
import echen0719.blockfinder.screens.entityScreen;
import echen0719.blockfinder.screens.blockConfig;

public class BlockFinderClient implements ClientModInitializer {
    private static boolean isMultiplayerBuild() {
        java.util.Properties properties = new java.util.Properties();
        try (java.io.InputStream input = BlockFinderClient.class.getResourceAsStream("/blockfinder-build.properties")) {
            if (input == null) return false;
            properties.load(input);
            return Boolean.parseBoolean(properties.getProperty("multiplayerBlockScanning", "false"));
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unable to read Finder build configuration", exception);
        }
    }
	public static boolean disabled = false;

	public static menuScreen mainScreen;
	public static boolean hudRegistered = false;
	private static boolean pipelineRegistered = false;

	public static KeyMapping scanKey;
	private static final KeyMapping.Category category = KeyMapping.Category.register(
		Identifier.fromNamespaceAndPath("blockfinder", "menu")
	);

	@Override
	public void onInitializeClient() {
		ClientHooks.setShowHUD(BlockFinderClient::showHUD);
        ClientHooks.setBlockScanningDisabled(() -> disabled);
		File gameDir = Minecraft.getInstance().gameDirectory;
        File folder = new File(gameDir, "blockfinder");

		if (!folder.exists()) {
        	folder.mkdirs();
    	}

		scanKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
			"key.blockfinder.scan",
			InputConstants.Type.KEYBOARD,
			SDLScancode.SDL_SCANCODE_V, // for some reason this one maps to 'V' properly
			category
		));

		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            EntityScanner.clearAll();
            // multiplayer only works if you create blockfinder/allow_multiplayer.txt yourself (off by default)
            boolean multiplayerAllowed = isMultiplayerBuild() || new File(client.gameDirectory, "blockfinder/allow_multiplayer.txt").exists();
            disabled = !client.hasSingleplayerServer() && !multiplayerAllowed;
            if (!disabled) {
                if (!client.hasSingleplayerServer() && client.player != null && BuildConfig.MULTIPLAYER_BLOCK_SCANNING) {
                    client.player.sendSystemMessage(Component.literal("Block Finder: multiplayer block scanning is enabled in this CurseForge build. Only use it on servers that allow it."));
                } else if (!client.hasSingleplayerServer() && client.player != null) {
                    client.player.sendSystemMessage(Component.literal("Block Finder: multiplayer mode is ON (allow_multiplayer.txt found). Only use it on servers that allow it."));
                }
                return;
            }

            // so ugly but whatever
            if (client.player != null) {
                client.player.sendSystemMessage(Component.literal("Block scanning is disabled on multiplayer by default. Entity Finder remains available: press V to track nearby entities already loaded by your client. If this is your own server and you want to enable block scanning too, create an empty file named allow_multiplayer.txt in the blockfinder folder and rejoin. \n"));
                client.player.sendSystemMessage(Component.literal("Cheats: \n").append(Component.literal("https://www.curseforge.com/minecraft/mc-mods/block-locator/files/all").
                    withStyle(style ->
                        style.withColor(net.minecraft.ChatFormatting.BLUE).
                        withUnderlined(true).
                        withClickEvent(new ClickEvent.OpenUrl(URI.create("https://www.curseforge.com/minecraft/mc-mods/block-locator/files/all"))
                    ))
                ));
                client.player.sendSystemMessage(Component.literal("No Cheats: \n").append(Component.literal("https://www.modrinth.com/mod/block-finder/versions").
                    withStyle(style ->
                        style.withColor(net.minecraft.ChatFormatting.BLUE).
                        withUnderlined(true).
                        withClickEvent(new ClickEvent.OpenUrl(URI.create("https://modrinth.com/mod/block-finder/versions"))
                    ))
                ));
            }
        });

		// runs every tick or 20x/s
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Entity Finder only inspects entities already loaded by the client.
            // Keep it available in multiplayer while block scanning remains opt-in.
            EntityScanner.tick();

            while (scanKey.consumeClick()) {
                // Always open the main Block Finder menu. Multiplayer restrictions
                // should disable block scanning, not replace the menu with Entity Finder.
                mainScreen = new menuScreen();
                client.setScreenAndShow(mainScreen);
            }

            if (disabled) return;

			if (BlockScanner.autoRescan && BlockScanner.autoRescanReady && client.player != null &&
			!BlockScanner.isScanning && BlockScanner.lastPlayerCenter != null) {
				BlockPos currentPos = client.player.blockPosition();
				
				// check to make sure coords changed before scanning
				if (!currentPos.equals(BlockScanner.lastPlayerCenter)) {
					// get values to scan
					for (blockConfig config : menuScreen.getActivePool()) {
						try {
							int radius = Integer.parseInt(config.radius.trim());
							int minY = Integer.parseInt(config.minY.trim());
							int maxY = Integer.parseInt(config.maxY.trim());

							if (minY <= -64 || minY > 320) minY = -64;
							if (maxY <= -64 || maxY > 320) maxY = 319;

							BlockScanner.scan(radius, config.block, minY, maxY);
						} 
						catch (NumberFormatException e) {
							// System.out.println("Bruh");
						}
            		}
				}
			} // don't know if this will lag yet
		});

		// the main pass is already closed when this runs, so we open our own pass instead of reusing context.renderPass()
		LevelRenderEvents.END_MAIN.register(context -> { // runs every frame
			Minecraft client = Minecraft.getInstance();

			if (!pipelineRegistered) {
				registerPipeline();
				pipelineRegistered = true;
			}

			if (client.level == null || client.player == null) return;

            // Block scanning is still gated on multiplayer; entity rendering is not.
			if (!disabled && BlockScanner.foundBlocks != null) {
				int renderDistance = client.options.getEffectiveRenderDistance();

				BlockPos playerPos = client.player.blockPosition();
        		int playerChunkX = playerPos.getX() >> 4;
        		int playerChunkZ = playerPos.getZ() >> 4;

				for (blockConfig config : menuScreen.getActivePool()) {
					List<BlockPos> positions = BlockScanner.foundBlocks.get(config.block);
        			if (positions == null || !config.renderEnabled) continue;

					List<BlockPos> visiblePositions = new ArrayList<>();
					synchronized (positions) {
						for (BlockPos position : positions) {
							int blockChunkX = position.getX() >> 4;
							int blockChunkZ = position.getZ() >> 4;

							if (Math.abs(blockChunkX - playerChunkX) <= renderDistance && 
							Math.abs(blockChunkZ - playerChunkZ) <= renderDistance) { // absolute peakness
								visiblePositions.add(position);
							}
						}
					} // prevents ConcurrentModificationException

					if (!visiblePositions.isEmpty()) {
						BlockDrawer.drawOutline(context.poseStack(), visiblePositions, config.color);

						if (config.drawTracer) {
							BlockDrawer.drawTracerLines(context.poseStack(), visiblePositions, config.color);
						}
					}
				}
            }

			// entity outlines and lines
			for (var entry : EntityScanner.foundEntities.entrySet()) {
				EntityScanner.EntitySearch search = EntityScanner.activeSearches.get(entry.getKey());
				if (search == null || !search.enabled) continue;

				List<Entity> entities = entry.getValue();
				if (entities == null || entities.isEmpty()) continue;

				BlockDrawer.drawEntityOutlines(entities, search.color);
				if (search.drawTracer) {
					BlockDrawer.drawEntityTracers(entities, search.color);
				}
			}
		});
	}

	// [19:54:00] [Render thread/ERROR] (Iris) Missing program 
	// blockfinder:pipeline/see_through_lines in override list. This is 
	// not a critical problem, but it could lead to weird rendering.

	// prevents this issue
	// solution found by ChatGPT
	private static void registerPipeline() {
		try {
			Class<?> pipelinesClass = Class.forName("net.irisshaders.iris.pipeline.IrisPipelines");
			Class<?> shaderKeyClass = Class.forName("net.irisshaders.iris.pipeline.programs.ShaderKey");
			Object linesShader = Enum.valueOf((Class) shaderKeyClass, "LINES");
			
			pipelinesClass.getMethod("assignPipeline", RenderPipeline.class, shaderKeyClass).invoke(
				null, 
				BlockDrawer.getSeeThroughLinesPipeline(), 
				linesShader
			);
		} 
		catch (Exception e) {
			e.printStackTrace();
		}
	}

	public static void showHUD() {
		if (!hudRegistered) {
			HudElementRegistry.addLast(
				Identifier.fromNamespaceAndPath("blockfinder", "hud_info"), (context, deltaTracker) -> {
					HUDInfo.render(context, menuScreen.getActivePool());
				}
			);
				
			hudRegistered = true;
    	}
	}
}