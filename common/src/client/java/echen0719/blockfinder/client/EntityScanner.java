package echen0719.blockfinder.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Tracks nearby entities every tick. Added to Block Finder (No Cheats) as an unofficial extension. */
public class EntityScanner {
    private static final Minecraft client = Minecraft.getInstance();

    // search id -> entities currently found
    public static final Map<String, List<Entity>> foundEntities = new ConcurrentHashMap<>();

    public enum EntityFilter {
        ALL, HOSTILE, PASSIVE, VILLAGER, PLAYER, BOSS, ITEM, PROJECTILE;

        public String label() {
            String s = name().toLowerCase();
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }

        public EntityFilter next() {
            EntityFilter[] all = values();
            return all[(ordinal() + 1) % all.length];
        }
    }

    public static class EntitySearch {
        public EntityFilter filter = EntityFilter.ALL;
        public int radius = 32;
        public boolean enabled = true;
        public Object[] color = new Object[]{0, 255, 255, 0.6f};
        public boolean drawTracer = false;
        public boolean showDistance = true;
        public String nameFilter = ""; // lowercase, "contains" match
        public EntityType<?> exactType = null; // if set, only this exact entity type (overrides the group filter)
    }

    // keeps insertion order is not needed; ids are "es0", "es1", ...
    public static final Map<String, EntitySearch> activeSearches = new ConcurrentHashMap<>();
    private static int nextId = 0;

    public static String addSearch(EntitySearch search) {
        String id = "es" + (nextId++);
        activeSearches.put(id, search);
        return id;
    }

    public static void removeSearch(String id) {
        activeSearches.remove(id);
        foundEntities.remove(id);
    }

    public static void clearAll() {
        activeSearches.clear();
        foundEntities.clear();
    }

    /** Call once per client tick. */
    public static void tick() {
        if (client.level == null || client.player == null) {
            foundEntities.clear();
            return;
        }
        if (activeSearches.isEmpty()) return;

        for (Map.Entry<String, EntitySearch> entry : activeSearches.entrySet()) {
            EntitySearch search = entry.getValue();
            if (!search.enabled) continue;

            List<Entity> result = new CopyOnWriteArrayList<>();
            AABB box = client.player.getBoundingBox().inflate(search.radius);
            for (Entity e : client.level.getEntities(client.player, box, entity -> entity.isAlive())) {
                if (e == client.player) continue;
                if (distanceTo(e) > search.radius) continue;
                if (!matches(e, search)) continue;
                result.add(e);
            }
            foundEntities.put(entry.getKey(), result);
        }
    }

    private static boolean matches(Entity e, EntitySearch s) {
        if (!s.nameFilter.isEmpty() && !e.getName().getString().toLowerCase().contains(s.nameFilter)) {
            return false;
        }
        EntityType<?> type = e.getType();
        if (s.exactType != null) {
            return type == s.exactType;
        }
        switch (s.filter) {
            case HOSTILE:    return type.getCategory() == MobCategory.MONSTER;
            case PASSIVE:    return e instanceof LivingEntity && !(e instanceof Player)
                                    && type.getCategory() != MobCategory.MONSTER
                                    && type.getCategory() != MobCategory.MISC;
            case VILLAGER:   return e instanceof AbstractVillager;
            case PLAYER:     return e instanceof Player;
            case BOSS:       return e instanceof EnderDragon || e instanceof WitherBoss;
            case ITEM:       return e instanceof ItemEntity;
            case PROJECTILE: return e instanceof Projectile;
            case ALL:
            default:         return true;
        }
    }

    /** Short readable label for a search, e.g. "Creeper" or "Hostile". */
    public static String describe(EntitySearch s) {
        String what = s.filter.label();
        if (s.exactType != null) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(s.exactType).getPath();
            StringBuilder out = new StringBuilder();
            for (String part : id.split("_")) {
                if (part.isEmpty()) continue;
                if (out.length() > 0) out.append(' ');
                out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
            what = out.toString();
        }
        if (!s.nameFilter.isEmpty()) what += " \"" + s.nameFilter + "\"";
        return what;
    }

    public static double distanceTo(Entity e) {
        if (client.player == null) return 0;
        return client.player.distanceTo(e);
    }
}
