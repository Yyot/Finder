package echen0719.blockfinder.screens;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.FormattedText;

import java.util.List;

import echen0719.blockfinder.client.BlockScanner;
import echen0719.blockfinder.client.EntityScanner;
import echen0719.blockfinder.utils.colorUtils;
import echen0719.blockfinder.screens.blockConfig;

public class HUDInfo {
    // toggle state
    public static boolean showHUD = true;

    // error message (for if player forgets stuff)
    public static String errorMessage = null;

    // layout constants
    private static int startX;
    private static int startY;

    // colors
    private static int white = 0xFFFFFFFF;
    private static int lightGray = 0xFF808080;
    private static int darkGray = 0xFF404040;
    private static int black = 0xFF000000;
    private static int red = 0xFFFF5555;

    public static void render(GuiGraphicsExtractor context, List<blockConfig> activePool) {
        Minecraft client = Minecraft.getInstance();

        boolean hasError = errorMessage != null;
        boolean hasEntities = !EntityScanner.activeSearches.isEmpty();
        if (!showHUD || (activePool.isEmpty() && !hasError && !hasEntities)) {
            return;
        }

        if (hasError) { // render error message
            int boxHeight = 50;
            int boxWidth = 100;

            startX = context.guiWidth() - boxWidth - 5;
            startY = context.guiHeight() - boxHeight - 5;

            context.fill(startX - 1, startY - 1, startX + boxWidth + 1, startY + boxHeight + 1, black);
            context.fill(startX, startY, startX + boxWidth, startY + boxHeight, darkGray);
            context.textWithWordWrap(client.font, FormattedText.of(errorMessage), startX + 5, startY + 5, 90, red); 
            // really useful method btw
            return;
        }

        int itemHeight = 24;
        int headerHeight = 20; // for "Found Blocks: " text

        int totalRows = activePool.size() + EntityScanner.activeSearches.size();

        int boxHeight = headerHeight + (totalRows * itemHeight) + 5;
        int boxWidth = 100;

        // widen for entity rows
        for (var entry : EntityScanner.activeSearches.entrySet()) {
            String right = entityCountText(entry.getKey(), entry.getValue());
            int rowWidth = 24 + client.font.width(EntityScanner.describe(entry.getValue())) + 16 + client.font.width(right) + 4;
            if (rowWidth > boxWidth) {
                boxWidth = rowWidth;
            }
        }

        for (blockConfig config : activePool) {
            String name = config.block.getName().getString();
            String foundCount = "0";

            List<BlockPos> positions = BlockScanner.foundBlocks.get(config.block);
            if (positions != null) {
                foundCount = String.valueOf(positions.size());
            }

            int rowWidth = 24 + client.font.width(name) + 16 + client.font.width(foundCount) + 4;
            if (rowWidth > boxWidth) { // find maximum width
                boxWidth = rowWidth;
            }
        }

        startX = context.guiWidth() - boxWidth - 5;
        startY = context.guiHeight() - boxHeight - 5;

        context.fill(startX - 1, startY - 1, startX + boxWidth + 1, startY + boxHeight + 1, black);
        context.fill(startX, startY, startX + boxWidth, startY + boxHeight, darkGray);
        context.centeredText(client.font, "Found: ", startX + boxWidth / 2, startY + 5, 0xFFFFFFFF);

        int currentY = startY + headerHeight;

        // pasted over from menuScreen
        for (blockConfig config : activePool) {
            String name = config.block.getName().getString();
            String foundCount = "0";

            List<BlockPos> positions = BlockScanner.foundBlocks.get(config.block);
            if (positions != null) {
                foundCount = String.valueOf(positions.size());
            }

            context.item(config.stack, startX + 4, currentY + 4);
            context.text(client.font, name, startX + 24, currentY + (itemHeight - 8) / 2, white);

            int countWidth = client.font.width(foundCount);
            context.text(client.font, foundCount, startX + boxWidth - countWidth - 6, currentY + (itemHeight - 8) / 2, white);

            currentY += itemHeight;
        }

        // entity rows: colored square, name, count (and the nearest one's distance)
        for (var entry : EntityScanner.activeSearches.entrySet()) {
            EntityScanner.EntitySearch search = entry.getValue();
            int color = colorUtils.arrayToInt(search.color);
            String right = entityCountText(entry.getKey(), search);

            context.fill(startX + 6, currentY + 8, startX + 14, currentY + 16, color);
            context.text(client.font, EntityScanner.describe(search), startX + 24, currentY + (itemHeight - 8) / 2, white);

            int rightWidth = client.font.width(right);
            context.text(client.font, right, startX + boxWidth - rightWidth - 6, currentY + (itemHeight - 8) / 2, white);

            currentY += itemHeight;
        }
    }

    // "0" when nothing is near, otherwise "3 (12.4m)" with the nearest one's distance
    private static String entityCountText(String id, EntityScanner.EntitySearch search) {
        List<Entity> list = EntityScanner.foundEntities.get(id);
        if (list == null || list.isEmpty()) return "0";
        String text = String.valueOf(list.size());
        if (search.showDistance) {
            double nearest = Double.MAX_VALUE;
            for (Entity entity : list) {
                nearest = Math.min(nearest, EntityScanner.distanceTo(entity));
            }
            text += String.format(" (%.1fm)", nearest);
        }
        return text;
    }
}
