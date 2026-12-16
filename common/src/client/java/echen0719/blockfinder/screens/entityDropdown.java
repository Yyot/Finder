package echen0719.blockfinder.screens;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;

import echen0719.blockfinder.utils.guiUtils;

/** Searchable list of every entity type, modeled on searchableDropdown (which is for blocks). */
public class entityDropdown extends AbstractWidget {
    private static class Entry {
        final EntityType<?> type;
        final String name;
        Entry(EntityType<?> type, String name) {
            this.type = type;
            this.name = name;
        }
    }

    private final Screen parent;
    private EditBox searchBox;

    private int tableX, tableY, tableWidth, tableHeight;
    private final int itemHeight = 16;
    private final int maxDisplayedItems = 7;
    private final int scrollBarWidth = 7;

    private static final int white = 0xFFFFFFFF;
    private static final int lightGray = 0xFF808080;
    private static final int darkGray = 0xFF404040;
    private static final int scrollBarColor = 0xFF4A4A4A;
    private static final int scrollBarHoverColor = 0xFF8A8A8A;

    private boolean isDropdownOpen = false;
    private EntityType<?> selectedType = null;
    private String selectedName = null;

    private int scrollPos = 0;
    private int scrollMax = 0;
    private boolean isScrollDragging = false;

    private final List<Entry> allEntries = new ArrayList<>();
    private List<Entry> filtered = new ArrayList<>();

    private final Minecraft client = Minecraft.getInstance();

    public entityDropdown(Screen parent, int x, int y, int width, int height, String message) {
        super(x, y, width, height, Component.literal(message));
        this.parent = parent;

        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(); // e.g. iron_golem
            allEntries.add(new Entry(type, prettify(id)));
        }
        allEntries.sort((a, b) -> a.name.compareTo(b.name));
        filtered = new ArrayList<>(allEntries);
    }

    private static String prettify(String id) {
        StringBuilder out = new StringBuilder();
        for (String part : id.split("_")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    public EditBox getSearchBox() {
        if (searchBox == null) {
            searchBox = guiUtils.createInputBox(parent, this.getX(), this.getY(), this.getWidth(), this.getHeight(), "Search entity type...");
            searchBox.setMaxLength(40);
            searchBox.setResponder(this::changeSearchTerm);
            searchBox.setVisible(false);
        }
        return searchBox;
    }

    private void changeSearchTerm(String searchTerm) {
        if (searchTerm.isEmpty()) {
            filtered = new ArrayList<>(allEntries);
        }
        else {
            String term = searchTerm.toLowerCase();
            List<Entry> result = new ArrayList<>();
            for (Entry entry : allEntries) {
                if (entry.name.toLowerCase().contains(term)) result.add(entry);
            }
            filtered = result;
        }
        scrollPos = 0;
        recalculateDimensions();
    }

    private void recalculateDimensions() {
        tableX = this.getX();
        tableY = this.getY() + this.getHeight();
        tableWidth = this.getWidth();

        int availableHeight = parent.height - tableY - 10;
        int maximumHeight = Math.min(filtered.size(), maxDisplayedItems) * itemHeight;
        int rawHeight = Math.min(maximumHeight, availableHeight);
        tableHeight = Math.max(itemHeight, (rawHeight / itemHeight) * itemHeight);

        int maxDisplayed = tableHeight / itemHeight;
        scrollMax = Math.max(0, (filtered.size() - maxDisplayed) * itemHeight);
    }

    public EntityType<?> getSelectedType() {
        return selectedType;
    }

    public String getSelectedName() {
        return selectedName;
    }

    public void setSelectedType(EntityType<?> type) {
        selectedType = type;
        selectedName = null;
        if (type != null) {
            for (Entry entry : allEntries) {
                if (entry.type == type) selectedName = entry.name;
            }
        }
    }

    /** Called from the screen's mouseClicked (left button). Returns true if the click was used. */
    public boolean onItemClick(double mouseX, double mouseY) {
        if (mouseX >= this.getX() && mouseX <= this.getX() + this.getWidth()
                && mouseY >= this.getY() && mouseY <= this.getY() + this.getHeight()) {
            if (!isDropdownOpen) {
                isDropdownOpen = true;
                if (searchBox != null) {
                    searchBox.setVisible(true);
                    parent.setFocused(searchBox);
                    searchBox.setValue("");
                }
                recalculateDimensions();
                return true;
            }
            return false;
        }

        if (isDropdownOpen && mouseX >= tableX && mouseX <= tableX + tableWidth
                && mouseY >= tableY && mouseY <= tableY + tableHeight) {
            int[] bar = calcScrollBarAttr();
            if (bar != null && mouseX >= bar[0] && mouseX <= bar[0] + scrollBarWidth) {
                isScrollDragging = true;
                return true;
            }

            int clickedIndex = (int) ((mouseY - tableY + scrollPos) / itemHeight);
            if (clickedIndex >= 0 && clickedIndex < filtered.size()) {
                selectedType = filtered.get(clickedIndex).type;
                selectedName = filtered.get(clickedIndex).name;
            }
            closeDropdown();
            return true;
        }

        if (isDropdownOpen) { // clicked outside
            closeDropdown();
            return true;
        }
        return false;
    }

    private void closeDropdown() {
        isDropdownOpen = false;
        if (searchBox != null) {
            searchBox.setVisible(false);
            if (parent.getFocused() == searchBox) {
                parent.setFocused(null);
            }
            if (selectedName != null) {
                searchBox.setValue(selectedName);
            }
        }
    }

    /** Clears the selection (back to "any type in the chosen group"). */
    public void clearSelection() {
        selectedType = null;
        selectedName = null;
    }

    private int[] calcScrollBarAttr() {
        int totalRows = filtered.size();
        int maxDisplayed = tableHeight / itemHeight;
        if (totalRows <= maxDisplayed) return null;

        int scrollBarX = tableX + tableWidth - scrollBarWidth;
        int scrollBarHeight = Math.max(5, (int) (tableHeight * ((float) maxDisplayed / totalRows)));
        int scrollableHeight = tableHeight - scrollBarHeight;

        int scrollBarY = tableY;
        if (scrollMax > 0) {
            scrollBarY = tableY + (int) (scrollableHeight * ((float) scrollPos / scrollMax));
        }
        return new int[]{scrollBarX, scrollBarY, scrollBarHeight};
    }

    public void handleMouseDrag(double mouseY) {
        if (!isScrollDragging) return;

        int[] info = calcScrollBarAttr();
        if (info == null) return;

        int scrollableHeight = tableHeight - info[2];
        if (scrollableHeight <= 0) return;

        int relativeY = (int) (mouseY - tableY - info[2] / 2);
        relativeY = Math.max(0, Math.min(scrollableHeight, relativeY));

        scrollPos = (int) (relativeY * scrollMax / (float) scrollableHeight);
        scrollPos = Math.max(0, Math.min(scrollMax, scrollPos));
    }

    public void handleScroll(double mouseX, double mouseY, double delta) {
        if (isDropdownOpen && mouseX >= tableX && mouseX <= tableX + tableWidth
                && mouseY >= tableY && mouseY <= tableY + tableHeight) {
            scrollPos += (int) (-delta * itemHeight);
            scrollPos = Math.max(0, Math.min(scrollMax, scrollPos));
        }
    }

    public void handleMouseRelease() {
        isScrollDragging = false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor context) {
        context.fill(this.getX(), this.getY(), this.getX() + this.getWidth(), this.getY() + this.getHeight(), darkGray);

        String shown = selectedName != null ? selectedName : this.getMessage().getString();
        context.text(client.font, shown, this.getX() + 5, this.getY() + (this.getHeight() - 8) / 2, white);
        context.text(client.font, isDropdownOpen ? "▲" : "▼", this.getX() + this.getWidth() - 15, this.getY() + (this.getHeight() - 8) / 2, white);

        if (!isDropdownOpen || filtered.isEmpty()) return;

        recalculateDimensions();
        double mouseX = client.mouseHandler.getScaledXPos(client.getWindow());
        double mouseY = client.mouseHandler.getScaledYPos(client.getWindow());

        context.fill(tableX, tableY, tableX + tableWidth, tableY + tableHeight, darkGray);

        int startRow = scrollPos / itemHeight;
        int maxDisplayed = tableHeight / itemHeight;
        int visibleRows = Math.min(filtered.size() - startRow, maxDisplayed);

        for (int i = 0; i < visibleRows; i++) {
            int rowIndex = startRow + i;
            if (rowIndex >= filtered.size()) break;
            int itemY = tableY + (i * itemHeight);

            if (mouseX >= tableX && mouseX <= tableX + tableWidth - scrollBarWidth
                    && mouseY >= itemY && mouseY < itemY + itemHeight) {
                context.fill(tableX, itemY, tableX + tableWidth, itemY + itemHeight, lightGray);
            }
            context.text(client.font, filtered.get(rowIndex).name, tableX + 5, itemY + (itemHeight - 8) / 2, white);
        }

        int[] bar = calcScrollBarAttr();
        if (bar != null) {
            boolean hover = mouseX >= bar[0] && mouseX <= bar[0] + scrollBarWidth
                    && mouseY >= bar[1] && mouseY <= bar[1] + bar[2];
            context.fill(bar[0], bar[1], bar[0] + scrollBarWidth, bar[1] + bar[2], hover ? scrollBarHoverColor : scrollBarColor);
        }
    }
}
