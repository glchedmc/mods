package dev.glchd.gravitytides;
import dev.glchd.gravitytides.core.*;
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
import static dev.glchd.gravitytides.ChallengeMod.*;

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

static final String[] PHASES={"Normal gravity","Low gravity","Normal gravity","Heavy gravity"};
static final class E{LivingEntity entity;double modifier;}
static final Map<UUID,LivingEntity> affected=new HashMap<>();
static int lastPhase=-1;static long lastWarning=-1;
static int phase(){return (int)Math.floorMod(c().ticks/(c().phaseSeconds*20L),4L);}
static long remaining(){long d=c().phaseSeconds*20L;return d-Math.floorMod(c().ticks,d);}
static String nextName(){return PHASES[(phase()+1)%4];}
static int color(int ph){return ph==1?c().effectColor:ph==3?c().heavyColor:c().normalColor;}
public static void serverTick(MinecraftServer s){
 long now=c().ticks;
 if(now<c().graceUntil)return;
 int ph=phase();long rem=remaining();
 if(ph!=lastPhase){
  lastPhase=ph;lastWarning=-1;
  for(ServerPlayer p:s.getPlayerList().getPlayers())if(active(p)){
   ServerLevel l=p.level();
   overlay(p,"Gravity tide: "+PHASES[ph]);
   sound(l,p.position(),SoundEvents.BEACON_POWER_SELECT,ph==1?1.5f:ph==3?.6f:1f);
   ring(l,p.position(),1.5,dust(color(ph)));
   ring(l,p.position(),2.5,dust(color(ph)));
   particles(l,ph==3?ParticleTypes.CLOUD:ParticleTypes.END_ROD,p.getX(),p.getY()+.3,p.getZ(),18,.7);
  }
 }
 if(rem<=c().warningSeconds*20L){
  long sec=(rem+19)/20;
  if(sec!=lastWarning){
   lastWarning=sec;
   for(ServerPlayer p:s.getPlayerList().getPlayers())if(active(p)){
    ServerLevel l=p.level();
    ring(l,p.position(),.6+sec*.12,dust(color((ph+1)%4)));
    if(sec<=3||sec==c().warningSeconds)
     sound(l,p.position(),SoundEvents.NOTE_BLOCK_BELL.value(),(float)(.8+(5-Math.min(5,sec))*.12));
   }
  }
 }
 if(now%2!=0)return;
 Set<UUID> seen=new HashSet<>();
 for(ServerPlayer p:s.getPlayerList().getPlayers()){
  if(!active(p))continue;
  apply(p,ph,intensity(p));seen.add(p.getUUID());
  ServerLevel l=p.level();
  if(now%10==0){
   if(c().affectMobs){
    for(Mob m:l.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(24),m->m.isAlive()&&!boss(m))){
     apply(m,ph,intensity(p));seen.add(m.getUUID());
    }
   }
   if(ph!=0)particles(l,dust(color(ph)),p.getX(),p.getY()+(ph==1?.3:1.8),p.getZ(),4,.6);
  }else{
   for(UUID id:affected.keySet()){
    LivingEntity e=affected.get(id);
    if(e instanceof Mob&&e.level()==l&&e.isAlive()&&e.distanceToSqr(p)<26*26&&c().affectMobs)seen.add(id);
   }
  }
  if(c().affectItems&&ph!=0){
   for(ItemEntity it:l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(12),it->it.isAlive()&&!it.onGround()&&!it.isNoGravity())){
    Vec3 v=it.getDeltaMovement();
    if(ph==1&&v.y<0)it.setDeltaMovement(v.x,v.y+Math.min(-v.y,.025*Math.min(1.4,c().lowGravity/55.0)),v.z);
    else if(ph==3)it.setDeltaMovement(v.x,Math.max(-1.5,v.y-.015*c().highGravity/40.0),v.z);
   }
  }
 }
 Iterator<Map.Entry<UUID,LivingEntity>> it=affected.entrySet().iterator();
 while(it.hasNext()){
  var en=it.next();
  if(!seen.contains(en.getKey())||!en.getValue().isAlive()){restore(en.getValue());it.remove();}
 }
}
static void apply(LivingEntity e,int ph,double intensity){
 double g=Logic.gravity(ph,c().lowGravity,c().highGravity,intensity);
 if(ph==0){restore(e);affected.remove(e.getUUID());return;}
 affected.put(e.getUUID(),e);
 modifier(e,Attributes.GRAVITY,"tide_gravity",g,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
 double jump=ph==1?.15*Math.min(1.5,Math.sqrt(intensity)):ph==3?-.20*Math.min(1.5,Math.sqrt(intensity)):0;
 modifier(e,Attributes.JUMP_STRENGTH,"tide_jump",jump,AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
 double safe=ph==1&&c().cushionFalls?5:0;
 modifier(e,Attributes.SAFE_FALL_DISTANCE,"tide_safe",safe,AttributeModifier.Operation.ADD_VALUE);
}
static void restore(LivingEntity e){
 removeModifier(e,Attributes.GRAVITY,"tide_gravity");
 removeModifier(e,Attributes.JUMP_STRENGTH,"tide_jump");
 removeModifier(e,Attributes.SAFE_FALL_DISTANCE,"tide_safe");
}
public static void leave(UUID id){LivingEntity e=affected.remove(id);if(e!=null)restore(e);}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){for(LivingEntity e:affected.values())restore(e);affected.clear();lastPhase=-1;lastWarning=-1;}
public static List<String> hud(ServerPlayer p){
 long rem=remaining();
 return List.of("Gravity: "+PHASES[phase()],
  (rem<=c().warningSeconds*20L?"WARNING: ":"Next: ")+nextName()+" in "+time(rem));
}

public static void init(){

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
