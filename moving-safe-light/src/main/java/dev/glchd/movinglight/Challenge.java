package dev.glchd.movinglight;
import dev.glchd.movinglight.core.*;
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
import static dev.glchd.movinglight.ChallengeMod.*;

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

static final class S{
 Vec3 center,target;double angle;long exposed,targetUntil,lastSeen;
 final Set<Long> lights=new HashSet<>();ServerLevel level;
}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){
 S s=states.get(p.getUUID());
 if(s==null){
  s=new S();s.center=p.position();s.level=p.level();s.angle=(p.getYRot()*Math.PI/180);
  states.put(p.getUUID(),s);choose(p,s);
 }
 return s;
}
static void choose(ServerPlayer p,S s){
 ServerLevel l=p.level();s.angle+=.65+(Math.floorMod(c().ticks,7))*.08;
 double r=Math.min(c().range,Math.max(5,c().range*.65));
 double x=p.getX()+Math.cos(s.angle)*r,z=p.getZ()+Math.sin(s.angle)*r;
 Vec3 best=null;
 for(int dy=4;dy>=-5;dy--){
  BlockPos q=BlockPos.containing(x,s.center.y+dy,z);
  if(!l.isLoaded(q)||!l.isLoaded(q.below())||!l.isLoaded(q.above()))continue;
  if(l.getBlockState(q.below()).isFaceSturdy(l,q.below(),Direction.UP)
    &&l.getBlockState(q).getCollisionShape(l,q).isEmpty()
    &&l.getBlockState(q.above()).getCollisionShape(l,q.above()).isEmpty()){
   best=new Vec3(q.getX()+.5,q.getY(),q.getZ()+.5);break;
  }
 }
 s.target=best!=null?best:new Vec3(x,p.getY(),z);
 s.targetUntil=c().ticks+300;
}
static double horizontal(Vec3 a,Vec3 b){double x=a.x-b.x,z=a.z-b.z;return Math.sqrt(x*x+z*z);}
static boolean inside(ServerPlayer p,S s){return horizontal(p.position(),s.center)<=c().radius;}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;
 if(horizontal(p.position(),s.center)>c().range+40||Math.abs(p.getY()-s.center.y)>40){
  unlight(s);
  // A distant teleport relocates the light nearby without dropping it directly on the player.
  choose(p,s);s.center=s.target;choose(p,s);
  overlay(p,"The safe light moved to a new area. Follow its beam!");
 }
 if(now>=s.targetUntil||horizontal(s.center,s.target)<.7)choose(p,s);
 Vec3 d=s.target.subtract(s.center);double h=horizontal(s.center,s.target);
 double step=Logic.step(c().speed,intensity(p));
 if(h>1e-4){
  double f=Math.min(1,step/h);
  double nx=s.center.x+d.x*f,nz=s.center.z+d.z*f;
  double ny=s.center.y+Math.max(-.15,Math.min(.15,s.target.y-s.center.y));
  s.center=new Vec3(nx,ny,nz);
 }
 // Follow nearby terrain height so the circle remains visible on uneven ground.
 if(now%10==0){
  BlockPos cp=BlockPos.containing(s.center);
  for(int dy=2;dy>=-2;dy--){
   BlockPos q=cp.offset(0,dy,0);
   if(l.isLoaded(q)&&l.isLoaded(q.below())&&l.getBlockState(q).getCollisionShape(l,q).isEmpty()
      &&l.getBlockState(q.below()).isFaceSturdy(l,q.below(),Direction.UP)){
    s.target=new Vec3(s.target.x,Math.abs(s.target.y-q.getY())>4?q.getY():s.target.y,s.target.z);
    s.center=new Vec3(s.center.x,s.center.y+(q.getY()-s.center.y)*.5,s.center.z);
    break;
   }
  }
  updateLight(s);
 }
 if(now%10==0){
  double r=c().radius;int n=(int)Math.min(80,Math.max(28,r*6));
  for(int i=0;i<n;i++){
   double a=i*Math.PI*2/n;
   particles(l,dust(c().effectColor),s.center.x+Math.cos(a)*r,s.center.y+.15,s.center.z+Math.sin(a)*r,1,0);
  }
  for(int y=0;y<8;y++)particles(l,dust(c().effectColor),s.center.x,s.center.y+y*.7,s.center.z,1,.06);
 }
 boolean safe=inside(p,s);
 if(safe){
  if(s.exposed>=c().exposureSeconds*20L&&s.exposed>0){
   overlay(p,"You are back in the safe light.");
   for(Mob m:mobs(l,s.center,c().mobRadius))if(!boss(m)&&m.getTarget()==p){m.setTarget(null);m.getNavigation().stop();}
  }
  s.exposed=0;
  if(c().healing&&now%60==0)p.heal(1);
  if(c().repel&&now%10==0){
   for(Mob m:mobs(l,s.center,c().radius+1)){
    if(boss(m))continue;
    if(horizontal(m.position(),s.center)<c().radius){
     Vec3 out=flat(s.center,m.position());
     launch(m,new Vec3(out.x*.45,.18,out.z*.45));
     if(m.getTarget()==p)m.setTarget(null);
    }
   }
  }
 }else{
  s.exposed++;
  long grace=c().exposureSeconds*20L;
  if(s.exposed==grace+1){
   overlay(p,"You left the safe light! Hostile mobs can find you.");
   sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,1.1f);
  }
  if(s.exposed>grace){
   if(now%10==0){
    for(Mob m:mobs(l,p.position(),c().mobRadius)){
     if(boss(m)||m.isNoAi())continue;
     m.setTarget(p);m.getNavigation().moveTo(p,1.05+.1*Math.min(2,intensity(p)));
    }
    Vec3 dir=flat(p.position(),s.center);
    line(l,p.position().add(0,.2,0),p.position().add(dir.x*3,.2,dir.z*3),dust(c().dangerColor));
   }
   if(c().damage>0&&s.exposed%20==0)hurt(p,(float)Math.min(10,c().damage*intensity(p)));
  }
 }
}
static void updateLight(S s){
 ServerLevel l=s.level;Set<Long> desired=new HashSet<>();
 if(c().actualLight){
  BlockPos q=BlockPos.containing(s.center.x,s.center.y+1,s.center.z);
  if(l.isLoaded(q)&&!l.isOutsideBuildHeight(q)){
   Config.Change existing=findChange(l,q);
   if(existing!=null&&s.lights.contains(q.asLong()))desired.add(q.asLong());
   else if(existing!=null&&existing.replacement.equals("minecraft:light")){
    // Another player's light already illuminates this position.
   }else if(existing==null&&l.getBlockState(q).isAir()&&c().changes.size()<1200){
    BlockState old=l.getBlockState(q),light=Blocks.LIGHT.defaultBlockState();
    Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=q.asLong();ch.original=blockId(old);
    ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();ch.originalState=old;
    ch.replacement=blockId(light);ch.expires=c().ticks+40;
    if(l.setBlock(q,light,2)){c().changes.add(ch);desired.add(q.asLong());}
   }
   if(desired.contains(q.asLong())){Config.Change ch=findChange(l,q);if(ch!=null)ch.expires=c().ticks+40;}
  }
 }
 for(long n:s.lights)if(!desired.contains(n))expire(l,n);
 s.lights.clear();s.lights.addAll(desired);
}
static void expire(ServerLevel l,long n){
 if(c()==null||l==null)return;
 Config.Change ch=findChange(l,BlockPos.of(n));
 if(ch!=null&&ch.replacement.equals("minecraft:light"))ch.expires=c().ticks;
}
static void unlight(S s){for(long n:s.lights)expire(s.level,n);s.lights.clear();}
public static void leave(UUID id){S s=states.remove(id);if(s!=null)unlight(s);}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void stop(){clear();}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);double d=horizontal(p.position(),s.center);
 if(inside(p,s))return List.of("Inside the safe light","Distance from center: "+fmt(d)+" / "+c().radius);
 String status=s.exposed<=c().exposureSeconds*20L?"Move into the light!":"EXPOSED - hostile mobs are hunting you";
 return List.of(status,"Return to light: "+fmt(Math.max(0,d-c().radius))+" blocks "+direction(p,s.center));
}
static String direction(ServerPlayer p,Vec3 target){
 double dx=target.x-p.getX(),dz=target.z-p.getZ();
 String ns=Math.abs(dz)>Math.abs(dx)*.4?(dz<0?"N":"S"):"";
 String ew=Math.abs(dx)>Math.abs(dz)*.4?(dx<0?"W":"E"):"";
 return ns+ew;
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}

public static void reset(){clear();}
}
