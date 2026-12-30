package dev.glchd.movingfloors.client;
import dev.glchd.movingfloors.client.ui.ThemedScreen;
import dev.glchd.movingfloors.core.Config;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class SettingsScreen extends ThemedScreen {
 private boolean confirmReset;
 public SettingsScreen(Screen parent){super("Rising and Falling Floors",parent);}
 private static Config c(){return ModClient.c();}
 @Override protected String subtitle(){return "whole-playthrough survival challenge";}
 @Override protected int preferredWidth(){return 500;}
 @Override protected int preferredHeight(){return 350;}
 @Override protected void save(){ModClient.edited();ModClient.saveLocal();}
 @Override protected boolean isOpenKey(KeyEvent e){return ModClient.SETTINGS!=null&&ModClient.SETTINGS.matches(e);}
 @Override protected void build(){
  Section s=section("Challenge");
  note(s,"Marked patches of terrain briefly lift and lower players and mobs in a wave pattern, with warnings before each wave.");
  info(s,"Status",()->!ModClient.connected?"Join a world with this mod":c().enabled?"Running":c().completed?"Completed":"Stopped");
  toggle(s,"Run challenge",()->c().enabled,v->ModClient.setActive(v),"Start, pause, or resume this challenge in the current world.");
  buttons(s,new String[]{"Reset challenge"},new Runnable[]{()->{
    if(confirmReset){confirmReset=false;ModClient.resetRun();}
    else confirmReset=true;
   }},new String[]{"Click twice to stop the challenge and reset its time and kill count."});
  info(s,"Reset",()->confirmReset?"Click Reset challenge again to confirm":"");
  Section f=section("Challenge settings");
slider(f, "Time between waves", 4, 60, 1, () -> c().interval, v -> c().interval = (int) Math.round(v), "s", null);
slider(f, "Warning before each wave", 1, 3, 1, () -> c().warning, v -> c().warning = (int) Math.round(v), "s", null);
slider(f, "Wave radius", 4, 32, 1, () -> c().radius, v -> c().radius = (int) Math.round(v), " blocks", null);
slider(f, "Lift strength", 25, 250, 5, () -> c().lift, v -> c().lift = (int) Math.round(v), "%", null);
slider(f, "Terrain patch size", 2, 8, 1, () -> c().patchSize, v -> c().patchSize = (int) Math.round(v), " blocks", null);
toggle(f, "Affect hostile mobs", () -> c().affectHostile, v -> c().affectHostile = v, null);
toggle(f, "Affect animals and villagers", () -> c().affectPassive, v -> c().affectPassive = v, null);
toggle(f, "Sneaking anchors you", () -> c().sneakAnchor, v -> c().sneakAnchor = v, "Sneaking keeps you stable unless lift strength is above 150%.");
toggle(f, "Prevent fall damage from waves", () -> c().safeLanding, v -> c().safeLanding = v, null);
toggle(f, "Temporarily change patches of natural ground", () -> c().showTerrain, v -> c().showTerrain = v, null);
color(f, "Sinking floor color", () -> c().fallingColor, v -> c().fallingColor = v, 0xFF6685, null);
color(f, "Effect color", () -> c().effectColor, v -> c().effectColor = v, 0xB18CFF, "Color of this challenge's main particle effects.");
Section g=section("General rules");
slider(g, "Challenge intensity", 25, 300, 5, () -> c().intensity, v -> c().intensity = (int) Math.round(v), "%", "Increases the strength or frequency of the challenge.");
slider(g, "Starting grace period", 0, 60, 1, () -> c().grace, v -> c().grace = (int) Math.round(v), "s", null);
toggle(g, "Harder in Nether and End", () -> c().dimensionScaling, v -> c().dimensionScaling = v, "Intensity is 25% higher in the Nether and 50% higher in the End.");
toggle(g, "End when Ender Dragon is defeated", () -> c().stopAtDragon, v -> c().stopAtDragon = v, null);
toggle(g, "Affect creative players", () -> c().affectCreative, v -> c().affectCreative = v, null);
toggle(g, "Show challenge particles", () -> c().particles, v -> c().particles = v, null);
toggle(g, "Challenge sounds", () -> c().sounds, v -> c().sounds = v, null);
Section h=section("HUD");
toggle(h, "Show HUD", () -> ModClient.local.hudEnabled, v -> ModClient.local.hudEnabled = v, null);
toggle(h, "Show title", () -> ModClient.local.showTitle, v -> ModClient.local.showTitle = v, null);
toggle(h, "Show time and kills", () -> ModClient.local.showStats, v -> ModClient.local.showStats = v, null);
segmented(h, "Position", new String[] {"Top-Left", "Top-Right", "Bottom-Left", "Bottom-Right"}, () -> ModClient.local.corner, v -> ModClient.local.corner = v, null);
slider(h, "X offset", 0, 300, 1, () -> ModClient.local.offsetX, v -> ModClient.local.offsetX = (int) Math.round(v), "px", null);
slider(h, "Y offset", 0, 300, 1, () -> ModClient.local.offsetY, v -> ModClient.local.offsetY = (int) Math.round(v), "px", null);
slider(h, "Scale", 0.5, 3, 0.05, () -> ModClient.local.scale, v -> ModClient.local.scale = Math.round(v * 100) / 100.0, "x", null);
slider(h, "Background opacity", 0, 100, 1, () -> ModClient.local.bgOpacity, v -> ModClient.local.bgOpacity = (int) Math.round(v), "%", null);
color(h, "Accent color", () -> ModClient.local.accentColor, v -> ModClient.local.accentColor = v, 0xB18CFF, null);
color(h, "Text color", () -> ModClient.local.textColor, v -> ModClient.local.textColor = v, 0xF2F7FF, null);
color(h, "Background color", () -> ModClient.local.bgColor, v -> ModClient.local.bgColor = v, 0x101016, null);
keyInfo(h,"Open settings",ModClient.SETTINGS);
 }
}
