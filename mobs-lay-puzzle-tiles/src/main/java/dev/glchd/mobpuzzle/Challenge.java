package dev.glchd.mobpuzzle;
import dev.glchd.mobpuzzle.core.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static dev.glchd.mobpuzzle.ChallengeMod.*;

public final class Challenge {

static DustParticleOptions dust(int color){return new DustParticleOptions(color&0xFFFFFF,1.2f);}
static void overlay(ServerPlayer p,String text){p.sendOverlayMessage(Component.literal(text));}
static String dimOf(Level l){return l.dimension().identifier().toString();}
static boolean boss(Entity e){
 String id=entityId(e);
 return id.equals("minecraft:ender_dragon")||id.equals("minecraft:wither")||id.equals("minecraft:elder_guardian")||id.equals("minecraft:warden");
}
static Entity findEntity(UUID id){
 if(server()==null)return null;
 return findLoaded(id);
}
static Entity findLoaded(UUID id){
 for(ServerLevel l:server().getAllLevels()){
  Entity e=l.getEntity(id);
  if(e!=null)return e;
 }
 return null;
}
static Vec3 flat(Vec3 from,Vec3 to){
 Vec3 d=new Vec3(to.x-from.x,0,to.z-from.z);
 return d.lengthSqr()<1e-6?new Vec3(1,0,0):d.normalize();
}

static DustParticleOptions mainDust(){return dust(c().effectColor);}
static boolean hostile(Entity e){return e instanceof Mob&&e instanceof Enemy&&!boss(e)&&e.isAlive();}
static List<Mob> foes(ServerPlayer p,double r){
 List<Mob> out=new ArrayList<>();
 for(Mob m:mobs(p.level(),p.position(),r))if(!boss(m))out.add(m);
 out.sort(Comparator.comparingDouble((Mob m)->m.distanceToSqr(p)));
 return out;
}
static Mob nearest(ServerPlayer p,double r){List<Mob> f=foes(p,r);return f.isEmpty()?null:f.get(0);}
static Mob mob(ServerPlayer p,UUID id){
 if(id==null)return null;
 Entity e=p.level().getEntity(id);
 return e instanceof Mob m&&m.isAlive()?m:null;
}
static ServerPlayer attacker(DamageSource source){
 if(extra)return null;
 return source.getEntity() instanceof ServerPlayer p&&active(p)?p:null;
}
static boolean extra;
static void hit(ServerPlayer p,LivingEntity e,double amount){
 if(!e.isAlive()||boss(e)||amount<=0||!(e.level() instanceof ServerLevel l))return;
 boolean old=extra;extra=true;
 try{e.hurtServer(l,l.damageSources().playerAttack(p),(float)amount);}finally{extra=old;}
}
static void punish(ServerPlayer p,double amount){
 if(amount<=0||!p.isAlive())return;
 boolean old=extra;extra=true;
 try{hurt(p,(float)(amount*intensity(p)));}finally{extra=old;}
}
static double hd(Vec3 a,Vec3 b){double x=a.x-b.x,z=a.z-b.z;return Math.sqrt(x*x+z*z);}
static Vec3 facing(ServerPlayer p){
 double y=Math.toRadians(p.getYRot());return new Vec3(-Math.sin(y),0,Math.cos(y));
}
static Vec3 center(Entity e){return e.position().add(0,e.getBbHeight()*.55,0);}
static void push(Entity from,Entity to,double strength,double up){
 Vec3 d=flat(from.position(),to.position()).scale(strength);
 launch(to,new Vec3(d.x,up,d.z));
}
static void burst(ServerLevel l,Vec3 at,double r){
 ring(l,at,r,mainDust());
 particles(l,mainDust(),at.x,at.y+.8,at.z,28,Math.max(.2,r*.35));
}
static void chime(ServerPlayer p,Vec3 at,float pitch){sound(p.level(),at,SoundEvents.AMETHYST_BLOCK_CHIME,pitch);}
static int interval(ServerPlayer p,int seconds){return Logic.interval(seconds,intensity(p));}
static boolean every(int n){return c().ticks%n==0;}
static boolean passable(ServerLevel l,BlockPos q){
 if(!l.isLoaded(q)||l.isOutsideBuildHeight(q))return false;
 BlockState b=l.getBlockState(q);
 return b.getCollisionShape(l,q).isEmpty()&&b.getFluidState().isEmpty();
}
static Vec3 groundAt(ServerLevel l,double x,double y,double z){
 BlockPos base=BlockPos.containing(x,y+.2,z);
 for(int k=0;k<=12;k++){
  int dy=k==0?0:(k%2==1?(k+1)/2:-(k/2));
  BlockPos q=base.offset(0,dy,0);
  if(!l.isLoaded(q))continue;
  BlockPos below=q.below();
  if(passable(l,q)&&passable(l,q.above())&&l.isLoaded(below)&&l.getBlockState(below).isFaceSturdy(l,below,Direction.UP))
   return new Vec3(q.getX()+.5,q.getY(),q.getZ()+.5);
 }
 return null;
}
static Vec3 nearbySpot(ServerPlayer p,double min,double max,double angle){
 double r=min+p.level().getRandom().nextDouble()*Math.max(0,max-min);
 return groundAt(p.level(),p.getX()+Math.cos(angle)*r,p.getY(),p.getZ()+Math.sin(angle)*r);
}
static Mob summon(ServerPlayer p,Vec3 at){
 ServerLevel l=p.level();
 if(l.getDifficulty()==net.minecraft.world.Difficulty.PEACEFUL)return null;
 int count=0;
 for(Mob m:mobs(l,p.position(),32))if(m.entityTags().contains("glchd_spawned"))count++;
 if(count>=6)return null;
 if(at==null)at=nearbySpot(p,5,9,l.getRandom().nextDouble()*Math.PI*2);
 if(at==null)return null;
 BlockPos q=BlockPos.containing(at);
 if(!passable(l,q)||!passable(l,q.above()))return null;
 EntityType<? extends Mob> type=l.dimension()==Level.NETHER?EntityTypes.MAGMA_CUBE:
   l.dimension()==Level.END?EntityTypes.ENDERMAN:EntityTypes.HUSK;
 Mob m=type.spawn(l,q,EntitySpawnReason.EVENT);
 if(m==null)return null;
 m.addTag("glchd_spawned");m.setTarget(p);
 particles(l,ParticleTypes.POOF,at.x,at.y+1,at.z,15,.4);
 return m;
}
static Block blockById(String name){
 return BuiltInRegistries.BLOCK.getValue(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",name));
}
static boolean put(ServerLevel l,BlockPos q,Block b,int ticks){
 if(c().changes.size()>=1200||!l.isLoaded(q)||l.isOutsideBuildHeight(q)||findChange(l,q)!=null)return false;
 BlockState old=l.getBlockState(q);
 if(!old.isAir()||!old.getFluidState().isEmpty())return false;
 if(!l.getEntitiesOfClass(LivingEntity.class,new AABB(q),LivingEntity::isAlive).isEmpty())return false;
 BlockState replacement=b.defaultBlockState();
 Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=q.asLong();
 ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
 ch.originalState=old;ch.replacement=blockId(replacement);ch.expires=c().ticks+ticks;
 if(!l.setBlock(q,replacement,3))return false;
 c().changes.add(ch);return true;
}
static void expire(ServerLevel l,BlockPos q){
 Config.Change ch=findChange(l,q);
 if(ch!=null)ch.expires=c().ticks;
}
static void give(ServerPlayer p,Item item,int n){
 ItemStack s=new ItemStack(item,n);
 if(!p.getInventory().add(s)&&!s.isEmpty()){
  ServerLevel l=p.level();
  l.addFreshEntity(new ItemEntity(l,p.getX(),p.getY()+.5,p.getZ(),s));
 }
}
static void stun(Mob m,int ticks){
 m.getNavigation().stop();
 effect(m,MobEffects.SLOWNESS,ticks,5);
 effect(m,MobEffects.WEAKNESS,ticks,1);
}


static final class Tile{Vec3 at;BlockPos block;boolean done;}
static final class S{List<Tile> tiles=new ArrayList<>();long next,end;int completed;String dim="";}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){s=new S();s.next=c().ticks+80;states.put(p.getUUID(),s);}
 return s;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();
 if(s.tiles.isEmpty()){
  if(c().ticks<s.next)return;
  Mob maker=nearest(p,20);
  if(c().requireMobs&&maker==null)return;
  s.dim=dimOf(l);s.end=c().ticks+interval(p,c().completeSeconds);
  double rotation=l.getRandom().nextDouble()*Math.PI*2;
  Set<BlockPos> used=new HashSet<>();
  for(int i=0;i<c().tileCount;i++){
   Vec3 g=null;
   for(int attempt=0;attempt<5&&g==null;attempt++){
    double a=rotation+i*Math.PI*2/c().tileCount+attempt*.35;
    double r=2.5+(i%2);
    Vec3 v=groundAt(l,p.getX()+Math.cos(a)*r,p.getY(),p.getZ()+Math.sin(a)*r);
    if(v!=null&&!used.contains(BlockPos.containing(v)))g=v;
   }
   if(g==null)continue;
   Tile tile=new Tile();tile.at=g;used.add(BlockPos.containing(g));
   BlockPos under=BlockPos.containing(g).below();
   if(change(l,under,blockById("orange_concrete").defaultBlockState(),interval(p,c().completeSeconds)+60))tile.block=under;
   s.tiles.add(tile);
   if(maker!=null)line(l,center(maker),g.add(0,.1,0),mainDust());
  }
  if(s.tiles.isEmpty()){s.next=c().ticks+40;return;}
  overlay(p,"Step on every marked tile before time runs out!");chime(p,p.position(),1f);
 }
 for(Tile tile:s.tiles){
  if(!tile.done&&p.onGround()&&hd(p.position(),tile.at)<.95&&Math.abs(p.getY()-tile.at.y)<1.2){
   tile.done=true;
   if(tile.block!=null){
    Config.Change ch=findChange(l,tile.block);
    BlockState green=blockById("lime_concrete").defaultBlockState();
    if(ch!=null&&l.setBlock(tile.block,green,3))ch.replacement=blockId(green);
   }
   chime(p,tile.at,1.2f+.1f*done(s));
  }
  if(every(6))ring(l,tile.at,.6,tile.done?dust(c().completedColor):dust(c().dangerColor));
 }
 if(done(s)==s.tiles.size()){
  s.completed++;clearTiles(l,s);
  finish(p,s);
  burst(l,p.position(),5);
  for(Mob m:foes(p,6)){stun(m,60);hit(p,m,4);}
  ExperienceOrb.award(l,p.position(),3);
  overlay(p,"Pattern completed! Nearby hostile mobs are stunned.");
 }else if(c().ticks>=s.end){
  boolean hurtPlayer=false;
  List<Tile> left=new ArrayList<>(s.tiles);clearTiles(l,s);finish(p,s);
  for(Tile tile:left)if(!tile.done){
   particles(l,ParticleTypes.EXPLOSION,tile.at.x,tile.at.y+.5,tile.at.z,1,.2);
   sound(l,tile.at,SoundEvents.GENERIC_EXPLODE.value(),1.5f);
   if(p.position().distanceTo(tile.at)<3)hurtPlayer=true;
  }
  if(hurtPlayer)punish(p,c().eruptionDamage);
  for(Mob m:foes(p,16))effect(m,MobEffects.SPEED,100,0);
  overlay(p,hurtPlayer?"The unfinished pattern erupted!":"The pattern erupted and empowered nearby mobs!");
 }
}
static int done(S s){int n=0;for(Tile t:s.tiles)if(t.done)n++;return n;}
static void clearTiles(ServerLevel l,S s){for(Tile t:s.tiles)if(t.block!=null)expire(l,t.block);s.tiles.clear();}
static void finish(ServerPlayer p,S s){s.next=c().ticks+interval(p,c().patternSeconds);}
public static void leave(UUID id){
 S s=states.remove(id);
 if(s!=null)for(Tile t:s.tiles)if(t.block!=null)for(Config.Change ch:c().changes)
  if(ch.dim.equals(s.dim)&&ch.pos==t.block.asLong())ch.expires=c().ticks;
}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))leave(id);states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 if(s.tiles.isEmpty())return List.of("Patterns completed: "+s.completed,"Waiting for the next tile pattern");
 return List.of("Step on tiles: "+done(s)+" / "+s.tiles.size(),"Time left: "+time(s.end-c().ticks));
}

static void touchTemporary(ServerPlayer p,BlockPos pos){}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(!(level instanceof ServerLevel l)||findChange(l,pos)==null)return true;
  if(player instanceof ServerPlayer p&&active(p)){
   try{touchTemporary(p,pos);}catch(Exception ex){LOG.error("Challenge block error",ex);}
  }
  return false;
 });

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
