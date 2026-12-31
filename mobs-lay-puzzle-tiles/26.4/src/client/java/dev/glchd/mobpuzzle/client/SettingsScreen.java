package dev.glchd.mobpuzzle.client;
import dev.glchd.mobpuzzle.client.ui.ThemedScreen;
import dev.glchd.mobpuzzle.core.Config;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class SettingsScreen extends ThemedScreen {
 private boolean confirmReset;
 public SettingsScreen(Screen parent){super("Mobs Lay Puzzle Tiles",parent);}
 private static Config c(){return ModClient.c();}
 @Override protected String subtitle(){return "whole-playthrough survival challenge";}
 @Override protected int preferredWidth(){return 500;}
 @Override protected int preferredHeight(){return 350;}
 @Override protected void save(){ModClient.edited();ModClient.saveLocal();}
 @Override protected boolean isOpenKey(KeyEvent e){return ModClient.SETTINGS!=null&&ModClient.SETTINGS.matches(e);}
 @Override protected void build(){
  Section s=section("Challenge");
  note(s,"Hostile mobs lay marked tiles around you; step on every tile of a pattern before time runs out to clear it, or the pattern erupts.");
  info(s,"Status",()->!ModClient.connected?"Join a world with this mod":c().enabled?"Running":c().completed?"Completed":"Stopped");
  toggle(s,"Run challenge",()->c().enabled,v->ModClient.setActive(v),"Start, pause, or resume this challenge in the current world.");
  buttons(s,new String[]{"Reset challenge"},new Runnable[]{()->{
    if(confirmReset){confirmReset=false;ModClient.resetRun();}
    else confirmReset=true;
   }},new String[]{"Click twice to stop the challenge and reset its time and kill count."});
  info(s,"Reset",()->confirmReset?"Click Reset challenge again to confirm":"");
  Section f=section("Challenge settings");
slider(f, "Time between patterns", 5, 90, 1, () -> c().patternSeconds, v -> c().patternSeconds = (int) Math.round(v), "s", null);
slider(f, "Time to complete a pattern", 4, 30, 1, () -> c().completeSeconds, v -> c().completeSeconds = (int) Math.round(v), "s", null);
slider(f, "Tiles per pattern", 2, 8, 1, () -> c().tileCount, v -> c().tileCount = (int) Math.round(v), "", null);
slider(f, "Eruption damage", 0.0, 16.0, 0.5, () -> c().eruptionDamage, v -> c().eruptionDamage = Math.round(v * 100) / 100.0, "", null);
toggle(f, "Only create patterns near hostile mobs", () -> c().requireMobs, v -> c().requireMobs = v, null);
color(f, "Completed tile color", () -> c().completedColor, v -> c().completedColor = v, 0x62F27A, null);
color(f, "Unstepped tile color", () -> c().dangerColor, v -> c().dangerColor = v, 0xFFB23F, null);
color(f, "Effect color", () -> c().effectColor, v -> c().effectColor = v, 0x40E0D0, "Color of this challenge's main particle effects.");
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
color(h, "Accent color", () -> ModClient.local.accentColor, v -> ModClient.local.accentColor = v, 0x40E0D0, null);
color(h, "Text color", () -> ModClient.local.textColor, v -> ModClient.local.textColor = v, 0xF2F7FF, null);
color(h, "Background color", () -> ModClient.local.bgColor, v -> ModClient.local.bgColor = v, 0x101016, null);
keyInfo(h,"Open settings",ModClient.SETTINGS);
 }
}
