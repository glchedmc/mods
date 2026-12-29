package dev.glchd.miningnoise;
import dev.glchd.miningnoise.core.*;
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
import static dev.glchd.miningnoise.ChallengeMod.*;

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

static final class S{double noise;Vec3 heard;long lastHeard,cooldown,lastShow;int alerted;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void add(ServerPlayer p,double amount){
 if(amount<=0||!active(p))return;
 S s=st(p);
 double a=Logic.noise(amount,intensity(p),p.isShiftKeyDown(),c().sneakPercent);
 if(a<=0)return;
 s.noise=Math.min(100,s.noise+a);s.heard=p.position();s.lastHeard=c().ticks;
 if(c().ticks%4==0||a>=10)ring(p.level(),p.position(),.6+s.noise/35,dust(s.noise>=70?c().loudColor:c().effectColor));
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){add(p,c().miningNoise);}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(source.getEntity() instanceof ServerPlayer p&&e!=p)add(p,c().fightNoise);
 else if(e instanceof ServerPlayer victim&&source.getEntity() instanceof Enemy)add(victim,c().fightNoise*.5);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;ServerLevel l=p.level();
 if(t.moved>.01&&p.isSprinting()&&now%10==0)add(p,c().sprintNoise);
 if(t.jumped)add(p,4);
 s.noise=Math.max(0,s.noise-.12);
 if(now%10!=0)return;
 if(s.noise<c().alertThreshold||s.heard==null||now-s.lastHeard>200){s.alerted=0;return;}
 double r=Logic.range(s.noise,c().radius);
 int count=0;
 for(Mob m:mobs(l,s.heard,r)){
  if(boss(m))continue;
  count++;
  if(m.hasLineOfSight(p)&&!p.isShiftKeyDown())m.setTarget(p);
  if(m.position().distanceToSqr(s.heard)>2.25){
   m.getNavigation().moveTo(s.heard.x,s.heard.y,s.heard.z,1.0+.15*Math.min(2,intensity(p)));
   Vec3 d=flat(m.position(),s.heard);
   double navSpeed=m.getAttributeValue(Attributes.MOVEMENT_SPEED);
   if(m.isNoAi())continue;
   if(m.distanceToSqr(s.heard)>9&&(!m.getNavigation().isInProgress())){
    Vec3 v=m.getDeltaMovement();
    launch(m,new Vec3(d.x*Math.max(.12,navSpeed),.05+Math.max(0,v.y),d.z*Math.max(.12,navSpeed)));
   }
  }
  if(now%20==0)particles(l,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.3,m.getZ(),3,.2);
 }
 s.alerted=count;
 if(s.noise>=99.9&&now>=s.cooldown){
  s.cooldown=now+400;
  sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,1f);
  ring(l,p.position(),3,dust(c().loudColor));
  if(c().reinforcements&&l.getDifficulty()!=net.minecraft.world.Difficulty.PEACEFUL){
   for(int i=0;i<16;i++){
    double ang=l.getRandom().nextDouble()*Math.PI*2;
    BlockPos base=p.blockPosition().offset((int)Math.round(Math.cos(ang)*10),0,(int)Math.round(Math.sin(ang)*10));
    boolean spawned=false;
    for(int dy=3;dy>=-3;dy--){
     BlockPos q=base.offset(0,dy,0);
     if(!l.isLoaded(q)||!l.isLoaded(q.above())||!l.isLoaded(q.below()))continue;
     if(l.getBlockState(q).isAir()&&l.getBlockState(q.above()).isAir()
       &&l.getBlockState(q.below()).isFaceSturdy(l,q.below(),Direction.UP)
       &&l.getFluidState(q.below()).isEmpty()){
      EntityType<? extends Mob> spawnType=l.dimension()==Level.END?EntityTypes.ENDERMAN:l.dimension()==Level.NETHER?EntityTypes.MAGMA_CUBE:EntityTypes.HUSK;
      Entity e=spawnType.spawn(l,q,EntitySpawnReason.EVENT);
      if(e instanceof Mob m){m.setTarget(p);m.getNavigation().moveTo(p,1.1);particles(l,ParticleTypes.LARGE_SMOKE,e.getX(),e.getY()+1,e.getZ(),15,.4);}
      spawned=true;break;
     }
    }
    if(spawned)break;
   }
  }
  overlay(p,"Too loud! Something heard you.");
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 return List.of("Noise "+bar(s.noise,100)+" "+(int)s.noise+"%",
  s.noise>=c().alertThreshold?"Mobs investigating: "+s.alerted:(p.isShiftKeyDown()?"Sneaking: quiet movement":"Quiet - below alert threshold"));
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
