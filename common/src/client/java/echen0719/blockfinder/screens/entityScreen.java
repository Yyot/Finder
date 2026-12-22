package echen0719.blockfinder.screens;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;

import echen0719.blockfinder.client.ClientHooks;
import echen0719.blockfinder.client.EntityScanner;
import echen0719.blockfinder.utils.colorUtils;
import echen0719.blockfinder.utils.guiUtils;

/** Screen for adding live entity searches. Opened from the main Block Finder menu. */
public class entityScreen extends Screen {
    private static final String[] COLOR_NAMES = {"Cyan", "Red", "Yellow", "Green", "Magenta", "White"};
    private static final int[][] COLORS = {
        {0, 255, 255}, {255, 0, 0}, {255, 255, 0}, {0, 255, 0}, {255, 0, 255}, {255, 255, 255}
    };

    // kept between init() calls so typed text and choices survive a rebuild
    private static EntityScanner.EntityFilter filter = EntityScanner.EntityFilter.HOSTILE;
    private static EntityType<?> chosenType = null;
    private static int colorIndex = 0;
    private static boolean tracer = false;
    private static boolean showDistance = true;
    private static String radiusText = "32";
    private static String nameText = "";

    private final Screen parent;
    private entityDropdown typeDropdown;
    private EditBox radiusBox;
    private EditBox nameBox;

    public entityScreen(Screen parent) {
        super(Component.literal("Entity Finder"));
        this.parent = parent;
    }

    @Override
    public void init() {
        super.init();
        if (typeDropdown != null) {
            chosenType = typeDropdown.getSelectedType(); // keep the pick across rebuilds
        }
        this.clearWidgets();

        int x = this.width / 2 - 100;

        this.addRenderableWidget(guiUtils.createButton(this, "Group: " + filter.label(), x, 24, 200, 20, b -> {
            filter = filter.next();
            this.init();
        }));

        typeDropdown = new entityDropdown(this, x, 46, 200, 20, "Specific type (optional)");
        typeDropdown.setSelectedType(chosenType);
        this.addRenderableWidget(typeDropdown.getSearchBox());

        radiusBox = guiUtils.createInputBox(this, x, 68, 200, 20, "Radius (blocks)");
        radiusBox.setValue(radiusText);
        radiusBox.setResponder(v -> radiusText = v);
        this.addRenderableWidget(radiusBox);

        nameBox = guiUtils.createInputBox(this, x, 90, 200, 20, "Name contains (optional)");
        nameBox.setValue(nameText);
        nameBox.setResponder(v -> nameText = v);
        this.addRenderableWidget(nameBox);

        this.addRenderableWidget(guiUtils.createButton(this, "Color: " + COLOR_NAMES[colorIndex], x, 112, 200, 20, b -> {
            colorIndex = (colorIndex + 1) % COLORS.length;
            this.init();
        }));

        this.addRenderableWidget(guiUtils.createCheckbox(this, "Draw lines to entities", x, 136, tracer,
            (checkbox, selected) -> tracer = selected));
        this.addRenderableWidget(guiUtils.createCheckbox(this, "Show distance", x, 158, showDistance,
            (checkbox, selected) -> showDistance = selected));

        this.addRenderableWidget(guiUtils.createButton(this, "Track", x, 182, 98, 20, b -> {
            EntityScanner.EntitySearch search = new EntityScanner.EntitySearch();
            search.filter = filter;
            search.exactType = typeDropdown.getSelectedType();
            try {
                search.radius = Math.max(1, Math.min(256, Integer.parseInt(radiusText.trim())));
            } catch (NumberFormatException e) {
                search.radius = 32;
            }
            int[] c = COLORS[colorIndex];
            search.color = new Object[]{c[0], c[1], c[2], 0.8f};
            search.drawTracer = tracer;
            search.showDistance = showDistance;
            search.nameFilter = nameText.trim().toLowerCase();
            EntityScanner.addSearch(search);
            ClientHooks.showHUD(); // makes sure the HUD list is registered
            Minecraft.getInstance().setScreenAndShow(parent); // back to the main menu, where it now shows in the list
        }));

        this.addRenderableWidget(guiUtils.createButton(this, "Clear all", x + 102, 182, 98, 20, b -> {
            EntityScanner.clearAll();
            this.init();
        }));

        this.addRenderableWidget(guiUtils.createButton(this, "Reset type", x + 140, 46, 60, 20, b -> {
            typeDropdown.clearSelection();
            chosenType = null;
            this.init();
        }));

        // one remove button per active search
        int y = 226;
        for (Map.Entry<String, EntityScanner.EntitySearch> entry : EntityScanner.activeSearches.entrySet()) {
            String id = entry.getKey();
            this.addRenderableWidget(guiUtils.createButton(this, "x", x + 180, y - 2, 20, 18, b -> {
                EntityScanner.removeSearch(id);
                this.init();
            }));
            y += 22;
            if (y > this.height - 50) break;
        }

        this.addRenderableWidget(guiUtils.createButton(this, "Done", this.width / 2 - 50, this.height - 30, 100, 20,
            b -> Minecraft.getInstance().setScreenAndShow(parent)));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (event.button() == 1 && typeDropdown != null && typeDropdown.onItemClick(event.x(), event.y())) {
            return true;
        }
        return super.mouseClicked(event, isDoubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (typeDropdown != null) {
            typeDropdown.handleMouseRelease();
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (typeDropdown != null) {
            typeDropdown.handleScroll(mouseX, mouseY, scrollY);
        }
        return true;
    }

    private static String describe(EntityScanner.EntitySearch s) {
        return EntityScanner.describe(s) + " " + s.radius + "m";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.centeredText(this.font, Component.literal("Entity Finder"), this.width / 2, 8, 0xFFFFFFFF);
        context.text(this.font, "Active searches:", this.width / 2 - 100, 212, 0xFFFFFFFF);

        int x = this.width / 2 - 100;
        int y = 226;
        for (EntityScanner.EntitySearch s : EntityScanner.activeSearches.values()) {
            context.fill(x, y + 1, x + 8, y + 9, colorUtils.arrayToInt(s.color));
            context.text(this.font, describe(s), x + 14, y + 1, 0xFFFFFFFF);
            y += 22;
            if (y > this.height - 50) break;
        }
        super.extractRenderState(context, mouseX, mouseY, delta);

        // drawn last so the open list sits on top of the other widgets
        if (typeDropdown != null) {
            typeDropdown.extractWidgetRenderState(context, mouseX, mouseY, delta);
            double mouseY = Minecraft.getInstance().mouseHandler.getScaledYPos(Minecraft.getInstance().getWindow());
            typeDropdown.handleMouseDrag(mouseY);
        }
    }
}
