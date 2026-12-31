package dev.glchd.pathbuildingmobs;
import dev.glchd.pathbuildingmobs.core.*;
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
import static dev.glchd.pathbuildingmobs.ChallengeMod.*;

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

static final class Bridge{Mob mob;ServerLevel l;UUID owner;List<BlockPos> blocks=new ArrayList<>();Vec3 start,end;long created,expires;}
static final Map<UUID,Bridge> bridges=new HashMap<>();
static final Map<UUID,Long> cooldowns=new HashMap<>();

static boolean gap(ServerLevel l,BlockPos feet){
 return passable(l,feet)&&passable(l,feet.above())&&loaded(l,feet.below())
 &&l.getBlockState(feet.below()).isAir();
}
static boolean standing(ServerLevel l,BlockPos feet){
 return passable(l,feet)&&passable(l,feet.above())&&solid(l,feet.below());
}
static Direction toward(Mob m,ServerPlayer p){
 double dx=p.getX()-m.getX(),dz=p.getZ()-m.getZ();
 if(Math.abs(dx)>Math.abs(dz))return dx>0?Direction.EAST:Direction.WEST;
 return dz>0?Direction.SOUTH:Direction.NORTH;
}
static boolean tryBuild(ServerPlayer p,Mob m,Direction dir){
 ServerLevel l=p.level();BlockPos feet=BlockPos.containing(m.getX(),m.getY()+.01,m.getZ());
 if(!m.onGround()||!standing(l,feet))return false;
 BlockPos next=feet.relative(dir);
 if(!gap(l,next))return false;
 List<BlockPos> blocks=new ArrayList<>();
 BlockPos end=null;
 for(int i=1;i<=c().maxGap+1;i++){
  BlockPos q=feet.relative(dir,i);
  if(i>1&&standing(l,q)){end=q;break;}
  if(!gap(l,q)||i>c().maxGap)return false;
  blocks.add(q.below());
 }
 if(end==null)return false;
 int life=c().bridgeSeconds*20;
 Bridge b=new Bridge();b.mob=m;b.l=l;b.owner=p.getUUID();b.created=c().ticks;b.expires=c().ticks+life;
 b.start=new Vec3(feet.getX()+.5,feet.getY(),feet.getZ()+.5);
 b.end=new Vec3(end.getX()+.5,end.getY(),end.getZ()+.5);
 for(BlockPos q:blocks){
  if(placeAir(l,q,Blocks.OAK_PLANKS.defaultBlockState(),life))b.blocks.add(q);
  else{
   for(BlockPos made:b.blocks){Config.Change ch=findChange(l,made);if(ch!=null)ch.expires=c().ticks;}
   return false;
  }
  burst(l,Vec3.atCenterOf(q).add(0,.6,0),c().effectColor,5);
 }
 bridges.put(m.getUUID(),b);
 sound(l,m.position(),SoundEvents.GRASS.placeSound().map(h -> h.value()).orElse(SoundEvents.BONE_MEAL_USE),.9f);
 return true;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 long now=c().ticks;if(now%5!=0)return;
 int count=0;for(Bridge b:bridges.values())if(b.owner.equals(p.getUUID()))count++;
 for(Mob m:mobs(p.level(),p.position(),c().detectionRange)){
  if(count>=c().maxMobs)break;
  if(boss(m)||m.isNoAi()||m.isNoGravity()||m.isPassenger()||bridges.containsKey(m.getUUID()))continue;
  if(cooldowns.getOrDefault(m.getUUID(),0L)>now)continue;
  if(!c().anyNearby&&m.getTarget()!=p)continue;
  if(Math.abs(m.getY()-p.getY())>3)continue;
  Direction dir=toward(m,p);Direction side=dir.getClockWise();
  boolean built=tryBuild(p,m,dir);
  if(!built){
   double dx=p.getX()-m.getX(),dz=p.getZ()-m.getZ();
   double lateral=dx*side.getStepX()+dz*side.getStepZ();
   if(Math.abs(lateral)>1)built=tryBuild(p,m,lateral>0?side:side.getOpposite());
  }
  if(built)count++;
 }
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 Iterator<Map.Entry<UUID,Bridge>> it=bridges.entrySet().iterator();
 while(it.hasNext()){
  var e=it.next();Bridge b=e.getValue();Mob m=b.mob;
  boolean dead=!m.isAlive()||m.isRemoved()||m.level()!=b.l;
  boolean crossed=!dead&&flatDistance(m.position(),b.end)<.45;
  if(dead||crossed||now>=b.expires){
   for(BlockPos q:b.blocks){
    Config.Change ch=findChange(b.l,q);
    if(ch!=null)ch.expires=Math.min(ch.expires,crossed?now+10:now);
    burst(b.l,Vec3.atCenterOf(q),c().effectColor,3);
   }
   cooldowns.put(e.getKey(),now+Logic.cooldown(c().intensity/100.0));
   it.remove();continue;
  }
  Vec3 pos=m.position();
  // Center the mob on the bridge's first block before moving across.
  Vec3 axis=flat(b.start,b.end);
  double along=(pos.x-b.start.x)*axis.x+(pos.z-b.start.z)*axis.z;
  Vec3 target=along<-.15?b.start:b.end;
  Vec3 dir=flat(pos,target);
  double crossX=b.start.x+axis.x*Math.max(0,along)-pos.x;
  double crossZ=b.start.z+axis.z*Math.max(0,along)-pos.z;
  double speed=Math.min(.32,.18*Math.sqrt(c().intensity/100.0));
  double remaining=flatDistance(pos,b.end);
  if(remaining<speed)speed=remaining;
  m.getNavigation().stop();
  Vec3 v=m.getDeltaMovement();
  double vx=along<-.15?dir.x*speed:axis.x*speed+crossX*.3;
  double vz=along<-.15?dir.z*speed:axis.z*speed+crossZ*.3;
  launch(m,new Vec3(vx,m.onGround()?Math.max(0,v.y):v.y,vz));
 }
 if(now%200==0)cooldowns.entrySet().removeIf(e->e.getValue()<now);
}
static double flatDistance(Vec3 a,Vec3 b){return Math.hypot(a.x-b.x,a.z-b.z);}
public static void clear(){
 for(Bridge b:bridges.values())for(BlockPos q:b.blocks){Config.Change ch=findChange(b.l,q);if(ch!=null)ch.expires=c().ticks;}
 bridges.clear();cooldowns.clear();
}
public static List<String> hud(ServerPlayer p){
 int count=0;for(Bridge b:bridges.values())if(b.l==p.level()&&b.mob.distanceToSqr(p)<1600)count++;
 return List.of("Nearby mob bridges: "+count,"Mobs can bridge gaps up to "+c().maxGap+" blocks");
}

public static void init(){

}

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
