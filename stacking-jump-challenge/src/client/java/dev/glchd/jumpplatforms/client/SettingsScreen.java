package dev.glchd.jumpplatforms.client;
import dev.glchd.jumpplatforms.client.ui.ThemedScreen;
import dev.glchd.jumpplatforms.core.Config;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class SettingsScreen extends ThemedScreen {
 private boolean confirmReset;
 public SettingsScreen(Screen parent){super("Jumping Leaves Platforms",parent);}
 private static Config c(){return ModClient.c();}
 @Override protected String subtitle(){return "whole-playthrough survival challenge";}
 @Override protected int preferredWidth(){return 500;}
 @Override protected int preferredHeight(){return 350;}
 @Override protected void save(){ModClient.edited();ModClient.saveLocal();}
 @Override protected boolean isOpenKey(KeyEvent e){return ModClient.SETTINGS!=null&&ModClient.SETTINGS.matches(e);}
 @Override protected void build(){
  Section s=section("Challenge");
  note(s,"Jumping creates a temporary platform beneath you, but each platform consumes a building block or some hunger.");
  info(s,"Status",()->!ModClient.connected?"Join a world with this mod":c().enabled?"Running":c().completed?"Completed":"Stopped");
  toggle(s,"Run challenge",()->c().enabled,v->ModClient.setActive(v),"Start, pause, or resume this challenge in the current world.");
  buttons(s,new String[]{"Reset challenge"},new Runnable[]{()->{
    if(confirmReset){confirmReset=false;ModClient.resetRun();}
    else confirmReset=true;
   }},new String[]{"Click twice to stop the challenge and reset its time and kill count."});
  info(s,"Reset",()->confirmReset?"Click Reset challenge again to confirm":"");
  Section f=section("Challenge settings");
slider(f, "Platform lifetime", 2, 60, 1, () -> c().lifetime, v -> c().lifetime = (int) Math.round(v), "s", null);
segmented(f, "Platform size", new String[] {"1 x 1", "3 x 1 bridge", "3 x 3"}, () -> c().size, v -> c().size = v, null);
segmented(f, "Platform cost", new String[] {"Blocks, then hunger", "Building blocks only", "Hunger only"}, () -> c().cost, v -> c().cost = v, null);
slider(f, "Hunger cost", 0.0, 6.0, 0.5, () -> c().hungerCost, v -> c().hungerCost = Math.round(v * 100) / 100.0, "", "Each whole point is half a hunger drumstick. Whole points are removed directly; fractions add exhaustion.");
slider(f, "Platforms before landing", 1, 30, 1, () -> c().maxAirPlatforms, v -> c().maxAirPlatforms = (int) Math.round(v), "", null);
toggle(f, "Sneaking skips platform creation", () -> c().sneakSkip, v -> c().sneakSkip = v, null);
toggle(f, "Sneak while falling to create a rescue platform", () -> c().rescue, v -> c().rescue = v, null);
toggle(f, "Slow falling when a platform expires", () -> c().softEnding, v -> c().softEnding = v, null);
color(f, "Expiring platform color", () -> c().warningColor, v -> c().warningColor = v, 0xFF9F43, null);
color(f, "Effect color", () -> c().effectColor, v -> c().effectColor = v, 0x62D6FF, "Color of this challenge's main particle effects.");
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
color(h, "Accent color", () -> ModClient.local.accentColor, v -> ModClient.local.accentColor = v, 0x62D6FF, null);
color(h, "Text color", () -> ModClient.local.textColor, v -> ModClient.local.textColor = v, 0xF2F7FF, null);
color(h, "Background color", () -> ModClient.local.bgColor, v -> ModClient.local.bgColor = v, 0x101016, null);
keyInfo(h,"Open settings",ModClient.SETTINGS);
 }
}
