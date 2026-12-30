package dev.glchd.movingfloors;
import dev.glchd.movingfloors.core.*;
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
import static dev.glchd.movingfloors.ChallengeMod.*;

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

static final class Wave{UUID owner;ServerLevel level;Vec3 center;long start;int direction;Set<UUID> hit=new HashSet<>();Set<String> patches=new HashSet<>();}
static final Map<UUID,S> states=new HashMap<>();
static final class S{long next;int count;}
static final List<Wave> waves=new ArrayList<>();
static int cycle(ServerPlayer p){return Logic.interval(c().interval,intensity(p));}
static int warn(ServerPlayer p){return Math.min(c().warning*20,cycle(p)-20);}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=states.computeIfAbsent(p.getUUID(),k->{S n=new S();n.next=c().ticks+cycle(p);return n;});
 long now=c().ticks;
 if(now==s.next-warn(p)){
  sound(p.level(),p.position(),SoundEvents.NOTE_BLOCK_BASS.value(),s.count%2==0?1.2f:.8f);
  overlay(p,s.count%2==0?"The ground is about to rise!":"The ground is about to sink!");
 }
 if(now<s.next-warn(p))return;
 Wave current=null;
 for(Wave w:waves)if(w.owner.equals(p.getUUID())&&w.start==s.next){current=w;break;}
 if(current==null){
  current=new Wave();current.owner=p.getUUID();current.level=p.level();current.center=p.position();
  current.start=s.next;current.direction=s.count%2==0?1:-1;waves.add(current);
 }
 if(now>=s.next){s.count++;s.next=now+cycle(p);}
}
static int patch(double v){return Math.floorDiv((int)Math.floor(v),c().patchSize);}
static void drawPatch(ServerLevel l,double x,double y,double z,int color){
 int size=c().patchSize;
 double bx=patch(x)*size,bz=patch(z)*size;
 for(int i=0;i<size;i+=1){
  particles(l,dust(color),bx+i+.5,y+.08,bz+.05,1,0);
  particles(l,dust(color),bx+i+.5,y+.08,bz+size-.05,1,0);
  particles(l,dust(color),bx+.05,y+.08,bz+i+.5,1,0);
  particles(l,dust(color),bx+size-.05,y+.08,bz+i+.5,1,0);
 }
}
static BlockPos ground(ServerLevel l,double x,double y,double z){
 for(int dy=1;dy>=-4;dy--){
  BlockPos q=BlockPos.containing(x,y+dy,z).below();
  if(!l.isLoaded(q)||!l.isLoaded(q.above()))continue;
  BlockState b=l.getBlockState(q);
  if(!b.isAir()&&!b.getCollisionShape(l,q).isEmpty()&&l.getBlockState(q.above()).getCollisionShape(l,q.above()).isEmpty())return q;
 }
 return null;
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 Iterator<Wave> it=waves.iterator();
 while(it.hasNext()){
  Wave w=it.next();ServerPlayer owner=server.getPlayerList().getPlayer(w.owner);
  if(owner==null||!active(owner)||owner.level()!=w.level){it.remove();continue;}
  ServerLevel l=w.level;double r=c().radius;
  boolean activeWave=now>=w.start;
  double front=activeWave?Math.min(r,(now-w.start)*.8):r;
  if(!activeWave){
   if(now%10==0){
    ring(l,w.center,2,dust(w.direction>0?c().effectColor:c().fallingColor));
    int shown=0;Set<String> drawn=new HashSet<>();
    for(double d=0;d<=r&&shown<16;d+=c().patchSize){
     int samples=d==0?1:Math.max(6,(int)(Math.PI*2*d/c().patchSize));
     for(int j=0;j<samples&&shown<16;j++){
      double a=j*Math.PI*2/samples;
      double x=w.center.x+Math.cos(a)*d,z=w.center.z+Math.sin(a)*d;
      String key=patch(x)+","+patch(z);if(!drawn.add(key))continue;
      BlockPos g=ground(l,x,w.center.y,z);if(g==null)continue;
      drawPatch(l,x,g.getY()+1,z,col(w,x,z));shown++;
     }
    }
   }
   continue;
  }
  int band=(int)front;
  if(now%2==0){
   int samples=Math.max(1,(int)Math.ceil(Math.max(1,front)*2));
   for(int j=0;j<samples;j++){
    double a=j*Math.PI*2/samples;
    double x=w.center.x+Math.cos(a)*front,z=w.center.z+Math.sin(a)*front;
    BlockPos g=ground(l,x,w.center.y,z);if(g==null)continue;
    String key=patch(x)+","+patch(z);
    if(!w.patches.add(key))continue;
    int color=col(w,x,z);
    Vec3 v=new Vec3(patch(x)*c().patchSize+c().patchSize/2.0,g.getY()+1,patch(z)*c().patchSize+c().patchSize/2.0);
    particles(l,dust(color),v.x,v.y+.2,v.z,8,.8);
    if(c().showTerrain){
     Block replacement=dir(w,x,z)>0?Blocks.OCHRE_FROGLIGHT:Blocks.PRISMARINE;
     int size=c().patchSize;
     for(int dx=-1;dx<=0;dx++)for(int dz=-1;dz<=0;dz++){
      BlockPos q=new BlockPos(patch(x)*size+size/2+dx,g.getY(),patch(z)*size+size/2+dz);
      if(size>=2&&l.isLoaded(q))change(l,q,replacement.defaultBlockState(),25);
     }
    }
   }
  }
  AABB area=new AABB(w.center,w.center).inflate(r+1,6,r+1);
  for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,area,e->e.isAlive()&&!e.isSpectator())){
   if(w.hit.contains(e.getUUID())||boss(e)||e.isPassenger()||e.isFallFlying())continue;
   if(e instanceof ServerPlayer p){if(!active(p))continue;}
   else if(e instanceof Mob){if(e instanceof Enemy?!c().affectHostile:!c().affectPassive)continue;}
   else continue;
   double dx=e.getX()-w.center.x,dz=e.getZ()-w.center.z,d=Math.sqrt(dx*dx+dz*dz);
   if(d>r||d>front+1)continue;
   w.hit.add(e.getUUID());
   if(!e.onGround())continue;
   boolean anchored=c().sneakAnchor&&e instanceof ServerPlayer p&&p.isShiftKeyDown();
   int direction=dir(w,e.getX(),e.getZ());
   double power=c().lift/100.0;
   Vec3 v=e.getDeltaMovement();
   if(anchored&&power<=1.5){
    particles(l,dust(0xFFFFFF),e.getX(),e.getY()+.1,e.getZ(),4,.25);
    continue;
   }
   if(direction>0){
    launch(e,new Vec3(v.x,.48+.22*power,v.z));
   }else{
    // A sinking wave briefly drags the entity down, then lowers it into a short heavy phase.
    launch(e,new Vec3(v.x*.4,Math.min(-.35,-.2*power),v.z));
    effect(e,MobEffects.SLOWNESS,40,power>=2?1:0);
    if(e instanceof ServerPlayer p&&!p.isInWater()){
     BlockPos feet=p.blockPosition();
     BlockPos below=feet.below();
     // Only natural ground is lowered, and it is restored by the saved temporary-block system.
     if(l.isLoaded(below)&&findChange(l,below)==null&&natural(l.getBlockState(below))){
      BlockPos two=below.below();
      if(l.isLoaded(two)&&l.getBlockState(two).isFaceSturdy(l,two,Direction.UP)){
       int size=c().patchSize;
       if(change(l,below,Blocks.AIR.defaultBlockState(),30)){
        particles(l,dust(c().fallingColor),below.getX()+.5,below.getY()+.2,below.getZ()+.5,10,.3);
       }
      }
     }
    }
   }
   if(c().safeLanding){
    e.resetFallDistance();
    if(direction>0)effect(e,MobEffects.SLOW_FALLING,35,0);
   }
   particles(l,dust(direction>0?c().effectColor:c().fallingColor),e.getX(),e.getY()+.2,e.getZ(),12,.4);
  }
  if(now==w.start)sound(l,w.center,w.direction>0?SoundEvents.AMETHYST_BLOCK_RESONATE:SoundEvents.WARDEN_HEARTBEAT,1f);
  if(front>=r)it.remove();
 }
}
static int dir(Wave w,double x,double z){return Logic.direction(patch(x),patch(z),w.direction);}
static int col(Wave w,double x,double z){return dir(w,x,z)>0?c().effectColor:c().fallingColor;}
public static void leave(UUID id){states.remove(id);waves.removeIf(w->w.owner.equals(id));}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){states.clear();waves.clear();}
public static List<String> hud(ServerPlayer p){
 S s=states.get(p.getUUID());if(s==null)return List.of("Waiting for the next wave");
 long left=s.next-c().ticks;
 return List.of("Next floor wave in "+time(left),
  left<=warn(p)?"WARNING - marked patches are about to move":"Rising and sinking patches alternate",
  c().sneakAnchor&&p.isShiftKeyDown()?"Sneaking: anchored against normal waves":"Sneak to resist normal-strength waves");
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
