package dev.glchd.mobtowers;
import dev.glchd.mobtowers.core.*;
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
import static dev.glchd.mobtowers.ChallengeMod.*;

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


static final class S{long next;}
static final Map<UUID,S> states=new HashMap<>();
static final Map<UUID,UUID> riders=new LinkedHashMap<>();
static final Map<UUID,UUID> towers=new HashMap<>();
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){s=new S();s.next=c().ticks+60;states.put(p.getUUID(),s);}
 return s;
}
static boolean suitable(Mob m){
 String id=entityId(m);
 return !boss(m)&&!id.equals("minecraft:ghast")&&!id.equals("minecraft:phantom")&&!id.equals("minecraft:blaze")
 &&!id.equals("minecraft:ravager")&&!id.equals("minecraft:enderman")&&m.getBbWidth()<2.1f;
}
static List<Mob> members(Mob base){
 List<Mob> out=new ArrayList<>();out.add(base);
 Entity cur=base;
 for(int i=0;i<8;i++){
  Entity next=null;
  for(Entity e:cur.getPassengers())if(riders.containsKey(e.getUUID())){next=e;break;}
  if(!(next instanceof Mob m))break;
  out.add(m);cur=m;
 }
 return out;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();
 if(c().ticks>=s.next){
  s.next=c().ticks+interval(p,c().stackSeconds);
  List<Mob> fs=foes(p,18);
  Mob base=null;
  for(Mob m:fs){
   if(!suitable(m)||m.isPassenger())continue;
   if(towers.containsKey(m.getUUID())){
    if(c().growTowers&&members(m).size()<c().maxHeight){base=m;break;}
    continue;
   }
   if(m.getPassengers().isEmpty()){base=m;break;}
  }
  if(base!=null){
   List<Mob> current=members(base);Mob top=current.get(current.size()-1);
   int height=current.size();
   for(Mob m:fs){
    if(height>=c().maxHeight)break;
    if(m==base||!suitable(m)||m.isPassenger()||!m.getPassengers().isEmpty()||towers.containsKey(m.getUUID()))continue;
    if(m.distanceTo(base)>10)continue;
    BlockPos q=BlockPos.containing(base.getX(),base.getY()+height*base.getBbHeight(),base.getZ());
    if(!passable(l,q)||!passable(l,q.above()))break;
    Vec3 old=m.position();
    m.teleportTo(top.getX(),top.getY()+top.getBbHeight(),top.getZ());
    if(m.startRiding(top,true,true)){
     riders.put(m.getUUID(),top.getUUID());towers.put(base.getUUID(),p.getUUID());height++;
     line(l,old.add(0,.5,0),center(m),mainDust());top=m;
    }else m.teleportTo(old.x,old.y,old.z);
    if(towers.containsKey(base.getUUID())&&!c().growTowers)break;
   }
   if(height>1){
    effect(base,MobEffects.SPEED,interval(p,c().stackSeconds),0);
    chime(p,base.position(),.7f);
   }
  }
 }
 if(every(10)){
  for(Map.Entry<UUID,UUID> en:towers.entrySet())if(en.getValue().equals(p.getUUID())){
   Mob b=mob(p,en.getKey());
   if(b!=null)ring(l,b.position(),.8,dust(c().warningColor));
  }
 }
 riders.entrySet().removeIf(en->{
  Entity e=findEntity(en.getKey());
  if(e==null||!e.isAlive())return true;
  return false;
 });
 towers.keySet().removeIf(id->{
  Entity e=findEntity(id);
  return !(e instanceof Mob m)||!m.isAlive()||members(m).size()<2;
 });
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(extra||!c().enabled)return;
 ServerPlayer p=attacker(source);
 if(p==null||!(e instanceof Mob base)||!towers.containsKey(base.getUUID()))return;
 List<Mob> all=members(base);
 towers.remove(base.getUUID());
 for(int i=all.size()-1;i>=1;i--){
  Mob m=all.get(i);m.stopRiding();riders.remove(m.getUUID());
 }
 for(int i=0;i<all.size();i++){
  Mob m=all.get(i);double a=i*Math.PI*2/all.size();
  stun(m,50);
  launch(m,new Vec3(Math.cos(a)*.55,.4,Math.sin(a)*.55));
  if(i>0)hit(p,m,Logic.fallDamage(c().toppleDamage,i));
 }
 burst(p.level(),base.position(),2);
 sound(p.level(),base.position(),SoundEvents.ANVIL_LAND,1.4f);
 overlay(p,"Tower toppled!");
}
static void cleanup(){
 for(UUID id:new ArrayList<>(riders.keySet())){
  Entity e=findEntity(id);
  UUID below=riders.get(id);
  if(e!=null&&e.getVehicle()!=null&&e.getVehicle().getUUID().equals(below))e.stopRiding();
 }
 riders.clear();towers.clear();states.clear();
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){cleanup();}
public static List<String> hud(ServerPlayer p){
 int count=0,tallest=0;
 for(UUID id:towers.keySet()){Mob m=mob(p,id);if(m!=null&&m.distanceTo(p)<32){count++;tallest=Math.max(tallest,members(m).size());}}
 return List.of("Nearby mob towers: "+count,"Tallest tower: "+tallest,"Hit the marked bottom mob to topple");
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
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
