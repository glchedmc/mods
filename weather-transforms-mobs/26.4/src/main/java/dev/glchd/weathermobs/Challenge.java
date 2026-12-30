package dev.glchd.weathermobs;
import dev.glchd.weathermobs.core.*;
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
import static dev.glchd.weathermobs.ChallengeMod.*;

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

static final String[] MODES={"Normal","Rain","Snow","Thunderstorm","Ember"};
static final class E{Mob mob;int mode;long seen,next;}
static final Map<UUID,E> changed=new HashMap<>();
static int mode(ServerLevel l,BlockPos pos){
 if(!l.canHaveWeather()){
  if(!c().otherDimensions)return 0;
  return Logic.dimensionPhase(c().ticks);
 }
 if(!l.isRaining())return 0;
 BlockPos at=pos.above();
 if(c().shelter&&l.isLoaded(at)&&!l.canSeeSky(at))return 0;
 var precipitation=l.precipitationAt(pos);
 if(precipitation==net.minecraft.world.level.biome.Biome.Precipitation.NONE)return 0;
 if(l.isThundering()&&c().storm)return 3;
 if(precipitation==net.minecraft.world.level.biome.Biome.Precipitation.SNOW)return c().snow?2:0;
 return c().rain?1:0;
}
static int color(int mode){
 return switch(mode){case 1->c().effectColor;case 2->c().snowColor;case 3->c().stormColor;case 4->c().emberColor;default->c().effectColor;};
}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(c().ticks%10!=0)return;
 ServerLevel l=p.level();
 for(Mob m:mobs(l,p.position(),c().radius)){
  if(boss(m))continue;
  int mode=mode(l,m.blockPosition());
  E e=changed.get(m.getUUID());
  if(mode==0){if(e!=null){release(e);changed.remove(m.getUUID());}continue;}
  if(e==null){e=new E();e.mob=m;e.next=c().ticks+60;changed.put(m.getUUID(),e);}
  e.mode=mode;e.seen=c().ticks;
  double power=intensity(p);
  modifier(m,Attributes.MOVEMENT_SPEED,"weather_speed",(mode==1||mode==3)?Math.min(.8,(mode==1?.2:.3)*power):0,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
  particles(l,dust(color(mode)),m.getX(),m.getY()+m.getBbHeight()*.65,m.getZ(),4,.35);
  if(mode==1&&c().ticks%40==0)m.heal((float)Math.min(4,.5*power));
  if(mode==4)effect(m,MobEffects.FIRE_RESISTANCE,25,0);
  if(c().ticks<e.next||m.isNoAi())continue;
  e.next=c().ticks+Math.max(30,Math.round(c().abilitySeconds*20/Math.sqrt(power)));
  if(!m.hasLineOfSight(p))continue;
  double d=m.distanceTo(p);
  if(d>10)continue;
  if(mode==2&&d<=8){
   effect(p,MobEffects.SLOWNESS,60,power>=2?1:0);
   line(l,m.position().add(0,1,0),p.position().add(0,1,0),ParticleTypes.SNOWFLAKE);
   ring(l,m.position(),1.5,dust(c().snowColor));
  }else if(mode==3&&d<=9){
   Vec3 a=m.position().add(0,m.getBbHeight(),0),b=p.position().add(0,1,0);
   line(l,a,b,dust(c().stormColor));
   particles(l,ParticleTypes.ELECTRIC_SPARK,p.getX(),p.getY()+1,p.getZ(),15,.4);
   sound(l,p.position(),SoundEvents.LIGHTNING_BOLT_IMPACT,1.6f);
   hurt(p,(float)Math.min(6,1.5*power));
   // Electric charge also jumps to one nearby passive animal without starting fires.
   for(var animal:l.getEntitiesOfClass(net.minecraft.world.entity.animal.Animal.class,p.getBoundingBox().inflate(3),a2->a2.isAlive())){
    line(l,p.position().add(0,1,0),animal.position().add(0,.5,0),dust(c().stormColor));
    break;
   }
  }else if(mode==4&&d<=5){
   ring(l,m.position(),2,ParticleTypes.FLAME);
   p.igniteForSeconds((float)Math.min(4,1+power));
   line(l,m.position().add(0,.5,0),p.position().add(0,.5,0),dust(c().emberColor));
  }else if(mode==1&&d>3&&d<=10&&m.onGround()){
   Vec3 h=flat(m.position(),p.position());
   launch(m,new Vec3(h.x*Math.min(1,.55*Math.sqrt(power)),.22,h.z*Math.min(1,.55*Math.sqrt(power))));
   particles(l,ParticleTypes.SPLASH,m.getX(),m.getY()+.2,m.getZ(),18,.4);
  }
 }
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(!c().enabled||!(e instanceof ServerPlayer p)||!active(p))return;
 Entity a=source.getEntity();if(a==null)return;
 E state=changed.get(a.getUUID());if(state==null)return;
 if(state.mode==2){
  effect(p,MobEffects.SLOWNESS,(int)Math.min(160,80*intensity(p)),0);
  particles(p.level(),ParticleTypes.SNOWFLAKE,p.getX(),p.getY()+1,p.getZ(),15,.4);
 }
}
static void release(E e){removeModifier(e.mob,Attributes.MOVEMENT_SPEED,"weather_speed");}
public static void serverTick(MinecraftServer s){
 if(c().ticks%20!=0)return;
 Iterator<E> it=changed.values().iterator();
 while(it.hasNext()){E e=it.next();if(!e.mob.isAlive()||e.mob.isRemoved()||c().ticks-e.seen>40){release(e);it.remove();}}
}
public static void stop(){for(E e:changed.values())release(e);clear();}
public static void clear(){changed.clear();}
public static List<String> hud(ServerPlayer p){
 int mode=mode(p.level(),p.blockPosition());
 String text=switch(mode){
  case 1->"Mobs heal and dash forward";
  case 2->"Mobs freeze and slow you";
  case 3->"Mobs fire electric arcs";
  case 4->"Mobs spread fire";
  default->p.level().isRaining()&&c().shelter?"Sheltered or unaffected by weather":"Mobs behave normally";
 };
 return List.of("Weather form: "+MODES[mode],text);
}

public static void init(){

}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}

public static void reset(){clear();}
}
