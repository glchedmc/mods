package dev.glchd.sleepingmobs;
import dev.glchd.sleepingmobs.core.*;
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
import static dev.glchd.sleepingmobs.ChallengeMod.*;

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

static final class M{Mob mob;boolean asleep;long awakeUntil;UUID chaser;}
static final Map<UUID,M> tracked=new HashMap<>();
static final Map<UUID,Long> noiseCooldown=new HashMap<>();
static boolean eligible(Mob m){return m.isAlive()&&m instanceof Enemy&&!boss(m)&&!m.isNoAi();}
static void trackMob(Mob m){
 if(tracked.containsKey(m.getUUID()))return;
 M x=new M();x.mob=m;
 int hash=Math.floorMod(m.getUUID().hashCode(),100);
 if(hash>=c().sleepPercent){x.asleep=false;x.awakeUntil=Long.MAX_VALUE;}
 else x.asleep=true;
 tracked.put(m.getUUID(),x);
}
public static void serverTick(MinecraftServer s){
 long now=c().ticks;
 if(now%10==0){
  for(ServerPlayer p:s.getPlayerList().getPlayers())if(active(p))
   for(Mob m:mobs(p.level(),p.position(),40))if(eligible(m))trackMob(m);
 }
 Iterator<Map.Entry<UUID,M>> it=tracked.entrySet().iterator();
 while(it.hasNext()){
  M x=it.next().getValue();Mob m=x.mob;
  if(!m.isAlive()||m.isRemoved()){cleanup(m);it.remove();continue;}
  ServerLevel l=(ServerLevel)m.level();
  ServerPlayer nearest=null;double best=Double.MAX_VALUE;
  for(ServerPlayer p:l.players()){
   if(!active(p))continue;
   double d=p.distanceToSqr(m);
   if(d<best){best=d;nearest=p;}
  }
  if(nearest==null||best>64*64){cleanup(m);it.remove();continue;}
  if(x.asleep){
   double wake=c().wakeDistance*Math.min(1.5,Math.sqrt(intensity(nearest)));
   if(nearest.isShiftKeyDown())wake*=.6;
   if(best<=wake*wake){
    pendingWake.add(new Wake(m,nearest));
    continue;
   }
   m.setTarget(null);m.setAggressive(false);m.getNavigation().stop();
   modifier(m,Attributes.MOVEMENT_SPEED,"sleep",-.95,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
   Vec3 v=m.getDeltaMovement();
   if(m.onGround())m.setDeltaMovement(0,Math.min(0,v.y),0);
   else if(!m.isNoGravity()&&m.getY()==m.getY())m.setDeltaMovement(v.x*.3,v.y,v.z*.3);
   if((now+Math.floorMod(m.getId(),20))%20==0)
    particles(l,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.35,m.getZ(),3,.12);
  }else if(x.awakeUntil!=Long.MAX_VALUE&&now>=x.awakeUntil){
   double wake=c().wakeDistance+3;
   if(best>wake*wake){
    x.asleep=true;x.chaser=null;
    particles(l,ParticleTypes.POOF,m.getX(),m.getY()+m.getBbHeight()+.2,m.getZ(),4,.2);
   }else x.awakeUntil=now+100;
  }
 }
 if(!pendingWake.isEmpty()){
  List<Wake> list=new ArrayList<>(pendingWake);pendingWake.clear();
  for(Wake w:list)wakeGroup(w.mob,w.player);
 }
}
record Wake(Mob mob,ServerPlayer player){}
static final List<Wake> pendingWake=new ArrayList<>();
static void wakeGroup(Mob first,ServerPlayer p){
 M start=tracked.get(first.getUUID());
 if(start==null||!start.asleep)return;
 ServerLevel l=(ServerLevel)first.level();
 ArrayDeque<Mob> queue=new ArrayDeque<>();queue.add(first);
 Set<UUID> seen=new HashSet<>();seen.add(first.getUUID());
 int count=0;
 while(!queue.isEmpty()&&count<40){
  Mob m=queue.removeFirst();M x=tracked.get(m.getUUID());
  if(x==null||!x.asleep)continue;
  x.asleep=false;x.awakeUntil=c().ticks+c().awakeSeconds*20L;
  x.chaser=p.getUUID();
  cleanup(m);m.setTarget(p);
  m.getNavigation().moveTo(p,1.1);
  count++;
  particles(l,ParticleTypes.ANGRY_VILLAGER,m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),2,.2);
  for(Mob other:mobs(l,m.position(),c().groupRadius)){
   M o=tracked.get(other.getUUID());
   if(o!=null&&o.asleep&&seen.add(other.getUUID())){
    if(count<8)line(l,m.position().add(0,m.getBbHeight(),0),other.position().add(0,other.getBbHeight(),0),dust(c().effectColor));
    queue.addLast(other);
   }
  }
 }
 sound(l,first.position(),SoundEvents.NOTE_BLOCK_PLING.value(),1.6f);
 overlay(p,count==1?"A hostile mob woke up!":"A group of "+count+" hostile mobs woke up!");
}
static void cleanup(Mob m){removeModifier(m,Attributes.MOVEMENT_SPEED,"sleep");}
static void makeNoise(ServerPlayer p,double radius){
 long now=c().ticks;
 if(now<noiseCooldown.getOrDefault(p.getUUID(),0L))return;
 noiseCooldown.put(p.getUUID(),now+5);
 double r=Logic.noiseRadius(radius,intensity(p),p.isShiftKeyDown(),c().sneakBonus);
 if(r<=0)return;
 for(Mob m:mobs(p.level(),p.position(),r)){
  if(!eligible(m))continue;
  trackMob(m);
  M x=tracked.get(m.getUUID());
  if(x.asleep)wakeGroup(m,p);
  else if(x.awakeUntil!=Long.MAX_VALUE&&m.distanceToSqr(p)<r*r)x.awakeUntil=Math.max(x.awakeUntil,now+100);
 }
}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(p.isSprinting()&&t.moved>.01&&c().ticks%10==0)makeNoise(p,9);
 else if(t.jumped)makeNoise(p,6);
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){makeNoise(p,12);}
static boolean bypass;
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(server()==null||!c().enabled)return true;
 if(source.getEntity() instanceof Mob m){
  M x=tracked.get(m.getUUID());
  if(x!=null&&x.asleep)return false;
 }
 if(!bypass&&e instanceof Mob m&&source.getEntity() instanceof ServerPlayer p&&active(p)){
  M x=tracked.get(m.getUUID());
  if(x!=null&&x.asleep){
   wakeGroup(m,p);
   if(c().firstHitBonus&&source.getDirectEntity()==p){
    bypass=true;
    try{
     // The mob is awake now; apply the stronger opening attack once.
     p.sendOverlayMessage(Component.literal("Surprise attack!"));
    }finally{bypass=false;}
    bypass=true;
    try{m.hurtServer((ServerLevel)m.level(),source,amount*1.5f);}
    finally{bypass=false;}
    return false;
   }
  }else if(x!=null&&x.awakeUntil!=Long.MAX_VALUE)x.awakeUntil=c().ticks+c().awakeSeconds*20L;
 }
 return true;
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(source.getEntity() instanceof ServerPlayer p&&active(p)&&e!=p){
  noiseCooldown.remove(p.getUUID());makeNoise(p,12);
 }
}
public static void leave(UUID id){noiseCooldown.remove(id);}
public static void clear(){for(M x:tracked.values())cleanup(x.mob);tracked.clear();noiseCooldown.clear();pendingWake.clear();}
public static List<String> hud(ServerPlayer p){
 int asleep=0,awake=0;
 for(M x:tracked.values())if(x.mob.level()==p.level()&&x.mob.distanceToSqr(p)<40*40){
  if(x.asleep)asleep++;else awake++;
 }
 return List.of("Sleeping mobs nearby: "+asleep,"Awake hostile mobs: "+awake,
  p.isShiftKeyDown()?"Sneaking: keep quiet":"Sneak to pass sleeping groups");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(player instanceof ServerPlayer p&&!level.isClientSide()&&active(p)&&!p.getItemInHand(hand).isEmpty())
   makeNoise(p,8);
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

public static void reset(){clear();}
}
