package dev.glchd.landingshockwaves;
import dev.glchd.landingshockwaves.core.*;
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
import static dev.glchd.landingshockwaves.ChallengeMod.*;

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

static final class S{boolean air;double peak,start;long last;}
static final class Wave{ServerLevel level;Vec3 center;double radius;int age,color;}
static final Map<UUID,S> states=new HashMap<>();
static final List<Wave> waves=new ArrayList<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();
 if(p.isInWater()||p.isInLava()||p.onClimbable()||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying){
  s.air=false;s.peak=p.getY();return;
 }
 if(t.pos!=null&&t.pos.distanceTo(p.position())>8){s.air=false;s.peak=p.getY();return;}
 if(!p.onGround()){
  if(!s.air){s.air=true;s.peak=t.pos==null?p.getY():Math.max(p.getY(),t.pos.y);}
  s.peak=Math.max(s.peak,p.getY());
  return;
 }
 if(s.air){
  s.air=false;
  double fall=Math.max(0,s.peak-p.getY());
  s.peak=p.getY();
  if(fall<c().minFall||fall<.05)return;
  if(c().sneakSafe&&p.isShiftKeyDown()&&fall<4)return;
  if(c().ticks-s.last<5&&s.last!=0)return;
  s.last=c().ticks;
  wave(p,fall);
 }
}
static void wave(ServerPlayer p,double fall){
 ServerLevel l=p.level();
 double power=Logic.power(fall);
 double r=Math.min(16,c().radius+Math.min(8,power*1.6));
 double force=Logic.force(fall,c().strength/100.0,intensity(p));
 int n=0;
 for(Entity e:l.getEntitiesOfClass(Entity.class,p.getBoundingBox().inflate(r,3,r),e->e.isAlive()&&e!=p)){
  if(e.distanceToSqr(p)>r*r+4)continue;
  boolean hostile=e instanceof Mob&&e instanceof Enemy&&!boss(e);
  boolean item=c().pushItems&&e instanceof ItemEntity;
  boolean animal=c().pushAnimals&&e instanceof Mob&&!(e instanceof Enemy)&&!e.hasPassenger(p);
  if(!hostile&&!item&&!animal)continue;
  double dx=e.getX()-p.getX(),dz=e.getZ()-p.getZ();
  double dist=Math.sqrt(dx*dx+dz*dz);if(dist>r)continue;
  double falloff=1-.55*(dist/r);
  Vec3 h=flat(p.position(),e.position());
  double f=force*falloff*(item?.8:1);
  launch(e,new Vec3(h.x*f,.2+Math.min(.65,f*.35),h.z*f));
  n++;
 }
 if(c().bigLandingNoise&&fall>=4){
  for(Mob m:mobs(l,p.position(),Math.min(32,r*2.5))){
   if(!boss(m)){m.setTarget(p);m.getNavigation().moveTo(p,1.15);}
  }
 }
 Wave w=new Wave();w.level=l;w.center=p.position();w.radius=r;w.color=fall>=4?c().bigColor:c().effectColor;
 if(waves.size()<40)waves.add(w);
 particles(l,ParticleTypes.CLOUD,p.getX(),p.getY()+.1,p.getZ(),fall>=4?16:5,.4);
 sound(l,p.position(),SoundEvents.WIND_CHARGE_BURST.value(),(float)Math.max(.5,1.5-fall*.1));
 if(fall>=4)overlay(p,"Big landing! "+fmt(fall)+" blocks - "+n+" "+(n==1?"object":"objects")+" pushed");
}
public static void serverTick(MinecraftServer server){
 Iterator<Wave> it=waves.iterator();
 while(it.hasNext()){
  Wave w=it.next();w.age++;
  if(w.age%2==0){
   double r=w.radius*Math.min(1,w.age/10.0);
   ring(w.level,w.center,Math.max(.4,r),dust(w.color));
  }
  if(w.age>=10)it.remove();
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();waves.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 double fall=s.air?Math.max(0,s.peak-p.getY()):0;
 return List.of(s.air?"Falling: "+fmt(fall)+" blocks":"Every landing creates a shockwave",
  c().sneakSafe&&p.isShiftKeyDown()?"Sneaking: small landings are soft":"Higher falls make stronger waves");
}

public static void init(){

}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
