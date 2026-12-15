package com.glchd.playeresp;

import com.glchd.playeresp.ui.HudPanel;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

public class PlayerEspClient implements ClientModInitializer {
   private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("playeresp", "esp"));
   public static final KeyMapping OPEN_MENU = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.toggle", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, CATEGORY));
   public static final KeyMapping TOGGLE_HOSTILE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.hostile", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, CATEGORY));
   public static final KeyMapping TOGGLE_PASSIVE = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.passive", InputConstants.Type.KEYBOARD, InputConstants.KEY_P, CATEGORY));
   public static final KeyMapping TOGGLE_NEUTRAL = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.neutral", InputConstants.Type.KEYBOARD, InputConstants.KEY_N, CATEGORY));
   public static final KeyMapping TOGGLE_ITEMS = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.items", InputConstants.Type.KEYBOARD, InputConstants.KEY_I, CATEGORY));
   public static final KeyMapping TOGGLE_ALL = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.playeresp.master", InputConstants.Type.KEYBOARD, InputConstants.UNKNOWN.getValue(), CATEGORY));

   @Override
   public void onInitializeClient() {
      PespConfig.load();
      System.out.println("[Player and Item ESP] Loaded - Y menu, H/P/N/I category toggles");
      ClientTickEvents.END_CLIENT_TICK.register(client -> {
         if (client.gui.screen() != null) {
            // the menu handles its own keys; swallow presses made while any screen is open
            while (OPEN_MENU.consumeClick() || TOGGLE_HOSTILE.consumeClick() || TOGGLE_PASSIVE.consumeClick()
                  || TOGGLE_NEUTRAL.consumeClick() || TOGGLE_ITEMS.consumeClick() || TOGGLE_ALL.consumeClick()) {
            }
         } else {
            while (OPEN_MENU.consumeClick()) {
               if (client.player != null) {
                  client.gui.setScreen(new EspConfigScreen(null));
               }
            }
            while (TOGGLE_HOSTILE.consumeClick()) toggle(Target.HOSTILE, client);
            while (TOGGLE_PASSIVE.consumeClick()) toggle(Target.PASSIVE, client);
            while (TOGGLE_NEUTRAL.consumeClick()) toggle(Target.NEUTRAL, client);
            while (TOGGLE_ITEMS.consumeClick()) toggle(Target.ITEMS, client);
            while (TOGGLE_ALL.consumeClick()) {
               PespConfig c = PespConfig.get();
               c.enabled = !c.enabled;
               PespConfig.save();
               say(client, "Player and Item ESP: " + (c.enabled ? "ON" : "OFF"), c.enabled);
            }
         }
      });
      // Boxes, tracers and item labels are emitted every frame (not every tick) from the interpolated camera and
      // entity positions, so they move smoothly with the entity. This runs on the game thread during level
      // extraction, before the frame's gizmos are collected; the game then draws all of them in one batch.
      LevelExtractionEvents.AFTER_BLOCK_OUTLINE_EXTRACTION.register((context, hit) -> {
         Minecraft client = Minecraft.getInstance();
         if (PespConfig.get().enabled && client.player != null && client.level != null) {
            drawEsp(client, context.camera(), context.deltaTracker());
         }
      });
      // Floating name / health / distance labels; added before the status panel so the panel stays on top.
      HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("playeresp", "labels"), EspLabels::render);
      HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("playeresp", "hud"), (graphics) -> { net.minecraft.client.DeltaTracker delta = graphics.deltaTracker();
         PespConfig c = PespConfig.get();
         if (c.enabled && c.hud) {
            renderHud(graphics);
         }
      });
   }

   public static void toggle(Target t) {
      PespConfig c = PespConfig.get();
      c.set(t, !c.on(t));
      PespConfig.save();
   }

   private static void toggle(Target t, Minecraft client) {
      toggle(t);
      boolean on = PespConfig.get().on(t);
      say(client, t.label + ": " + (on ? "ON" : "OFF"), on);
   }

   private static void say(Minecraft client, String msg, boolean on) {
      if (client.player != null) {
         client.gui.hud.setOverlayMessage(Component.literal(msg).withStyle(on ? ChatFormatting.GREEN : ChatFormatting.GRAY), false);
      }
   }

   /** Reused every frame so drawing does not allocate a list per frame. */
   private static final List<ItemEntity> ITEMS = new ArrayList<>();
   private static final List<Entity> BOX_ENTS = new ArrayList<>();
   private static double sortX, sortY, sortZ;
   private static final java.util.Comparator<ItemEntity> BY_DISTANCE = (a, b) -> Double.compare(
      a.distanceToSqr(sortX, sortY, sortZ), b.distanceToSqr(sortX, sortY, sortZ));

   private static void drawEsp(Minecraft mc, Camera camera, DeltaTracker delta) {
      LocalPlayer self = mc.player;
      ClientLevel level = mc.level;
      if (self == null || level == null) return;
      PespConfig c = PespConfig.get();
      int tracer = 0xFF000000 | (c.tracerColor & 0xFFFFFF);
      double r2 = c.radius * c.radius;
      // Tracers start a little in front of the (interpolated) eye on the view axis, i.e. at the crosshair.
      Vec3 cam = camera.position();
      Vector3fc fwd = camera.forwardVector();
      Vec3 origin = new Vec3(cam.x + fwd.x() * 0.25, cam.y + fwd.y() * 0.25, cam.z + fwd.z() * 0.25);
      boolean items = c.items;
      boolean clusterBoxes = c.tagStacking && c.stackCountOnBox;
      ITEMS.clear();
      BOX_ENTS.clear();

      for (Entity entity : level.entitiesForRendering()) {
         if (entity == self || entity == mc.getCameraEntity() || !entity.isAlive()) continue;
         boolean inRange = self.distanceToSqr(entity) <= r2;
         if (!inRange && (c.rangeLimitsEntities || entity instanceof ItemEntity)) continue;

         if (entity instanceof Player) {
            if (!c.players) continue;
            if (clusterBoxes) {
               BOX_ENTS.add(entity);
               continue;
            }
            AABB box = lerpBox(entity, partialTick(level, delta, entity), 0.0);
            Gizmos.cuboid(box, GizmoStyle.stroke(0xFF000000 | c.playerColor, c.playerBoxWidth)).setAlwaysOnTop();
            if (c.playerTracers) {
               Gizmos.line(origin, box.getCenter(), tracer, c.tracerWidth).setAlwaysOnTop();
            }
         } else if (entity instanceof Mob) {
            Target t = trackedMob(entity, c);
            if (t == null) continue;
            if (clusterBoxes) {
               BOX_ENTS.add(entity);
               continue;
            }
            AABB box = lerpBox(entity, partialTick(level, delta, entity), 0.0);
            int col = 0xFF000000 | c.color(t);
            Gizmos.cuboid(box, GizmoStyle.stroke(col, c.mobBoxWidth)).setAlwaysOnTop();
            if (c.mobTracers) {
               Gizmos.line(origin, box.getCenter(), (col & 0xFFFFFF) | 0xAA000000, Math.max(0.5F, c.tracerWidth - 0.5F)).setAlwaysOnTop();
            }
         } else if (items && entity instanceof ItemEntity item && matchesItemFilter(item.getItem())) {
            ITEMS.add(item);
         }
      }

      if (clusterBoxes && !BOX_ENTS.isEmpty()) {
         drawClusteredBoxes(level, delta, origin, tracer, c);
         BOX_ENTS.clear();
      }

      if (!ITEMS.isEmpty()) {
         // Closest first, and cap how many are drawn so item farms don't tank FPS.
         sortX = self.getX();
         sortY = self.getY();
         sortZ = self.getZ();
         ITEMS.sort(BY_DISTANCE);
         int n = Math.min(ITEMS.size(), c.maxItemsDrawn);
         if (clusterBoxes && c.stackItems) {
            drawClusteredItems(level, delta, origin, c, n);
         } else {
            for (int i = 0; i < n; i++) {
               ItemEntity item = ITEMS.get(i);
               drawItem(self, item, lerpBox(item, partialTick(level, delta, item), 0.05), origin, c);
            }
         }
         ITEMS.clear();
      }
   }

   /** Individual boxes for every entity, plus one outline and one tracer for each stacked group. */
   private static void drawClusteredBoxes(ClientLevel level, DeltaTracker delta, Vec3 origin, int playerTracer, PespConfig c) {
      int n = BOX_ENTS.size();
      int[] parent = new int[n];
      for (int i = 0; i < n; i++) parent[i] = i;
      double dMax2 = (double) c.clusterDistance * (double) c.clusterDistance;
      for (int i = 0; i < n; i++) {
         Entity a = BOX_ENTS.get(i);
         if (!TagStack.canStack(a, c)) continue;
         for (int j = i + 1; j < n; j++) {
            Entity b = BOX_ENTS.get(j);
            if (!TagStack.same(a, b, c)) continue;
            if (a.distanceToSqr(b) <= dMax2) TagStack.union(parent, i, j);
         }
      }
      boolean[] seen = new boolean[n];
      for (int i = 0; i < n; i++) {
         int r = TagStack.find(parent, i);
         if (seen[r]) continue;
         seen[r] = true;
         AABB union = null;
         int size = 0;
         Entity sample = null;
         for (int j = 0; j < n; j++) {
            if (TagStack.find(parent, j) != r) continue;
            Entity e = BOX_ENTS.get(j);
            AABB box = lerpBox(e, partialTick(level, delta, e), 0.0);
            boolean player = e instanceof Player;
            int col = 0xFF000000 | (player ? c.playerColor : c.color(trackedMob(e, c) == null ? Target.HOSTILE : trackedMob(e, c)));
            float width = player ? c.playerBoxWidth : c.mobBoxWidth;
            Gizmos.cuboid(box, GizmoStyle.stroke(col, width)).setAlwaysOnTop();
            union = union == null ? box : union.minmax(box);
            size++;
            if (sample == null) sample = e;
         }
         if (sample == null || union == null) continue;
         boolean player = sample instanceof Player;
         boolean tracers = player ? c.playerTracers : c.mobTracers;
         int col = 0xFF000000 | (player ? c.playerColor : c.color(trackedMob(sample, c) == null ? Target.HOSTILE : trackedMob(sample, c)));
         if (size >= c.minStackCount) {
            Gizmos.cuboid(union.inflate(0.12), GizmoStyle.stroke(col, (player ? c.playerBoxWidth : c.mobBoxWidth) + 0.5f)).setAlwaysOnTop();
            if (tracers) {
               Gizmos.line(origin, union.getCenter(), (col & 0xFFFFFF) | 0xAA000000, c.tracerWidth).setAlwaysOnTop();
            }
         } else if (tracers) {
            Gizmos.line(origin, union.getCenter(), player ? playerTracer : ((col & 0xFFFFFF) | 0xAA000000),
               player ? c.tracerWidth : Math.max(0.5F, c.tracerWidth - 0.5F)).setAlwaysOnTop();
         }
      }
   }

   private static void drawClusteredItems(ClientLevel level, DeltaTracker delta, Vec3 origin, PespConfig c, int cap) {
      int n = Math.min(ITEMS.size(), cap);
      int[] parent = new int[n];
      for (int i = 0; i < n; i++) parent[i] = i;
      double dMax2 = (double) c.clusterDistance * (double) c.clusterDistance;
      for (int i = 0; i < n; i++) {
         ItemEntity a = ITEMS.get(i);
         for (int j = i + 1; j < n; j++) {
            ItemEntity b = ITEMS.get(j);
            if (!TagStack.same(a, b, c)) continue;
            if (a.distanceToSqr(b) <= dMax2) TagStack.union(parent, i, j);
         }
      }
      boolean[] seen = new boolean[n];
      for (int i = 0; i < n; i++) {
         int r = TagStack.find(parent, i);
         if (seen[r]) continue;
         seen[r] = true;
         AABB union = null;
         int size = 0;
         ItemEntity sample = null;
         for (int j = 0; j < n; j++) {
            if (TagStack.find(parent, j) != r) continue;
            ItemEntity item = ITEMS.get(j);
            AABB box = lerpBox(item, partialTick(level, delta, item), 0.05);
            Gizmos.cuboid(box, GizmoStyle.stroke(itemColor(item.getItem()), 1.5F)).setAlwaysOnTop();
            union = union == null ? box : union.minmax(box);
            size++;
            if (sample == null) sample = item;
         }
         if (sample == null || union == null) continue;
         int color = itemColor(sample.getItem());
         if (size >= c.minStackCount) {
            Gizmos.cuboid(union.inflate(0.08), GizmoStyle.stroke(color, 2.0F)).setAlwaysOnTop();
            if (c.itemTracers) {
               Gizmos.line(origin, union.getCenter(), (color & 0x00FFFFFF) | 0xAA000000, 1.0F).setAlwaysOnTop();
            }
         } else if (c.itemTracers) {
            Gizmos.line(origin, union.getCenter(), (color & 0x00FFFFFF) | 0xAA000000, 1.0F).setAlwaysOnTop();
         }
      }
   }

   /** The partial tick the game used to place this entity this frame. */
   private static float partialTick(ClientLevel level, DeltaTracker delta, Entity e) {
      return delta.getGameTimeDeltaPartialTick(!level.tickRateManager().isEntityFrozen(e));
   }

   /** The entity's bounding box at its render-interpolated position (where the game draws it this frame). */
   private static AABB lerpBox(Entity e, float pt, double inflate) {
      AABB bb = e.getBoundingBox();
      double dx = Mth.lerp(pt, e.xOld, e.getX()) - e.getX();
      double dy = Mth.lerp(pt, e.yOld, e.getY()) - e.getY();
      double dz = Mth.lerp(pt, e.zOld, e.getZ()) - e.getZ();
      return new AABB(bb.minX + dx - inflate, bb.minY + dy - inflate, bb.minZ + dz - inflate,
         bb.maxX + dx + inflate, bb.maxY + dy + inflate, bb.maxZ + dz + inflate);
   }

   private static void drawItem(LocalPlayer self, ItemEntity item, AABB box, Vec3 origin, PespConfig c) {
      ItemStack stack = item.getItem();
      int color = itemColor(stack);
      Gizmos.cuboid(box, GizmoStyle.stroke(color, 1.5F)).setAlwaysOnTop();
      if (c.itemTracers) {
         Gizmos.line(origin, box.getCenter(), (color & 0x00FFFFFF) | 0xAA000000, 1.0F).setAlwaysOnTop();
      }
      // item labels are drawn on the HUD by EspLabels (dark rounded card, readable at any distance)
   }

   /** Rarity-based color: common = item color, uncommon yellow, rare aqua, epic magenta; enchanted commons light purple. */
   public static int itemColor(ItemStack stack) {
      PespConfig c = PespConfig.get();
      int base = 0xFF000000 | c.itemColor;
      if (!c.itemColorByRarity) return base;
      Rarity rarity = stack.getRarity();
      if (rarity == Rarity.COMMON && stack.isEnchanted()) return 0xFFFF77FF;
      return switch (rarity) {
         case UNCOMMON -> 0xFFFFFF55;
         case RARE -> 0xFF55FFFF;
         case EPIC -> 0xFFFF55FF;
         default -> base;
      };
   }

   public static boolean isRare(ItemStack stack) {
      return stack.getRarity() != Rarity.COMMON || stack.isEnchanted();
   }

   public static boolean matchesItemFilter(ItemStack stack) {
      if (stack.isEmpty()) return false;
      PespConfig c = PespConfig.get();
      if (c.itemRareOnly && !isRare(stack)) return false;
      String f = c.itemFilter.trim();
      if (f.isEmpty()) return true;
      String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().toLowerCase(Locale.ROOT);
      String name = stack.getHoverName().getString().toLowerCase(Locale.ROOT);
      for (String part : f.toLowerCase(Locale.ROOT).split(",")) {
         String p = part.trim();
         if (!p.isEmpty() && (id.contains(p) || name.contains(p))) return true;
      }
      return false;
   }

   /** Which mob group an entity's type belongs to (null for non-mobs). */
   public static Target mobTarget(Entity entity) {
      if (!(entity instanceof Mob)) return null;
      MobTypes.Entry e = MobTypes.get(entity.getType());
      return e != null ? e.group() : Target.PASSIVE;
   }

   /**
    * The group (for its colour) when this mob should be highlighted, else null. Only picked mob types are highlighted,
    * plus, with "Mobs targeting you" on, any mob currently targeting you (drawn in the hostile colour).
    */
   public static Target trackedMob(Entity entity, PespConfig c) {
      if (!(entity instanceof Mob mob)) return null;
      if (c.mobOn(entity.getType())) return mobTarget(entity);
      Minecraft mc = Minecraft.getInstance();
      if (c.mobsTargetingMe && mc.player != null && mob.getTarget() == mc.player) return Target.HOSTILE;
      return null;
   }

   private static void renderHud(GuiGraphicsExtractor graphics) {
      Minecraft mc = Minecraft.getInstance();
      if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;
      PespConfig c = PespConfig.get();
      List<HudPanel.Line> lines = new ArrayList<>();
      lines.add(HudPanel.Line.title("Player and Item ESP"));
      if (c.hudKeys) {
         lines.add(HudPanel.Line.of("[" + key(OPEN_MENU) + "] Menu", 0xFF8D8DA3));
      }
      hudLine(lines, c, Target.PLAYERS, null);
      hudLine(lines, c, Target.HOSTILE, TOGGLE_HOSTILE);
      hudLine(lines, c, Target.PASSIVE, TOGGLE_PASSIVE);
      hudLine(lines, c, Target.NEUTRAL, TOGGLE_NEUTRAL);
      hudLine(lines, c, Target.ITEMS, TOGGLE_ITEMS);
      if (c.hudCounts) {
         int[] counts = countNearby(mc.player);
         lines.add(HudPanel.Line.of("Radius " + (int) c.radius + "m", 0xFF8D8DA3));
         lines.add(HudPanel.Line.of("Players nearby: " + counts[0], 0xFF000000 | c.playerColor));
         lines.add(HudPanel.Line.of("Selected mobs: " + counts[1], 0xFF000000 | c.hostileColor));
         if (c.items) {
            String extra = c.itemFilter.isBlank() ? "" : " (" + c.itemFilter.trim() + ")";
            lines.add(HudPanel.Line.of("Items: " + counts[2] + " stacks / " + counts[3] + extra, 0xFF000000 | c.itemColor));
         }
      }
      int w = HudPanel.width(mc.font, lines), h = HudPanel.height(mc.font, lines);
      int gw = graphics.guiWidth(), gh = graphics.guiHeight();
      int x = switch (c.hudCorner) { case TOP_LEFT, BOTTOM_LEFT -> 6; default -> gw - w - 6; };
      int y = switch (c.hudCorner) { case TOP_LEFT, TOP_RIGHT -> 6; default -> gh - h - 40; };
      HudPanel.draw(graphics, mc.font, x, y, lines, 0xFF4F8CFF, c.hudOpacity);
   }

   private static String key(KeyMapping k) {
      return k.getTranslatedKeyMessage().getString();
   }

   private static void hudLine(List<HudPanel.Line> lines, PespConfig c, Target t, KeyMapping key) {
      boolean on = c.on(t);
      String prefix = key == null || !c.hudKeys ? "" : "[" + key(key) + "] ";
      String state = on ? "ON" : "OFF";
      if (on && t != Target.PLAYERS && t != Target.ITEMS) {
         int[] n = c.groupCount(t);
         if (n[0] < n[1]) state = n[0] + "/" + n[1]; // only some mobs of this group are picked
      }
      lines.add(HudPanel.Line.of(prefix + t.label + ": " + state, on ? 0xFF000000 | c.color(t) : 0xFF6C6C84));
   }

   /** @return {players, selected mobs, item stacks, total item count} within radius. */
   public static int[] countNearby(LocalPlayer self) {
      int[] out = new int[4];
      if (!(self.level() instanceof ClientLevel level)) return out;
      PespConfig c = PespConfig.get();
      double r2 = c.radius * c.radius;
      for (Entity e : level.entitiesForRendering()) {
         if (e == self || !e.isAlive() || self.distanceToSqr(e) > r2) continue;
         if (e instanceof Player) out[0]++;
         else if (e instanceof Mob) {
            if (trackedMob(e, c) != null) out[1]++;
         } else if (e instanceof ItemEntity item && c.items && matchesItemFilter(item.getItem())) {
            out[2]++;
            out[3] += item.getItem().getCount();
         }
      }
      return out;
   }

   public enum Target {
      PLAYERS("Players"),
      HOSTILE("Hostile"),
      PASSIVE("Passive"),
      NEUTRAL("Neutral"),
      ITEMS("Items");

      public final String label;

      Target(String label) {
         this.label = label;
      }
   }
}
