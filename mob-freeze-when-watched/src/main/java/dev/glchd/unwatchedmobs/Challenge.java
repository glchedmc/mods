package dev.glchd.unwatchedmobs;
import dev.glchd.unwatchedmobs.core.*;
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
import static dev.glchd.unwatchedmobs.ChallengeMod.*;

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

static final class M{Mob mob;int hiddenTicks;long rushUntil;boolean charging;}
static final Map<UUID,M> states=new HashMap<>();
static void cleanup(Mob m){clearSpeed(m);}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 if(now%2!=0)return;
 Map<UUID,ServerPlayer> owners=new HashMap<>();
 Map<UUID,Mob> found=new HashMap<>();
 Set<UUID> watched=new HashSet<>();
 for(ServerPlayer p:server.getPlayerList().getPlayers())if(active(p)){
  for(Mob m:mobs(p.level(),p.position(),c().watchRange)){
   if(boss(m)||m.isNoAi())continue;
   UUID id=m.getUUID();
   ServerPlayer old=owners.get(id);
   if(old==null||m.distanceToSqr(p)<m.distanceToSqr(old))owners.put(id,p);
   found.put(id,m);
   Vec3 look=p.getLookAngle(),to=center(m).subtract(p.getEyePosition());
   if(to.lengthSqr()<1e-6||look.dot(to.normalize())>.45){
    if(p.hasLineOfSight(m))watched.add(id);
   }
  }
 }
 Iterator<Map.Entry<UUID,M>> it=states.entrySet().iterator();
 while(it.hasNext()){
  var e=it.next();
  if(!found.containsKey(e.getKey())){cleanup(e.getValue().mob);it.remove();}
 }
 for(var e:found.entrySet()){
  UUID id=e.getKey();Mob m=e.getValue();ServerPlayer p=owners.get(id);
  M s=states.computeIfAbsent(id,k->{M x=new M();x.mob=m;return x;});
  ServerLevel l=p.level();
  if(now<s.rushUntil){
   speed(m,c().rushDamage/100.0*Math.min(2,intensity(p)));
   if(now%10==0){m.setTarget(p);m.getNavigation().moveTo(p,1.2);particles(l,ParticleTypes.ANGRY_VILLAGER,m.getX(),m.getY()+m.getBbHeight(),m.getZ(),1,.2);}
   continue;
  }
  if(watched.contains(id)){
   if(s.charging){
    s.charging=false;s.hiddenTicks=0;s.rushUntil=now+c().rushSeconds*20L;
    m.setTarget(p);m.getNavigation().moveTo(p,1.3);
    sound(l,m.position(),SoundEvents.NOTE_BLOCK_PLING.value(),1.8f);
    overlay(p,"A mob behind you is rushing!");
   }else{
    s.hiddenTicks=Math.max(0,s.hiddenTicks-2);
    speed(m,c().watchingSpeed/100.0-1);
   }
  }else{
   s.hiddenTicks+=2;
   if(s.hiddenTicks>=Logic.charge(c().creepSeconds,intensity(p))){
    if(!s.charging){
     s.charging=true;
     sound(l,m.position(),SoundEvents.WARDEN_HEARTBEAT,1.5f);
    }
   }
   speed(m,s.charging?-1:c().unwatchedBehavior==1?-1:-.75);
   if(c().unwatchedBehavior==1||s.charging){
    Vec3 v=m.getDeltaMovement();
    if(m.onGround())m.setDeltaMovement(0,Math.min(0,v.y),0);
   }
   if(s.charging&&now%10==0)particles(l,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.2,m.getZ(),5,.2);
  }
 }
}
public static void clear(){for(M s:states.values())cleanup(s.mob);states.clear();}
public static List<String> hud(ServerPlayer p){
 int ready=0,rush=0;
 for(M s:states.values())if(s.mob.level()==p.level()&&s.mob.distanceToSqr(p)<=c().watchRange*c().watchRange){
  if(c().ticks<s.rushUntil)rush++;else if(s.charging)ready++;
 }
 return List.of("Mobs waiting to rush: "+ready,"Rushing mobs: "+rush,"Keep watching; turning back triggers a rush");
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
