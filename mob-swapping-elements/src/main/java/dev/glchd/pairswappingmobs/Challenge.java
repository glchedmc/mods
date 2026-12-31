package dev.glchd.pairswappingmobs;
import dev.glchd.pairswappingmobs.core.*;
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
import static dev.glchd.pairswappingmobs.ChallengeMod.*;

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

static final AttributeModifier.Operation MUL=AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL;
static final AttributeModifier.Operation ADD=AttributeModifier.Operation.ADD_VALUE;
static void speed(LivingEntity e,double amount){modifier(e,Attributes.MOVEMENT_SPEED,"speed",amount,MUL);}
static void clearSpeed(LivingEntity e){removeModifier(e,Attributes.MOVEMENT_SPEED,"speed");}
static boolean ordinary(Entity e){return e instanceof Mob m&&m.isAlive()&&!m.isRemoved()&&m instanceof Enemy&&!boss(m);}
static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
static void burst(ServerLevel l,Vec3 v,int color,int n){particles(l,dust(color),v.x,v.y,v.z,n,.35);}
static Vec3 center(Entity e){return e.position().add(0,e.getBbHeight()*.5,0);}
static boolean loaded(ServerLevel l,BlockPos p){return !l.isOutsideBuildHeight(p)&&l.isLoaded(p);}
static boolean passable(ServerLevel l,BlockPos p){
 if(!loaded(l,p))return false;
 BlockState b=l.getBlockState(p);
 return b.getCollisionShape(l,p).isEmpty()&&b.getFluidState().isEmpty();
}
static boolean solid(ServerLevel l,BlockPos p){
 if(!loaded(l,p))return false;
 BlockState b=l.getBlockState(p);
 return !b.getCollisionShape(l,p).isEmpty()&&b.getFluidState().isEmpty();
}
static boolean safeSpot(ServerLevel l,Entity e,Vec3 pos){
 BlockPos f=BlockPos.containing(pos.x,pos.y+.01,pos.z);
 if(!loaded(l,f)||!solid(l,f.below()))return false;
 BlockState ground=l.getBlockState(f.below());
 if(ground.getBlock()==Blocks.MAGMA_BLOCK||ground.getBlock()==Blocks.CACTUS)return false;
 AABB box=e.getBoundingBox().move(pos.x-e.getX(),pos.y-e.getY(),pos.z-e.getZ());
 for(int x=(int)Math.floor(box.minX);x<=(int)Math.floor(box.maxX);x++)
  for(int z=(int)Math.floor(box.minZ);z<=(int)Math.floor(box.maxZ);z++)
   for(int y=(int)Math.floor(box.minY);y<=(int)Math.floor(box.maxY);y++){
    BlockPos q=new BlockPos(x,y,z);
    if(!loaded(l,q)||!l.getBlockState(q).getFluidState().isEmpty())return false;
    if(l.getBlockState(q).getBlock()==Blocks.FIRE||l.getBlockState(q).getBlock()==Blocks.COBWEB)return false;
   }
 return l.noCollision(e,box);
}
static boolean placeAir(ServerLevel l,BlockPos p,BlockState replacement,int ticks){
 if(c().changes.size()>=1200||!loaded(l,p)||findChange(l,p)!=null)return false;
 BlockState old=l.getBlockState(p);
 if(!old.isAir()||!replacement.canSurvive(l,p))return false;
 for(LivingEntity e:l.getEntitiesOfClass(LivingEntity.class,new AABB(p),LivingEntity::isAlive))return false;
 Config.Change ch=new Config.Change();ch.dim=dimOf(l);ch.pos=p.asLong();
 ch.original=blockId(old);ch.originalTag=net.minecraft.nbt.NbtUtils.writeBlockState(old).toString();
 ch.originalState=old;ch.replacement=blockId(replacement);ch.expires=c().ticks+ticks;
 if(!l.setBlock(p,replacement,3))return false;
 c().changes.add(ch);return true;
}
static double saved(ServerPlayer p,String key,double def){
 return c().savedData.getOrDefault(p.getUUID()+":"+key,def);
}
static void storeSaved(ServerPlayer p,String key,double value){c().savedData.put(p.getUUID()+":"+key,value);}

static final class Pair{Mob a,b;UUID owner;long swapAt,warnAt,end;}
static final List<Pair> pairs=new ArrayList<>();
static boolean used(Mob m){for(Pair p:pairs)if(p.a==m||p.b==m)return true;return false;}
static boolean eligible(Mob m){return ordinary(m)&&!m.isNoAi()&&!m.isPassenger()&&!m.isVehicle();}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 Iterator<Pair> it=pairs.iterator();
 while(it.hasNext()){
  Pair q=it.next();ServerPlayer owner=server.getPlayerList().getPlayer(q.owner);
  if(owner==null||!active(owner)||!eligible(q.a)||!eligible(q.b)||q.a.level()!=owner.level()||q.b.level()!=owner.level()
     ||q.a.distanceTo(owner)>40||q.b.distanceTo(owner)>40){it.remove();continue;}
  ServerLevel l=owner.level();
  if(now<q.swapAt){
   if(now>=q.warnAt){
    if(now==q.warnAt)sound(l,q.a.position(),SoundEvents.NOTE_BLOCK_PLING.value(),.6f);
    if(now%4==0){
     line(l,center(q.a),center(q.b),dust(c().effectColor));
     ring(l,q.a.position(),.8,dust(c().effectColor));ring(l,q.b.position(),.8,dust(c().effectColor));
    }
   }else if(now%20==0){
    burst(l,q.a.position().add(0,q.a.getBbHeight()+.2,0),c().effectColor,3);
    burst(l,q.b.position().add(0,q.b.getBbHeight()+.2,0),c().effectColor,3);
   }
   continue;
  }
  if(q.end==0){
   Vec3 a=q.a.position(),b=q.b.position();
   if(a.distanceTo(b)<=c().pairRange*1.5&&safeSpot(l,q.a,b)&&safeSpot(l,q.b,a)){
    q.a.teleportTo(b.x,b.y,b.z);q.b.teleportTo(a.x,a.y,a.z);
    q.a.getNavigation().stop();q.b.getNavigation().stop();
    q.a.resetFallDistance();q.b.resetFallDistance();
    burst(l,a.add(0,1,0),c().effectColor,20);burst(l,b.add(0,1,0),c().effectColor,20);
    sound(l,b,SoundEvents.ENDERMAN_TELEPORT,1.3f);
   }
   q.end=now+1;
  }
  it.remove();
 }
 if(now%20!=0)return;
 for(ServerPlayer p:server.getPlayerList().getPlayers())if(active(p)){
  int count=0;for(Pair q:pairs)if(q.owner.equals(p.getUUID()))count++;
  List<Mob> list=new ArrayList<>();
  for(Mob m:mobs(p.level(),p.position(),24))if(eligible(m)&&!used(m))list.add(m);
  while(count<c().maxPairs&&list.size()>=2){
   Mob a=list.remove(0);int best=-1;double dist=Double.MAX_VALUE;
   for(int i=0;i<list.size();i++){
    Mob b=list.get(i);
    if(c().sameSpecies&&a.getType()!=b.getType())continue;
    double d=a.distanceToSqr(b);
    if(d<=c().pairRange*c().pairRange&&d<dist){best=i;dist=d;}
   }
   if(best<0)continue;
   Pair q=new Pair();q.a=a;q.b=list.remove(best);q.owner=p.getUUID();
   int interval=Logic.interval(c().swapSeconds,c().warningSeconds,intensity(p));
   q.swapAt=now+interval;q.warnAt=q.swapAt-Math.min(interval-1,c().warningSeconds*20);
   pairs.add(q);count++;
  }
 }
}
public static void clear(){pairs.clear();}
public static List<String> hud(ServerPlayer p){
 long nearest=Long.MAX_VALUE;int n=0;
 for(Pair q:pairs)if(q.a.level()==p.level()&&(q.a.distanceToSqr(p)<1024||q.b.distanceToSqr(p)<1024)){n++;nearest=Math.min(nearest,q.swapAt-c().ticks);}
 return List.of("Nearby mob pairs: "+n,n==0?"Pairs form when two hostile mobs are close":"Next position swap: "+time(nearest));
}

public static void init(){

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

public static void reset(){clear();}
}
