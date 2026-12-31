package dev.glchd.jumptraces;
import dev.glchd.jumptraces.core.*;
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
import static dev.glchd.jumptraces.ChallengeMod.*;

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

static final class Spot{ServerLevel l;Vec3 pos;UUID owner;long armed,expires;boolean launchOwner;}
static final Map<UUID,Long> cooldown=new HashMap<>();
static final List<Spot> spots=new ArrayList<>();
static final Map<UUID,Boolean> sneakWas=new HashMap<>();
public static void tick(ServerPlayer p,PlayerTrack t){
 long now=c().ticks;
 boolean takeoff=c().takeoffSpots&&t.jumped&&t.pos!=null;
 boolean landing=!t.ground&&p.onGround()&&t.pos!=null;
 if((takeoff||landing)&&!(c().sneakSkip&&p.isShiftKeyDown())&&!p.isPassenger()&&!p.isInWater()&&!p.isFallFlying()){
  Vec3 pos=takeoff?t.pos:p.position();
  ServerLevel l=p.level();
  if(!solid(l,BlockPos.containing(pos.x,pos.y-.1,pos.z)))return;
  for(Spot s:spots)if(s.l==l&&s.pos.distanceToSqr(pos)<1.0&&s.owner.equals(p.getUUID()))return;
  // Landing from a bounce should not create an endless chain without a real jump.
  if(landing&&!takeoff&&cooldown.getOrDefault(p.getUUID(),0L)>now-20)return;
  int count=0;for(Spot s:spots)if(s.owner.equals(p.getUUID()))count++;
  if(count>=c().maxSpots){
   for(Iterator<Spot> it=spots.iterator();it.hasNext();)if(it.next().owner.equals(p.getUUID())){it.remove();break;}
  }
  Spot s=new Spot();s.l=l;s.pos=new Vec3(pos.x,Math.round(pos.y*16)/16.0,pos.z);s.owner=p.getUUID();
  s.armed=now+(takeoff?20:10);s.expires=now+Logic.lifetime(c().lifetime,intensity(p));
  spots.add(s);
  ring(l,s.pos,.7,dust(c().effectColor));
 }
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 Iterator<Spot> it=spots.iterator();
 while(it.hasNext()){
  Spot s=it.next();
  if(now>=s.expires){it.remove();continue;}
  if(!loaded(s.l,BlockPos.containing(s.pos)))continue;
  ServerPlayer owner=server.getPlayerList().getPlayer(s.owner);
  double strength=Logic.strength(c().bounceStrength,owner==null?c().intensity/100.0:intensity(owner));
  if(now%10==0)ring(s.l,s.pos,.65,dust(now<s.armed?0xAAAAAA:c().effectColor));
  if(now<s.armed)continue;
  AABB box=new AABB(s.pos.x-.75,s.pos.y-.3,s.pos.z-.75,s.pos.x+.75,s.pos.y+.7,s.pos.z+.75);
  LivingEntity target=null;
  for(LivingEntity e:s.l.getEntitiesOfClass(LivingEntity.class,box,LivingEntity::isAlive)){
   if(e.isSpectator()||e.isPassenger()||boss(e)||cooldown.getOrDefault(e.getUUID(),0L)>now)continue;
   if(e instanceof ServerPlayer p){
    if(!c().affectPlayer||!active(p))continue;
   }else if(!(e instanceof Mob))continue;
   if(c().sneakSkip&&e.isShiftKeyDown())continue;
   double dx=e.getX()-s.pos.x,dz=e.getZ()-s.pos.z;
   if(dx*dx+dz*dz>.85*.85)continue;
   if(!e.onGround()&&Math.abs(e.getY()-s.pos.y)>.25)continue;
   target=e;break;
  }
  if(target!=null){
   Vec3 v=target.getDeltaMovement();
   launch(target,new Vec3(v.x,strength,v.z));target.resetFallDistance();
   cooldown.put(target.getUUID(),now+30);
   if(target instanceof ServerPlayer)effect(target,MobEffects.SLOW_FALLING,35,0);
   particles(s.l,ParticleTypes.CLOUD,s.pos.x,s.pos.y+.2,s.pos.z,12,.3);
   sound(s.l,s.pos,SoundEvents.SLIME_JUMP,1.1f);
   it.remove();
  }
 }
 if(now%200==0)cooldown.entrySet().removeIf(e->e.getValue()<now-100);
}
public static void leave(UUID id){sneakWas.remove(id);}
public static void inactive(ServerPlayer p){sneakWas.remove(p.getUUID());}
public static void clear(){spots.clear();cooldown.clear();sneakWas.clear();}
public static List<String> hud(ServerPlayer p){
 int n=0;for(Spot s:spots)if(s.owner.equals(p.getUUID()))n++;
 return List.of("Bounce spots: "+n+"/"+c().maxSpots,"Next creature to step on a spot bounces",c().sneakSkip?"Sneak to avoid bounce spots":"Sneaking does not prevent bounces");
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
