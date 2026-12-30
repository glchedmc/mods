package dev.glchd.animalhealth.client;
import dev.glchd.animalhealth.client.ui.ThemedScreen;
import dev.glchd.animalhealth.core.Config;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;

public final class SettingsScreen extends ThemedScreen {
 private boolean confirmReset;
 public SettingsScreen(Screen parent){super("Shared Health With Animals",parent);}
 private static Config c(){return ModClient.c();}
 @Override protected String subtitle(){return "whole-playthrough survival challenge";}
 @Override protected int preferredWidth(){return 500;}
 @Override protected int preferredHeight(){return 350;}
 @Override protected void save(){ModClient.edited();ModClient.saveLocal();}
 @Override protected boolean isOpenKey(KeyEvent e){return ModClient.SETTINGS!=null&&ModClient.SETTINGS.matches(e);}
 @Override protected void build(){
  Section s=section("Challenge");
  note(s,"Hurting passive animals hurts you, while feeding them restores some of your health.");
  info(s,"Status",()->!ModClient.connected?"Join a world with this mod":c().enabled?"Running":c().completed?"Completed":"Stopped");
  toggle(s,"Run challenge",()->c().enabled,v->ModClient.setActive(v),"Start, pause, or resume this challenge in the current world.");
  buttons(s,new String[]{"Reset challenge"},new Runnable[]{()->{
    if(confirmReset){confirmReset=false;ModClient.resetRun();}
    else confirmReset=true;
   }},new String[]{"Click twice to stop the challenge and reset its time and kill count."});
  info(s,"Reset",()->confirmReset?"Click Reset challenge again to confirm":"");
  Section f=section("Challenge settings");
slider(f, "Damage shared from hurt animals", 5, 200, 5, () -> c().sharedPercent, v -> c().sharedPercent = (int) Math.round(v), "%", null);
slider(f, "Health restored by feeding", 1, 20, 1, () -> c().feedHealing, v -> c().feedHealing = (int) Math.round(v), "", "Healing in half-hearts.");
slider(f, "Feeding cooldown per animal", 1, 120, 1, () -> c().feedCooldown, v -> c().feedCooldown = (int) Math.round(v), "s", null);
toggle(f, "Shared damage cannot kill you", () -> c().protectFromDeath, v -> c().protectFromDeath = v, "Leaves you at half a heart when shared damage would otherwise kill you.");
toggle(f, "Share environmental damage", () -> c().environmentDamage, v -> c().environmentDamage = v, "Also share damage when a nearby animal is hurt by fire, lava, or falling.");
slider(f, "Environmental damage range", 2, 32, 1, () -> c().radius, v -> c().radius = (int) Math.round(v), " blocks", null);
toggle(f, "Feeding babies also heals you", () -> c().healBabyFood, v -> c().healBabyFood = v, null);
color(f, "Shared damage color", () -> c().damageColor, v -> c().damageColor = v, 0xFF4040, null);
color(f, "Effect color", () -> c().effectColor, v -> c().effectColor = v, 0xFF8FB8, "Color of this challenge's main particle effects.");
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
color(h, "Accent color", () -> ModClient.local.accentColor, v -> ModClient.local.accentColor = v, 0xFF8FB8, null);
color(h, "Text color", () -> ModClient.local.textColor, v -> ModClient.local.textColor = v, 0xF2F7FF, null);
color(h, "Background color", () -> ModClient.local.bgColor, v -> ModClient.local.bgColor = v, 0x101016, null);
keyInfo(h,"Open settings",ModClient.SETTINGS);
 }
}
