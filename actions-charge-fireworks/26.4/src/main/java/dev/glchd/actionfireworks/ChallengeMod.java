package dev.glchd.actionfireworks;

import com.google.gson.*;
import dev.glchd.actionfireworks.core.*;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.commands.Commands;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.sounds.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import org.slf4j.*;

public final class ChallengeMod implements ModInitializer {
 public static final String ID="actionfireworks";
 public static final Logger LOG=LoggerFactory.getLogger("Alternating Actions Charge Fireworks");
 public static final Gson GSON=new GsonBuilder().setPrettyPrinting().create();
 private static MinecraftServer server;
 private static Config config=new Config();
 private static boolean failed;

 public record Request(String json) implements CustomPacketPayload {
  public static final Type<Request> TYPE=new Type<>(id("request"));
  public static final StreamCodec<RegistryFriendlyByteBuf,Request> CODEC=CustomPacketPayload.codec((v,b)->b.writeUtf(v.json(),16384),(b)->new Request(b.readUtf(16384)));
  @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
 }
 public record State(String json) implements CustomPacketPayload {
  public static final Type<State> TYPE=new Type<>(id("state"));
  public static final StreamCodec<RegistryFriendlyByteBuf,State> CODEC=CustomPacketPayload.codec((v,b)->b.writeUtf(v.json(),65536),(b)->new State(b.readUtf(65536)));
  @Override public Type<? extends CustomPacketPayload> type(){return TYPE;}
 }
 public static Identifier id(String p){return Identifier.fromNamespaceAndPath(ID,p);}
 public static Config c(){return config;}
 public static MinecraftServer server(){return server;}

 @Override public void onInitialize(){
  Challenge.init();
  net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(sv->{if(sv==server)safe(()->Challenge.checkPlacements());});
  PayloadTypeRegistry.serverboundPlay().register(Request.TYPE,Request.CODEC);
  PayloadTypeRegistry.clientboundPlay().register(State.TYPE,State.CODEC);
  ServerPlayNetworking.registerGlobalReceiver(Request.TYPE,(payload,ctx)->{
   ServerPlayer p=ctx.player();
   ctx.server().execute(()->{
    try{
     JsonObject o=JsonParser.parseString(payload.json()).getAsJsonObject();
     String op=o.get("op").getAsString();
     if(!op.equals("get")){
      if(!canEdit(p)){p.sendSystemMessage(Component.literal("[Alternating Actions Charge Fireworks] Only the world owner or an operator can change this challenge."));send(p);return;}
      if(op.equals("start"))setActive(o.get("value").getAsBoolean());
      else if(op.equals("reset")){stopChallenge();config.resetProgress();Challenge.reset();save();sendAll();}
      else if(op.equals("set")){
       JsonObject incoming=o.getAsJsonObject("config");
       JsonObject merged=GSON.toJsonTree(config).getAsJsonObject();
       // Only copy user-editable settings; progress and saved world data stay on the server.
       for(String k:Config.SETTINGS)if(incoming.has(k))merged.add(k,incoming.get(k));
       Config next=GSON.fromJson(merged,Config.class);
       if(next!=null){next.sanitize();config=next;save();}
      }
     }
     send(p);
    }catch(Exception e){LOG.warn("Could not apply challenge settings",e);}
   });
  });
  ServerLifecycleEvents.SERVER_STARTED.register(s->{
   server=s;failed=false;
   config=Config.load(file());
   Challenge.clear();
  });
  ServerLifecycleEvents.SERVER_STOPPING.register(s->{
   if(server!=null){
    safe(()->Challenge.stop());
    safe(()->restoreAll(false));
    save();
    server=null;
   }
  });
  ServerTickEvents.END_SERVER_TICK.register(s->{
   if(server!=s)return;
   safe(()->{
    tickBlocks();
    if(config.enabled){
     config.ticks++;
     for(ServerPlayer p:s.getPlayerList().getPlayers()){
      PlayerTrack t=track(p);
      String dim=p.level().dimension().identifier().toString();
      if(!dim.equals(t.dim)||!p.isAlive()||t.entity!=p){
       Challenge.leave(p.getUUID());
       t.dim=dim;t.entity=p;t.pos=p.position();t.ground=p.onGround();t.food=p.getFoodData().getFoodLevel();
       t.using=net.minecraft.world.item.ItemStack.EMPTY;
      }
      if(active(p)){
       Vec3 old=t.pos;boolean wasGround=t.ground;
       double moved=old==null?0:old.distanceTo(p.position());
       boolean jumped=!p.onGround()&&wasGround&&p.getDeltaMovement().y>0.1;
       // Client-controlled players may report horizontal/vertical movement through position changes.
       if(!p.onGround()&&wasGround&&old!=null&&p.getY()-old.y>0.1)jumped=true;
       t.moved=moved>8?0:moved;
       t.jumped=jumped;
       Challenge.tick(p,t);
      }else if(!p.isAlive()||p.isSpectator()||(p.isCreative()&&!config.affectCreative)){
       Challenge.inactive(p);
      }
      t.pos=p.position();t.ground=p.onGround();t.food=p.getFoodData().getFoodLevel();
     }
     Challenge.serverTick(s);
    }
    if(s.getTickCount()%5==0)sendAll();
    if(s.getTickCount()%1200==0)save();
   });
  });
  PlayerBlockBreakEvents.AFTER.register((level,player,pos,state,be)->{
   if(player instanceof ServerPlayer p&&active(p))safe(()->Challenge.breakBlock(p,pos,state));
  });
  ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity,source,amount)->{
   try{return Challenge.allowDamage(entity,source,amount);}
   catch(Exception e){error(e);return true;}
  });
  ServerLivingEntityEvents.AFTER_DAMAGE.register((entity,source,base,taken,blocked)->{
   if(config.enabled&&!blocked&&taken>0)safe(()->Challenge.damaged(entity,source,taken));
  });
  ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level,killer,killed,source)->{
   if(killer instanceof ServerPlayer p&&active(p)&&config.enabled){
    config.kills++;
    safe(()->Challenge.kill(p,killed));
   }
  });
  ServerLivingEntityEvents.AFTER_DEATH.register((entity,source)->{
   safe(()->{
    Challenge.death(entity,source);
    if(config.enabled&&config.stopAtDragon&&entity instanceof EnderDragon){
     config.completed=true;
     setActive(false);
     if(server!=null)for(ServerPlayer p:server.getPlayerList().getPlayers())
       p.sendSystemMessage(Component.literal("[Alternating Actions Charge Fireworks] Challenge completed! The Ender Dragon was defeated in "+time(config.ticks)+"."));
    }
   });
  });
  CommandRegistrationCallback.EVENT.register((dispatcher,ctx,selection)->{
   var root=Commands.literal("actionfireworks").executes(ctx2->{
    ServerPlayer p=ctx2.getSource().getPlayer();
    if(p!=null){
     if(ServerPlayNetworking.canSend(p,State.TYPE))sendState(p,true);
     else ctx2.getSource().sendSuccess(()->Component.literal("Alternating Actions Charge Fireworks is "+(config.enabled?"running":"stopped")+"."),false);
    }else ctx2.getSource().sendSuccess(()->Component.literal("Alternating Actions Charge Fireworks is "+(config.enabled?"running":"stopped")+"."),false);
    return 1;
   });
   root.then(Commands.literal("start").requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER))).executes(x->{setActive(true);return 1;}));
   root.then(Commands.literal("stop").requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER))).executes(x->{setActive(false);return 1;}));
   root.then(Commands.literal("status").executes(x->{x.getSource().sendSuccess(()->Component.literal("Alternating Actions Charge Fireworks is "+(config.enabled?"running":"stopped")+". Time: "+time(config.ticks)),false);return 1;}));
   dispatcher.register(root);
  });
 }

 // Some singleplayer worlds have cheats disabled; the UI still lets the owner start and stop.
 public static boolean canEdit(ServerPlayer p){
  return server!=null&&(server.isSingleplayerOwner(p.nameAndId())||p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER));
 }
 public static void setActive(boolean on){
  if(server==null||config.enabled==on)return;
  if(on){
   if(config.completed){config.resetProgress();Challenge.reset();}
   config.enabled=true;config.graceUntil=config.ticks+config.grace*20L;
  }else stopChallenge();
  for(ServerPlayer p:server.getPlayerList().getPlayers()){
   p.sendSystemMessage(Component.literal("[Alternating Actions Charge Fireworks] "+(on?"Challenge started. "+c_summary():"Challenge stopped.")));
  }
  save();sendAll();
 }
 private static String c_summary(){return "Alternate between mining, building, jumping, and fighting to charge a firework; releasing a full charge launches a burst, while hoarding it makes the firework blow back on you.";}
 public static void stopChallenge(){
  config.enabled=false;
  safe(()->Challenge.stop());
  safe(()->restoreAll(false));
  tracks.clear();
 }
 public static boolean active(ServerPlayer p){
  return server!=null&&config.enabled&&p!=null&&p.isAlive()&&!p.isSpectator()
   &&(!p.isCreative()||config.affectCreative)&&config.ticks>=config.graceUntil;
 }
 public static boolean running(ServerPlayer p){return config.enabled&&p!=null;}

 public static final class PlayerTrack {
  public String dim="";
  public ServerPlayer entity;
  public Vec3 pos;
  public boolean ground,jumped;
  public double moved;
  public int food;
  public net.minecraft.world.item.ItemStack using=net.minecraft.world.item.ItemStack.EMPTY;
  public int useTicks;
 }
 private static final Map<UUID,PlayerTrack> tracks=new HashMap<>();
 public static PlayerTrack track(ServerPlayer p){return tracks.computeIfAbsent(p.getUUID(),k->new PlayerTrack());}

 public static double intensity(ServerPlayer p){
  double d=config.intensity/100.0;
  if(config.dimensionScaling){
   if(p.level().dimension()==Level.NETHER)d*=1.25;
   else if(p.level().dimension()==Level.END)d*=1.5;
  }
  return d;
 }
 public static List<Mob> mobs(ServerLevel l,Vec3 pos,double r){
  return l.getEntitiesOfClass(Mob.class,new AABB(pos,pos).inflate(r),m->m.isAlive()&&m instanceof Enemy&&!(m instanceof EnderDragon)&&m.distanceToSqr(pos)<=r*r);
 }
 public static void effect(LivingEntity e,Holder<MobEffect> effect,int ticks,int amp){
  e.addEffect(new MobEffectInstance(effect,ticks,Math.max(0,amp),true,false,true));
 }
 public static void particles(ServerLevel l,ParticleOptions type,double x,double y,double z,int n,double spread){
  if(config.particles)l.sendParticles(type,x,y,z,n,spread,spread,spread,0.01);
 }
 public static void line(ServerLevel l,Vec3 a,Vec3 b,ParticleOptions type){
  if(!config.particles)return;
  double d=a.distanceTo(b);int n=Math.min(24,Math.max(1,(int)(d*2)));
  for(int i=0;i<=n;i++){Vec3 v=a.add(b.subtract(a).scale((double)i/n));l.sendParticles(type,v.x,v.y,v.z,1,0,0,0,0);}
 }
 public static void ring(ServerLevel l,Vec3 a,double r,ParticleOptions type){
  if(!config.particles)return;
  for(int i=0;i<24;i++){double t=i*Math.PI*2/24;l.sendParticles(type,a.x+Math.cos(t)*r,a.y+.15,a.z+Math.sin(t)*r,1,0,0,0,0);}
 }
 public static void sound(ServerLevel l,Vec3 p,SoundEvent s,float pitch){
  if(config.sounds)l.playSound(null,p.x,p.y,p.z,s,SoundSource.PLAYERS,.6f,pitch);
 }
 public static void launch(Entity e,Vec3 v){e.setDeltaMovement(v);e.syncVelocity=true;}
 public static void modifier(LivingEntity e,Holder<Attribute> attr,String key,double amount,AttributeModifier.Operation op){
  AttributeInstance a=e.getAttribute(attr);if(a==null)return;
  Identifier id=id(key);
  AttributeModifier old=a.getModifier(id);
  if(old!=null&&Math.abs(old.amount()-amount)<.00001)return;
  if(old!=null)a.removeModifier(id);
  if(Math.abs(amount)>.00001)a.addTransientModifier(new AttributeModifier(id,amount,op));
 }
 public static void removeModifier(LivingEntity e,Holder<Attribute> attr,String key){
  if(e==null)return;
  AttributeInstance a=e.getAttribute(attr);if(a!=null)a.removeModifier(id(key));
 }
 public static boolean hurt(LivingEntity e,float amount){
  if(e.level() instanceof ServerLevel l)return e.hurtServer(l,l.damageSources().magic(),amount);
  return false;
 }
 public static String entityId(Entity e){return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();}
 public static String blockId(BlockState b){return BuiltInRegistries.BLOCK.getKey(b.getBlock()).toString();}
 public static String time(long ticks){long s=Math.max(0,(ticks+19)/20);return String.format(Locale.ROOT,"%d:%02d",s/60,s%60);}
 public static String fmt(double d){return String.format(Locale.ROOT,"%.1f",d);}
 public static String bar(double v,double max){
  int n=(int)Math.round(Math.max(0,Math.min(1,v/Math.max(.0001,max)))*10);
  return "["+"#".repeat(n)+"-".repeat(10-n)+"]";
 }

 // Temporary terrain changes are recorded with the world and only restored if unchanged by the player.
 public static boolean natural(BlockState b){
  Block k=b.getBlock();
  return k==Blocks.GRASS_BLOCK||k==Blocks.DIRT||k==Blocks.COARSE_DIRT||k==Blocks.PODZOL||k==Blocks.STONE
   ||k==Blocks.COBBLESTONE||k==Blocks.DEEPSLATE||k==Blocks.SAND||k==Blocks.RED_SAND||k==Blocks.GRAVEL
   ||k==Blocks.NETHERRACK||k==Blocks.END_STONE||k==Blocks.ANDESITE||k==Blocks.DIORITE||k==Blocks.GRANITE
   ||k==Blocks.TUFF||k==Blocks.SNOW_BLOCK||k==Blocks.SOUL_SAND||k==Blocks.SOUL_SOIL||k==Blocks.MOSS_BLOCK;
 }
 public static Config.Change findChange(ServerLevel l,BlockPos p){
  String d=l.dimension().identifier().toString();long n=p.asLong();
  for(Config.Change ch:config.changes)if(ch.pos==n&&ch.dim.equals(d))return ch;
  return null;
 }
 public static boolean change(ServerLevel l,BlockPos p,BlockState replacement,int ticks){
  if(config.changes.size()>=1200||!l.isLoaded(p)||findChange(l,p)!=null)return false;
  BlockState old=l.getBlockState(p);
  if(!natural(old)||old.hasBlockEntity())return false;
  Config.Change ch=new Config.Change();ch.dim=l.dimension().identifier().toString();ch.pos=p.asLong();
  ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
  ch.originalState=old;ch.replacement=blockId(replacement);ch.expires=config.ticks+ticks;
  if(!l.setBlock(p,replacement,3))return false;
  config.changes.add(ch);return true;
 }
 private static ServerLevel level(String dim){
  if(server==null)return null;
  for(ServerLevel l:server.getAllLevels())if(l.dimension().identifier().toString().equals(dim))return l;
  return null;
 }
 private static boolean restore(Config.Change ch,boolean forceLoad){
  ServerLevel l=level(ch.dim);if(l==null)return false;
  BlockPos p=BlockPos.of(ch.pos);
  if(!forceLoad&&!l.isLoaded(p))return false;
  BlockState cur=l.getBlockState(p);
  if(!blockId(cur).equals(ch.replacement))return true;
  BlockState old=ch.originalState;
  if(old==null){
   try{old=net.minecraft.nbt.NbtUtils.readBlockState(BuiltInRegistries.BLOCK,net.minecraft.nbt.TagParser.parseCompoundFully(ch.originalTag));}
   catch(Exception e){
    Identifier id=Identifier.tryParse(ch.original);
    Block b=id==null?Blocks.DIRT:BuiltInRegistries.BLOCK.getValue(id);
    old=(b==null?Blocks.DIRT:b).defaultBlockState();
   }
  }
  if(ch.replacement.equals("minecraft:air")){
   AABB box=new AABB(p);
   // Don't restore a block inside a living entity; wait until it leaves.
   if(!l.getEntitiesOfClass(LivingEntity.class,box,LivingEntity::isAlive).isEmpty()){
    if(!forceLoad)return false;
    // On shutdown, lift entities safely onto the restored block.
    for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,box,LivingEntity::isAlive))
      e.teleportTo(e.getX(),Math.max(e.getY(),p.getY()+1),e.getZ());
   }
  }
  return l.setBlock(p,old,3)||l.getBlockState(p)==old;
 }
 private static void tickBlocks(){
  if(config.changes.isEmpty()||server==null||server.getTickCount()%5!=0)return;
  Iterator<Config.Change> it=config.changes.iterator();
  while(it.hasNext()){
   Config.Change ch=it.next();
   if((!config.enabled||config.ticks>=ch.expires)&&restore(ch,false))it.remove();
  }
 }
 public static void restoreAll(boolean forceLoad){
  Iterator<Config.Change> it=config.changes.iterator();
  while(it.hasNext()){Config.Change ch=it.next();if(restore(ch,forceLoad))it.remove();}
 }

 private static Path file(){return server.getWorldPath(LevelResource.ROOT).resolve("glchd-"+ID+".json");}
 public static void save(){
  if(server==null)return;
  try{config.save(file());}catch(Exception e){LOG.warn("Could not save challenge",e);}
 }
 public static void send(ServerPlayer p){sendState(p,false);}
 private static void sendState(ServerPlayer p,boolean open){
  if(server==null||!ServerPlayNetworking.canSend(p,State.TYPE))return;
  JsonObject o=new JsonObject();
  JsonObject cfg=GSON.toJsonTree(config).getAsJsonObject();
  // The client only needs visible settings and progress.
  cfg.remove("changes");cfg.remove("storedItems");cfg.remove("savedData");
  o.add("config",cfg);
  o.addProperty("editable",canEdit(p));o.addProperty("open",open);
  List<String> lines=new ArrayList<>();
  if(config.enabled){
   if(config.ticks<config.graceUntil)lines.add("Starting in "+time(config.graceUntil-config.ticks));
   else if(!active(p))lines.add("Paused for creative or spectator mode");
   else{
    try{lines.addAll(Challenge.hud(p));}catch(Exception e){error(e);}
   }
   lines.add("Time "+time(config.ticks)+"  |  Kills "+config.kills);
  }
  o.add("hud",GSON.toJsonTree(lines));
  ServerPlayNetworking.send(p,new State(new Gson().toJson(o)));
 }
 public static void sendAll(){if(server!=null)for(ServerPlayer p:server.getPlayerList().getPlayers())send(p);}
 private static void safe(Runnable r){try{r.run();}catch(Exception e){error(e);}}
 private static void error(Exception e){if(!failed){failed=true;LOG.error("Challenge error",e);}}
}
