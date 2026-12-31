package dev.glchd.actionfireworks.client;

import com.google.gson.*;
import com.mojang.blaze3d.platform.InputConstants;
import dev.glchd.actionfireworks.ChallengeMod;
import dev.glchd.actionfireworks.client.ui.Ui;
import dev.glchd.actionfireworks.core.Config;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.*;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class ModClient implements ClientModInitializer {
 public static KeyMapping SETTINGS;
 public static Config local=new Config();
 public static Config state=new Config();
 public static boolean editable=false,connected=false;
 public static List<String> lines=new ArrayList<>();
 private static long lastEdit=0;
 private static boolean dirty=false;
 private static int sentChanges=0;

 private static Path file(){return FabricLoader.getInstance().getConfigDir().resolve("actionfireworks-hud.json");}
 public static Minecraft mc(){return Minecraft.getInstance();}
 public static Config c(){return state;}

 @Override public void onInitializeClient(){
  local=Config.load(file());
  var category=KeyMapping.Category.register(Identifier.fromNamespaceAndPath(ChallengeMod.ID,"main"));
  SETTINGS=KeyMappingHelper.registerKeyMapping(new KeyMapping("key.actionfireworks.settings",InputConstants.UNKNOWN.getValue(),category));
  ClientPlayNetworking.registerGlobalReceiver(ChallengeMod.State.TYPE,(payload,ctx)->receive(payload.json()));
  ClientPlayConnectionEvents.DISCONNECT.register((h,mc)->mc.execute(()->{
   connected=false;editable=false;dirty=false;lines=new ArrayList<>();state=new Config();
  }));
  HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ChallengeMod.ID,"hud"),ModClient::render);
  ClientTickEvents.END_CLIENT_TICK.register(mc->{
   while(SETTINGS.consumeClick())if(mc.gui.screen()==null)open();
   if(dirty&&System.currentTimeMillis()-lastEdit>150)flush();
  });
  ClientCommandRegistrationCallback.EVENT.register((dispatcher,ctx)->dispatcher.register(
   ClientCommands.literal("actionfireworks").executes(x->{mc().execute(ModClient::open);return 1;})
  ));
 }

 private static void receive(String json){
  try{
   JsonObject o=JsonParser.parseString(json).getAsJsonObject();
   connected=true;editable=o.get("editable").getAsBoolean();
   Config incoming=ChallengeMod.GSON.fromJson(o.get("config"),Config.class);
   if(incoming!=null){
    incoming.sanitize();
    if(dirty||System.currentTimeMillis()-lastEdit<500){
     // Keep local edits while a recent change is traveling to the server.
     JsonObject a=ChallengeMod.GSON.toJsonTree(incoming).getAsJsonObject();
     JsonObject b=ChallengeMod.GSON.toJsonTree(state).getAsJsonObject();
     for(String k:Config.SETTINGS)a.add(k,b.get(k));
     incoming=ChallengeMod.GSON.fromJson(a,Config.class);
    }
    state=incoming;
   }
   List<String> l=new ArrayList<>();
   for(JsonElement e:o.getAsJsonArray("hud"))l.add(e.getAsString());
   lines=l;
   if(o.get("open").getAsBoolean())mc().gui.setScreen(new SettingsScreen(null));
  }catch(Exception e){ChallengeMod.LOG.warn("Could not read challenge state",e);}
 }

 public static void open(){
  request("get",null);
  mc().gui.setScreen(new SettingsScreen(null));
 }
 private static boolean request(String op,JsonObject extra){
  if(mc().player==null||!ClientPlayNetworking.canSend(ChallengeMod.Request.TYPE))return false;
  JsonObject o=extra==null?new JsonObject():extra;
  o.addProperty("op",op);
  ClientPlayNetworking.send(new ChallengeMod.Request(new Gson().toJson(o)));
  return true;
 }
 public static void setActive(boolean on){
  if(!editable){notice();return;}
  if(dirty)flush();
  JsonObject o=new JsonObject();o.addProperty("value",on);
  if(request("start",o))state.enabled=on;
 }
 public static void resetRun(){
  if(!editable){notice();return;}
  request("reset",null);
 }
 private static void notice(){
  if(mc().player!=null)mc().player.sendSystemMessage(Component.literal(connected?
   "[Alternating Actions Charge Fireworks] Only the world owner or an operator can change this challenge.":
   "[Alternating Actions Charge Fireworks] Join a world or server with this mod installed."));
 }
 public static void edited(){
  if(!editable)return;
  dirty=true;lastEdit=System.currentTimeMillis();
 }
 public static void flush(){
  if(!dirty)return;
  dirty=false;
  JsonObject full=ChallengeMod.GSON.toJsonTree(state).getAsJsonObject();
  JsonObject settings=new JsonObject();
  for(String k:Config.SETTINGS)settings.add(k,full.get(k));
  JsonObject o=new JsonObject();o.add("config",settings);
  request("set",o);
 }
 public static void saveLocal(){
  try{local.save(file());}catch(Exception e){ChallengeMod.LOG.warn("Could not save HUD settings",e);}
 }

private static void render(GuiGraphicsExtractor g, net.minecraft.client.DeltaTracker delta){draw(g);}
 private static void draw(GuiGraphicsExtractor g){
  Minecraft mc=mc();Config c=local;
  if(!connected||!c.hudEnabled||mc.player==null||mc.level==null||mc.gui.hud.isHidden()||lines.isEmpty())return;
  var font=mc.font;
  float scale=(float)c.scale;
  int sw=(int)(g.guiWidth()/scale),sh=(int)(g.guiHeight()/scale);
  List<String> shown=new ArrayList<>();
  for(String s:lines){if(!c.showStats&&s.startsWith("Time "))continue;shown.add(s);}
  if(shown.isEmpty())return;
  int w=c.showTitle?font.width("Alternating Actions Charge Fireworks"):0;
  for(String s:shown)w=Math.max(w,font.width(s));
  w+=18;int h=8+shown.size()*11+(c.showTitle?13:0);
  int x=(c.corner==1||c.corner==3)?sw-w-c.offsetX:c.offsetX;
  int y=c.corner>=2?sh-h-c.offsetY:c.offsetY;
  x=Math.max(0,Math.min(x,sw-w));y=Math.max(0,Math.min(y,sh-h));
  g.pose().pushMatrix();
  try{
   g.pose().scale(scale,scale);
   float op=c.bgOpacity/100f;
   Ui.rrb(g,x,y,w,h,4,Ui.withAlpha(c.bgColor,(int)(255*op)),Ui.alpha(Ui.C_PANEL_BORDER,op));
   int accent=0xFF000000|c.accentColor;
   Ui.rr(g,x+3,y+3,2,h-6,1,accent);
   int y0=y+5;
   if(c.showTitle){g.text(font,"Alternating Actions Charge Fireworks",x+10,y0,accent,true);y0+=13;}
   for(String s:shown){g.text(font,s,x+10,y0,0xFF000000|c.textColor,true);y0+=11;}
  }finally{g.pose().popMatrix();}
 }
}
