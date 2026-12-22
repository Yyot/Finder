package echen0719.blockfinder.screens;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonElement;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

// static? I don't really know why, gotta learn it ig
import static org.lwjgl.system.MemoryUtil.memGetAddress;
import static org.lwjgl.system.MemoryUtil.memUTF8;

import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallbackI;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Checkbox; // HOW DID I NOT KNOW THIS EXISTED?!
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.Identifier;

import echen0719.blockfinder.client.BlockDrawer;
import echen0719.blockfinder.client.BlockFinderClient;
import echen0719.blockfinder.client.EntityScanner;
import echen0719.blockfinder.client.BlockScanner;
import echen0719.blockfinder.client.ClientHooks; // to support fabric/neoforge
import echen0719.blockfinder.screens.searchableDropdown;
import echen0719.blockfinder.screens.entityScreen;
import echen0719.blockfinder.utils.guiUtils;
import echen0719.blockfinder.utils.colorUtils;

public class menuScreen extends Screen {
    // gui componenets
    private EditBox radiusSizeBox;
    private EditBox minYBox;
    private EditBox maxYBox;
    private searchableDropdown blockDropdown;
    private Button submitButton;
    private Button clearButton;
    private Button loadButton;
    private Button saveButton;
    private Checkbox autoRescanCheckbox;
    private Checkbox showHUDCheckbox;
    private Checkbox drawLinesCheckbox;
    private SDL_DialogFileCallbackI fileDialogCallback;

    // colors
    private static int white = 0xFFFFFFFF;
    private static int lightGray = 0xFF808080;
    private static int darkGray = 0xFF404040;
    private static int darkTranslucentGray = 0xAA202020;
    private static int midGray = 0xAA303030;
    private static int black = 0xFF000000;
    private static int green = 0x55FF55;
    private static int red = 0xFF5555;

    // pool values
    public static final java.util.List<blockConfig> activePool = new java.util.ArrayList<>();
    private final Map<blockConfig, Button> blockRenderToggles = new HashMap<>();
    private static blockConfig selectedConfig = null;

    public menuScreen() {
        super(Component.literal("Block Finder"));
    }

    public void createInputs() {
        radiusSizeBox = guiUtils.createInputBox(this, 10, 30, 120, 20, "Enter block radius...");
        minYBox = guiUtils.createInputBox(this, 140, 30, 40, 20, "Min Y");
        maxYBox = guiUtils.createInputBox(this, 190, 30, 40, 20, "Max Y");

        // when values are typed, they are stored
        radiusSizeBox.setResponder(value -> {if (selectedConfig != null) selectedConfig.radius = value;});
        minYBox.setResponder(value -> {if (selectedConfig != null) selectedConfig.minY = value;});
        maxYBox.setResponder(value -> {if (selectedConfig != null) selectedConfig.maxY = value;});
        
        int dropdownMaxWidth = 225;
        for (Block block : BuiltInRegistries.BLOCK) {
            int textWidth = Minecraft.getInstance().font.width(block.getName().getString());
            if (textWidth > dropdownMaxWidth) {
                dropdownMaxWidth = textWidth;
            }
        }

        blockDropdown = new searchableDropdown(this, 10, 30, dropdownMaxWidth + 10, 20, "Block name");

        autoRescanCheckbox = guiUtils.createCheckbox(this, "Auto Rescan", this.width - 170, 30, BlockScanner.autoRescan, (checkbox, selected) -> {
            BlockScanner.autoRescan = selected;
        });

        showHUDCheckbox = guiUtils.createCheckbox(this, "Show HUD", this.width - 80, 30, HUDInfo.showHUD, (checbox, selected) -> {
            HUDInfo.showHUD = selected;
        });

        drawLinesCheckbox = guiUtils.createCheckbox(this, "Draw Lines to Block (beta)", this.width / 2 - 60, 160, selectedConfig != null && selectedConfig.drawTracer, (checkbox, selected) -> {
            if (selectedConfig != null) {
                selectedConfig.drawTracer = selected;
            }
        });

        this.addRenderableWidget(radiusSizeBox);

        this.addRenderableWidget(minYBox);
        this.addRenderableWidget(maxYBox);

        this.addRenderableWidget(drawLinesCheckbox);

        this.addRenderableWidget(autoRescanCheckbox);
        this.addRenderableWidget(showHUDCheckbox);

        this.addRenderableWidget(blockDropdown);
        this.addRenderableWidget(blockDropdown.getSearchBox());
    }

    private boolean isValid(String value) {
        if (value == null || value.trim().isEmpty()) {
            return false;
        }
        try {
            Integer.parseInt(value.trim());
            return true;
        }
        catch (NumberFormatException e) {
            return false;
        }
    }

    private boolean generateErrorMessage() {
        List<String> missingFields = new ArrayList<>();
        for (blockConfig config : activePool) {
            if (!isValid(config.radius) && !missingFields.contains("radius")) {
                missingFields.add("radius");
            }
            if (!isValid(config.minY) && !missingFields.contains("minimum Y")) {
                missingFields.add("minimum Y");
            }
            if (!isValid(config.maxY) && !missingFields.contains("maximum Y")) {
                missingFields.add("maximum Y");
            }
        }

        if (!missingFields.isEmpty()) {
            String missingString = "";
            if (missingFields.size() == 1) {
                missingString = missingFields.get(0);
            } 
            else if (missingFields.size() == 2) {
                missingString = missingFields.get(0) + " and " + missingFields.get(1);
            } 
            else {
                missingString = missingFields.get(0) + ", " + missingFields.get(1) + ", and " + missingFields.get(2);
            }

            HUDInfo.errorMessage = "Fill in/Check the values for " + missingString + " and resubmit.";
            
            onClose();
            ClientHooks.showHUD();
            return true; // had error
        }
        return false; // no error
    }

    public void createButtons() {
        submitButton = guiUtils.createButton(this, "Submit", this.width / 2 - 160, this.height - 40, 100, 20, button -> {
            if (activePool.isEmpty()) {
                if (!EntityScanner.activeSearches.isEmpty()) {
                    HUDInfo.errorMessage = null;
                    onClose();
                    ClientHooks.showHUD();
                }
                return;
            }

            // Keep the original Block Finder menu available on multiplayer.
            // Entity tracking is independent; block scans remain opt-in.
            if (BlockFinderClient.disabled) {
                HUDInfo.errorMessage = "Block scanning is disabled on this multiplayer server. Use Add Entities to track loaded entities.";
                ClientHooks.showHUD();
                return;
            }

            if (generateErrorMessage()) {
                return;
            }

            HUDInfo.errorMessage = null; // clear message after submit
            BlockScanner.autoRescanReady = true;

            for (blockConfig config : activePool) {
                int radius = Integer.parseInt(config.radius.trim());
                int minY = Integer.parseInt(config.minY.trim());
                int maxY = Integer.parseInt(config.maxY.trim());

                if (minY <= -64 || minY > 320) minY = -64;
                if (maxY <= -64 || maxY > 320) maxY = 319;

                BlockScanner.scan(radius, config.block, minY, maxY);
            }

            onClose();
            ClientHooks.showHUD();
        });

        clearButton = guiUtils.createButton(this, "Clear All", this.width / 2 + 60, this.height - 40, 100, 20, button -> {
            activePool.clear();
            EntityScanner.clearAll();

            for (Button renderButton : blockRenderToggles.values()) {
                this.removeWidget(renderButton);
            }

            blockRenderToggles.clear();
            selectedConfig = null;
            BlockDrawer.clear();
            
            BlockScanner.foundBlocks.clear();
            BlockScanner.autoRescanReady = false;
        });

        // https://wiki.libsdl.org/SDL3/SDL_ShowSaveFileDialog
        // https://wiki.libsdl.org/SDL3/SDL_DialogFileCallback
        loadButton = guiUtils.createButton(this, "↑", 5, this.height - 25, 20, 20, button -> {
            File gameDir = Minecraft.getInstance().gameDirectory; // why wasn't I using this before D:
            File folder = new File(gameDir, "blockfinder");
            if (!folder.exists()) {
                folder.mkdirs(); // Ensure the directory exists before opening the dialog
            }

            fileDialogCallback = (userdata, fileList, filter) -> {
                try {
                    if (fileList == 0) return;

                    // basically, user selects it, minecraft calls it from main thread
                    String selectedPath = memUTF8(memGetAddress(fileList));

                    String path = selectedPath;
                    Minecraft.getInstance().execute(() -> loadFromFile(path));
                }
                catch (Exception e) {
                    e.printStackTrace();
                }
                finally { // reset dialog data
                    fileDialogCallback = null;
                }
            };
            
            SDLDialog.SDL_ShowOpenFileDialog(fileDialogCallback, 0, 0, null, folder.getAbsolutePath() + File.separator, false);
        });

        saveButton = guiUtils.createButton(this, "↓", 30, this.height - 25, 20, 20, button -> {
            File gameDir = Minecraft.getInstance().gameDirectory;
            File folder = new File(gameDir, "blockfinder");

            fileDialogCallback = (userdata, fileList, filter) -> {
                try {
                    if (fileList == 0) return;

                    String selectedPath = memUTF8(memGetAddress(fileList));
                    if (!selectedPath.toLowerCase().endsWith(".json")) {
                        selectedPath += ".json";
                    }

                    String path = selectedPath;
                    Minecraft.getInstance().execute(() -> saveToFile(path));
                }
                catch (Exception e) {
                    e.printStackTrace();
                }
                finally {
                    fileDialogCallback = null;
                }
            };


            SDLDialog.SDL_ShowSaveFileDialog(fileDialogCallback, 0, 0, null, folder.getAbsolutePath() + File.separator);
        });

        this.addRenderableWidget(submitButton);
        this.addRenderableWidget(clearButton);
        this.addRenderableWidget(loadButton);
        this.addRenderableWidget(saveButton);

        // Entity Finder is an additional screen; the original Block Finder stays primary.
        this.addRenderableWidget(guiUtils.createButton(this, "Add Entities", this.width / 2 - 50, this.height - 40, 100, 20, button -> {
            Minecraft.getInstance().setScreenAndShow(new entityScreen(this));
        }));
    }

    public static List<blockConfig> getActivePool() {
        return activePool;
    }

    // more checks here since people could have manually written them
    public void loadFromFile(String filePath) {
        File inputFile = new File(filePath);
        if (!inputFile.exists()) return;
        
        try (FileReader reader = new FileReader(inputFile)) {
            JsonArray inputArray = new Gson().fromJson(reader, JsonArray.class);
            if (inputArray == null) return;

            for (int i = 0; i < inputArray.size(); i++) {
                JsonElement element = inputArray.get(i);
                if (!element.isJsonObject()) continue;
            
                JsonObject configJson = element.getAsJsonObject();

                if (!configJson.has("block")) continue;
                String blockID = configJson.get("block").getAsString();
                Block block = BuiltInRegistries.BLOCK.getValue(Identifier.parse(blockID));
                blockConfig config = new blockConfig(block);

                // using conditional to save some lines
                config.radius = configJson.has("radius") ? configJson.get("radius").getAsString() : "";
                config.minY = configJson.has("minY") ? configJson.get("minY").getAsString() : "";
                config.maxY = configJson.has("maxY") ? configJson.get("maxY").getAsString() : "";
                config.drawTracer = configJson.has("drawTracer") ? configJson.get("drawTracer").getAsBoolean() : false;
                
                if (configJson.has("color")) {
                    JsonArray colorJson = configJson.getAsJsonArray("color");

                    config.color = new Object[]{
                        colorJson.get(0).getAsInt(),
                        colorJson.get(1).getAsInt(),
                        colorJson.get(2).getAsInt(),
                        colorJson.get(3).getAsFloat()
                    };
                }

                activePool.add(config);
            }
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    public void saveToFile(String filePath) {
        File outputFile = new File(filePath);
    
        JsonArray outputArray = new JsonArray();
        try {
            for (blockConfig config : activePool) {
                if (config == null || config.block == null) continue; // safety

                JsonObject configJson = new JsonObject();
                
                String blockID = BuiltInRegistries.BLOCK.getKey(config.block).toString();
                configJson.addProperty("block", blockID);
                configJson.addProperty("radius", config.radius);
                configJson.addProperty("minY", config.minY);
                configJson.addProperty("maxY", config.maxY);
                configJson.addProperty("drawTracer", config.drawTracer);

                JsonArray colorArray = new Gson().toJsonTree(config.color).getAsJsonArray();
                configJson.add("color", colorArray);

                outputArray.add(configJson);
            }

            String jsonString = new Gson().toJson(outputArray);

            try (FileWriter writer = new FileWriter(outputFile)) {
                writer.write(jsonString);
                writer.close();
            }
        }
        catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        blockDropdown.handleScroll(mouseX, mouseY, scrollY);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (event.button() == 1) { // changed to 1 instead
            double x = event.x();
            double y = event.y();

            if (selectedConfig != null) {
                int panelWidth = 260;
                int panelHeight = 110;
                int panelX = (this.width - panelWidth) / 2;
                int panelY = 90;
                boolean insideSubmenu = x >= panelX && x <= panelX + panelWidth && y >= panelY && y <= panelY + panelHeight;
                
                if (!insideSubmenu) {
                    selectedConfig = null;
                    return true;
                }
                
                if (super.mouseClicked(event, isDoubleClick)) {
                    return true; // to fix some random ahh bug
                }
            }

            if (blockDropdown.onItemClick(x, y)) {
                return true;
            }

            int startX = 10;
            int startY = 60;
            int itemHeight = 24;
            int rowHeight = 28;
            int horizontalPadding = 6;

            int currentX = startX;
            int currentY = startY + 20;
            int maxWidth = this.width - 10;

            for (Button renderButton : blockRenderToggles.values()) {
                if (x >= renderButton.getX() && x <= renderButton.getX() + renderButton.getWidth() && y >= renderButton.getY() && y <= renderButton.getY() + renderButton.getHeight()) {
                    return super.mouseClicked(event, isDoubleClick);
                }
            }

            for (int i = 0; i < activePool.size(); i++) {
                blockConfig config = activePool.get(i);
                String name = config.block.getName().getString();
                int textWidth = this.font.width(name);
                int closeWidth = this.font.width("x");
                int toggleTextWidth = Math.max(this.font.width("✔"), this.font.width("❌"));
                int itemWidth = 24 + textWidth + 24 + toggleTextWidth + 10 + closeWidth + 4;

                if (currentX + itemWidth > maxWidth) {
                    currentX = startX;
                    currentY += rowHeight;
                }

                if (currentY + itemHeight > this.height - 40) break;

                if (x >= currentX && x <= currentX + itemWidth && y >= currentY && y <= currentY + itemHeight) {
                    int colorX = currentX + 24 + textWidth + 6;
                    int renderToggleX = colorX + 16;
                    int closeX = renderToggleX + toggleTextWidth + 10;

                    // slight bigger than close 'x' itself
                    if (x >= closeX - 2 && x <= closeX + closeWidth + 2) {
                        activePool.remove(i);

                        Button renderButton = blockRenderToggles.remove(config);
                        if (renderButton != null) {
                            this.removeWidget(renderButton);
                        }

                        if (selectedConfig == config) {
                            selectedConfig = null;
                        }

                        BlockScanner.remove(config.block);

                        return true;
                    }

                    if (x >= colorX && x <= colorX + 12 && y >= currentY + 4 && y <= currentY + 16) {
                        Minecraft.getInstance().setScreenAndShow(new colorPicker(this, config.color));
                        return true;
                    }

                    if (selectedConfig == config) {
                        selectedConfig = null;
                    } 
                    else {
                        selectedConfig = config;
                        radiusSizeBox.setValue(config.radius);
                        minYBox.setValue(config.minY);
                        maxYBox.setValue(config.maxY);

                        this.removeWidget(drawLinesCheckbox);
                        drawLinesCheckbox = guiUtils.createCheckbox(this, "Draw Lines to Block (beta)", this.width / 2 - 60, 160, selectedConfig.drawTracer, (checkbox, selected) -> {
                            if (selectedConfig != null) {
                                selectedConfig.drawTracer = selected;
                            }
                        });
                        this.addRenderableWidget(drawLinesCheckbox);
                    }
                    return true;
                }

                currentX += itemWidth + horizontalPadding;
            }

            // Entity searches share the active-finder list, but have no block scan fields.
            for (var entry : new ArrayList<>(EntityScanner.activeSearches.entrySet())) {
                EntityScanner.EntitySearch search = entry.getValue();
                String name = EntityScanner.describe(search);
                int textWidth = this.font.width(name);
                int closeWidth = this.font.width("x");
                int itemWidth = 24 + textWidth + 24 + closeWidth + 4;

                if (currentX + itemWidth > maxWidth) {
                    currentX = startX;
                    currentY += rowHeight;
                }
                if (currentY + itemHeight > this.height - 40) break;

                if (x >= currentX && x <= currentX + itemWidth && y >= currentY && y <= currentY + itemHeight) {
                    int colorX = currentX + 24 + textWidth + 6;
                    int closeX = colorX + 18;
                    if (x >= closeX - 2 && x <= closeX + closeWidth + 2) {
                        EntityScanner.removeSearch(entry.getKey());
                        return true;
                    }
                    if (x >= colorX && x <= colorX + 12 && y >= currentY + 4 && y <= currentY + 16) {
                        Minecraft.getInstance().setScreenAndShow(new colorPicker(this, search.color));
                        return true;
                    }
                    return true;
                }
                currentX += itemWidth + horizontalPadding;
            }
        }
        return super.mouseClicked(event, isDoubleClick);
    }
    
    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 1) { // changed to 1 instead
            blockDropdown.handleMouseRelease();
        }
        return super.mouseReleased(event);
    }

    private void renderActivePool(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int startX = 10;
        int startY = 60;
        int itemHeight = 24;
        int rowHeight = 28;
        int horizontalPadding = 6;

        int currentX = startX;
        int currentY = startY;
        int maxWidth = this.width - 10;

        context.text(this.font, Component.literal("Active Finders:"), startX, startY, white);
        currentY += 20;

        for (int i = 0; i < activePool.size(); i++) {
            blockConfig config = activePool.get(i);
            String name = config.block.getName().getString();

            int textWidth = this.font.width(name);
            int closeWidth = this.font.width("x");
            int toggleTextWidth = Math.max(this.font.width("✔"), this.font.width("❌"));
            int itemWidth = 24 + textWidth + 24 + toggleTextWidth + 10 + closeWidth + 4;

            if (currentX + itemWidth > maxWidth) {
                currentX = startX;
                currentY += rowHeight;
            }

            if (currentY + itemHeight > this.height - 40) break; // prevent overflow

            int backgroundColor = darkGray;
            if (config == selectedConfig) {
                backgroundColor = lightGray;
            }

            context.fill(currentX, currentY, currentX + itemWidth, currentY + itemHeight, backgroundColor);

            context.item(new ItemStack(config.block), currentX + 4, currentY + 4);
            context.text(this.font, name, currentX + 24, currentY + (itemHeight - 8) / 2, white);

            int colorX = currentX + 24 + textWidth + 6; // auto calc based on length of name
            context.fill(colorX, currentY + 6, colorX + 12, currentY + 18, colorUtils.arrayToInt(config.color));

            int renderToggleX = colorX + 16;
            Button renderToggle = blockRenderToggles.get(config);
            if (renderToggle == null) {
                renderToggle = guiUtils.createButton(this, "", renderToggleX, currentY + 4, toggleTextWidth + 6, 16, button -> {
                    config.renderEnabled = !config.renderEnabled;
                    button.setMessage(Component.literal(config.renderEnabled ? "✔" : "❌").withStyle(style -> style.withColor(config.renderEnabled ? green : red)));
                });

                this.addRenderableWidget(renderToggle);
                renderToggle.setMessage(Component.literal(config.renderEnabled ? "✔" : "❌").withStyle(style -> style.withColor(config.renderEnabled ? green : red)));
                blockRenderToggles.put(config, renderToggle);
            }

            // update position every frame in case of updates
            renderToggle.setX(renderToggleX);
            renderToggle.setY(currentY + 4);

            int closeX = renderToggleX + toggleTextWidth + 10;
            context.text(this.font, "x", closeX, currentY + (itemHeight - 8) / 2, 0xFFFF5555);

            currentX += itemWidth + horizontalPadding;
        }

        for (EntityScanner.EntitySearch search : EntityScanner.activeSearches.values()) {
            String name = EntityScanner.describe(search);
            int textWidth = this.font.width(name);
            int itemWidth = 24 + textWidth + 24 + this.font.width("x") + 4;
            if (currentX + itemWidth > maxWidth) {
                currentX = startX;
                currentY += rowHeight;
            }
            if (currentY + itemHeight > this.height - 40) break;

            context.fill(currentX, currentY, currentX + itemWidth, currentY + itemHeight, darkGray);
            context.fill(currentX + 6, currentY + 6, currentX + 18, currentY + 18, colorUtils.arrayToInt(search.color));
            context.text(this.font, name, currentX + 24, currentY + (itemHeight - 8) / 2, white);
            int colorX = currentX + 24 + textWidth + 6;
            context.fill(colorX, currentY + 6, colorX + 12, currentY + 18, colorUtils.arrayToInt(search.color));
            int closeX = colorX + 18;
            context.text(this.font, "x", closeX, currentY + (itemHeight - 8) / 2, 0xFFFF5555);
            currentX += itemWidth + horizontalPadding;
        }
    }

    private void renderSubmenuBackground(GuiGraphicsExtractor context) {
        int panelWidth = 260;
        int panelHeight = 100;
        int panelX = (this.width - panelWidth) / 2;
        int panelY = 100;

        // background for submenu
        context.fill(panelX - 1, panelY - 1, panelX + panelWidth + 1, panelY + panelHeight + 1, black);
        context.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, darkTranslucentGray);
    }

    private void renderSubmenu(GuiGraphicsExtractor context) {
        if (selectedConfig != null) {
            radiusSizeBox.setX(this.width / 2 - 120); radiusSizeBox.setY(125);
            minYBox.setX(this.width / 2 + 20); minYBox.setY(125);
            maxYBox.setX(this.width / 2 + 70); maxYBox.setY(125);

            context.centeredText(this.font, Component.literal("Editing: " + selectedConfig.block.getName().getString()), this.width / 2, 210, 0xFFFFFF55);
            context.centeredText(this.font, Component.literal("Radius:"), this.width / 2 - 60, 110, white);
            context.centeredText(this.font, Component.literal("Min Y  /  Max Y:"), this.width / 2 + 65, 110, white);

            drawLinesCheckbox.setX(this.width / 2 - 60);
            drawLinesCheckbox.setY(160);
        }
    }

    @Override
    public void init() {
        super.init();
        this.clearWidgets();
        blockRenderToggles.clear();

        createInputs();
        createButtons();

        if (selectedConfig != null) {
            radiusSizeBox.setValue(selectedConfig.radius);
            minYBox.setValue(selectedConfig.minY);
            maxYBox.setValue(selectedConfig.maxY);

            this.removeWidget(drawLinesCheckbox);
            drawLinesCheckbox = guiUtils.createCheckbox(this, "Draw Lines to Block (beta)", this.width / 2 - 60, 160, selectedConfig.drawTracer, (checkbox, selected) -> {
                if (selectedConfig != null) {
                    selectedConfig.drawTracer = selected;
                }
            });
            this.addRenderableWidget(drawLinesCheckbox);
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.centeredText(this.font, Component.literal("Block Finder"), this.width / 2, 10, white);

        renderActivePool(context, mouseX, mouseY);

        blockDropdown.setContext(context);
        Block dropdownBlock = blockDropdown.getSelectedBlock();
        if (dropdownBlock != null) { // prevent duplicate
            boolean exists = activePool.stream().anyMatch(config -> config.block == dropdownBlock);
            if (!exists) {
                activePool.add(new blockConfig(dropdownBlock));
            }
            blockDropdown.setSelectedBlock(null); // reset for next
        }

        boolean usingSubmenu = selectedConfig != null;

        radiusSizeBox.setVisible(usingSubmenu); // seen in submenu
        minYBox.setVisible(usingSubmenu);
        maxYBox.setVisible(usingSubmenu);
        
        if (drawLinesCheckbox != null) {
            drawLinesCheckbox.visible = usingSubmenu;
        }
        
        // these are hidden when submenu opens
        if (submitButton != null) {
            submitButton.visible = !usingSubmenu;
        }
        if (clearButton != null) {
            clearButton.visible = !usingSubmenu;
        }

        renderSubmenu(context);
        blockDropdown.handleMouseDrag(mouseY);

        super.extractRenderState(context, mouseX, mouseY, delta);

        if (usingSubmenu) {
            context.nextStratum();
            renderSubmenuBackground(context);

            context.nextStratum(); // z-index
            radiusSizeBox.extractRenderState(context, mouseX, mouseY, delta);
            minYBox.extractRenderState(context, mouseX, mouseY, delta);
            maxYBox.extractRenderState(context, mouseX, mouseY, delta);
            drawLinesCheckbox.extractRenderState(context, mouseX, mouseY, delta);
            renderSubmenu(context);
        }

        if (blockDropdown != null) {
            context.nextStratum();
            blockDropdown.extractWidgetRenderState(context, mouseX, mouseY, delta);
            blockDropdown.getSearchBox().extractRenderState(context, mouseX, mouseY, delta); // on top
        }
    }
}