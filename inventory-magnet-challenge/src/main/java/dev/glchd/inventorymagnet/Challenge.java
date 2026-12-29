package dev.glchd.inventorymagnet;
import dev.glchd.inventorymagnet.core.*;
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
import static dev.glchd.inventorymagnet.ChallengeMod.*;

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

static final class S{long nextPulse;int collected;int pulled;boolean loaded;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static int used(ServerPlayer p){
 int n=0;for(int i=0;i<36;i++)if(!p.getInventory().getItem(i).isEmpty())n++;
 return n;
}
static boolean overloaded(ServerPlayer p){return Logic.overloaded(used(p),c().fullThreshold);}
static List<ItemEntity> items(ServerPlayer p){
 ServerLevel l=p.level();double r=c().radius;
 return l.getEntitiesOfClass(ItemEntity.class,p.getBoundingBox().inflate(r),it->it.isAlive()&&!it.getItem().isEmpty()
  &&it.distanceToSqr(p)<=r*r&&it.getAge()>=10
  &&!(it.hasPickUpDelay())
  &&(c().throughWalls||p.hasLineOfSight(it)));
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;
 boolean paused=c().sneakPause&&p.isShiftKeyDown();
 if(now%2==0){
  List<ItemEntity> list=paused?List.of():items(p);
  s.pulled=list.size();
  int shown=0;
  for(ItemEntity it:list){
   Vec3 target=p.position().add(0,.8,0);
   Vec3 d=target.subtract(it.position());
   double dist=d.length();
   if(dist<.2)continue;
   double speed=Math.min(.9,(.22+dist*.055)*c().pull/100.0);
   Vec3 v=d.normalize().scale(Math.min(speed,dist*.8));
   launch(it,new Vec3(v.x,v.y+.04,v.z));
   if(now%4==0&&shown++<8)line(l,it.position(),it.position().add(d.scale(.35)),dust(c().effectColor));
  }
 }
 if(overloaded(p)){
  if(s.nextPulse==0)s.nextPulse=now+60;
  if(now%10==0)ring(l,p.position(),1.2,dust(c().dangerColor));
  if(now>=s.nextPulse&&!paused){
   pulse(p);s.nextPulse=now+Logic.pulseTicks(c().pulseSeconds,intensity(p));
  }
 }else s.nextPulse=0;
}
static void pulse(ServerPlayer p){
 ServerLevel l=p.level();
 ring(l,p.position(),2,dust(c().dangerColor));
 ring(l,p.position(),4,dust(c().dangerColor));
 ring(l,p.position(),Math.min(8,c().mobRadius),dust(c().dangerColor));
 sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_RESONATE,.5f);
 int n=0;
 for(Mob m:mobs(l,p.position(),c().mobRadius)){
  if(boss(m))continue;
  Vec3 d=p.position().subtract(m.position());
  double dist=d.length();if(dist<1.2)continue;
  Vec3 h=flat(m.position(),p.position());
  double speed=Math.min(1.6,(.45+dist*.065)*Math.sqrt(intensity(p)));
  speed=Math.min(speed,dist*.45);
  launch(m,new Vec3(h.x*speed,m.onGround()?.32:Math.max(.1,m.getDeltaMovement().y),h.z*speed));
  m.setTarget(p);
  line(l,m.position().add(0,m.getBbHeight()*.5,0),p.position().add(0,1,0),dust(c().dangerColor));
  n++;
 }
 overlay(p,n>0?"Inventory overload! Your magnet pulled "+n+" hostile mob"+(n==1?"":"s")+" toward you.":"Inventory overload! Store or discard items to stop magnetic pulses.");
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 String second=overloaded(p)?"MAGNET OVERLOAD - pulse in "+time(s.nextPulse-c().ticks)
  :(c().sneakPause&&p.isShiftKeyDown())?"Magnet paused while sneaking":"Items being pulled: "+s.pulled;
 return List.of("Inventory "+used(p)+"/36 "+bar(used(p),36),second);
}

public static void init(){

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
