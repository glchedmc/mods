package dev.glchd.movinglight.client;
import dev.glchd.movinglight.client.ui.ThemedScreen;
import dev.glchd.movinglight.core.Config;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class SettingsScreen extends ThemedScreen {
 private boolean confirmReset;
 public SettingsScreen(Screen parent){super("Moving Safe Light",parent);}
 private static Config c(){return ModClient.c();}
 @Override protected String subtitle(){return "whole-playthrough survival challenge";}
 @Override protected int preferredWidth(){return 500;}
 @Override protected int preferredHeight(){return 350;}
 @Override protected void save(){ModClient.edited();ModClient.saveLocal();}
 @Override protected boolean isOpenKey(KeyEvent e){return ModClient.SETTINGS!=null&&ModClient.SETTINGS.matches(e);}
 @Override protected void build(){
  Section s=section("Challenge");
  note(s,"A moving circle of light wanders through the world; staying outside it draws hostile mobs toward you.");
  info(s,"Status",()->!ModClient.connected?"Join a world with this mod":c().enabled?"Running":c().completed?"Completed":"Stopped");
  toggle(s,"Run challenge",()->c().enabled,v->ModClient.setActive(v),"Start, pause, or resume this challenge in the current world.");
  buttons(s,new String[]{"Reset challenge"},new Runnable[]{()->{
    if(confirmReset){confirmReset=false;ModClient.resetRun();}
    else confirmReset=true;
   }},new String[]{"Click twice to stop the challenge and reset its time and kill count."});
  info(s,"Reset",()->confirmReset?"Click Reset challenge again to confirm":"");
  Section f=section("Challenge settings");
slider(f, "Safe light radius", 3, 20, 1, () -> c().radius, v -> c().radius = (int) Math.round(v), " blocks", null);
slider(f, "Light movement speed", 0.1, 4, 0.1, () -> c().speed, v -> c().speed = Math.round(v * 100) / 100.0, " blocks/s", null);
slider(f, "Light wandering range", 6, 48, 1, () -> c().range, v -> c().range = (int) Math.round(v), " blocks", null);
slider(f, "Exposure before mobs are attracted", 0, 30, 1, () -> c().exposureSeconds, v -> c().exposureSeconds = (int) Math.round(v), "s", null);
slider(f, "Hostile mob attraction range", 8, 64, 1, () -> c().mobRadius, v -> c().mobRadius = (int) Math.round(v), " blocks", null);
slider(f, "Damage outside the light", 0.0, 10.0, 0.5, () -> c().damage, v -> c().damage = Math.round(v * 100) / 100.0, "", "Damage per second while outside. Zero disables extra damage.");
toggle(f, "Light up the center of the safe area", () -> c().actualLight, v -> c().actualLight = v, null);
toggle(f, "Safe light pushes hostile mobs away", () -> c().repel, v -> c().repel = v, null);
toggle(f, "Heal while inside the light", () -> c().healing, v -> c().healing = v, null);
color(f, "Exposed warning color", () -> c().dangerColor, v -> c().dangerColor = v, 0xFF4545, null);
color(f, "Effect color", () -> c().effectColor, v -> c().effectColor = v, 0xFFE17A, "Color of this challenge's main particle effects.");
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
color(h, "Accent color", () -> ModClient.local.accentColor, v -> ModClient.local.accentColor = v, 0xFFE17A, null);
color(h, "Text color", () -> ModClient.local.textColor, v -> ModClient.local.textColor = v, 0xF2F7FF, null);
color(h, "Background color", () -> ModClient.local.bgColor, v -> ModClient.local.bgColor = v, 0x101016, null);
keyInfo(h,"Open settings",ModClient.SETTINGS);
 }
}
