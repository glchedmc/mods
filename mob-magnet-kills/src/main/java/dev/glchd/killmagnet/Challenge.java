package dev.glchd.killmagnet;
import dev.glchd.killmagnet.core.*;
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
import static dev.glchd.killmagnet.ChallengeMod.*;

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

static final class Pull{ServerLevel l;Vec3 pos;UUID owner;long start,until;int chain;double strength;float damage;}
static final List<Pull> pulls=new ArrayList<>();
public static void kill(ServerPlayer p,LivingEntity killed){
 if(!(killed instanceof Enemy))return;
 ServerLevel l=p.level();Vec3 pos=killed.level()==l?killed.position():p.position();
 int chain=1;
 for(Pull q:pulls)if(q.l==l&&q.owner.equals(p.getUUID())&&q.pos.distanceTo(pos)<=c().pullRadius&&c().ticks-q.start<=c().chainSeconds*20L)
  chain=Math.max(chain,q.chain+1);
 chain=Math.min(chain,8);
 Pull q=new Pull();q.l=l;q.pos=pos;q.owner=p.getUUID();q.start=c().ticks;
 q.until=c().ticks+Math.max(c().pullSeconds,c().chainSeconds)*20L;q.chain=chain;
 q.strength=c().pullStrength*intensity(p);q.damage=(float)c().chainDamage;
 if(pulls.size()>=60)pulls.remove(0);
 pulls.add(q);
 ring(l,pos,Math.min(16,c().pullRadius*.35),dust(c().effectColor));
 sound(l,pos,SoundEvents.ENDERMAN_TELEPORT,(float)Math.min(2,.7+chain*.12));
 if(chain>1){
  overlay(p,"Kill magnet chain x"+chain);
  for(Mob m:mobs(l,pos,3.5))if(!boss(m)&&m!=killed&&q.damage>0)
   m.hurtServer(l,l.damageSources().playerAttack(p),Logic.chainDamage(q.damage,chain));
  particles(l,ParticleTypes.EXPLOSION,pos.x,pos.y+.5,pos.z,1,.2);
 }
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 pulls.removeIf(q->now>=q.until);
 if(now%2!=0)return;
 // Copy the list: chain damage can cause additional kills.
 for(Pull q:new ArrayList<>(pulls)){
  if(now-q.start>=c().pullSeconds*20L)continue;
  double radius=Logic.radius(c().pullRadius,q.chain);
  for(Mob m:mobs(q.l,q.pos,radius)){
   if(boss(m))continue;
   double d=m.position().distanceTo(q.pos);
   if(d<1.2)continue;
   Vec3 dir=flat(m.position(),q.pos);
   double force=Math.min(1.2,.22*q.strength*(1+.12*(q.chain-1)));
   Vec3 v=m.getDeltaMovement();
   double up=m.onGround()&&q.pos.y>m.getY()+.5?.35:v.y;
   launch(m,new Vec3(dir.x*force,up,dir.z*force));
  }
  ServerPlayer p=server.getPlayerList().getPlayer(q.owner);
  if(c().pullPlayer&&q.chain>=3&&p!=null&&active(p)&&p.level()==q.l){
   double d=p.position().distanceTo(q.pos);
   if(d>2&&d<radius){Vec3 dir=flat(p.position(),q.pos),v=p.getDeltaMovement();launch(p,new Vec3(dir.x*.15,v.y,dir.z*.15));}
  }
  if(now%6==0){
   double r=1+(q.until-now)%20/5.0;
   ring(q.l,q.pos,r,dust(c().effectColor));
  }
 }
}
public static void clear(){pulls.clear();}
public static List<String> hud(ServerPlayer p){
 int n=0,max=0;
 for(Pull q:pulls)if(q.owner.equals(p.getUUID())&&q.l==p.level()&&c().ticks-q.start<=c().chainSeconds*20L){n++;max=Math.max(max,q.chain);}
 return List.of("Kill magnet chain: "+(max==0?"none":"x"+max),"Active magnet zones: "+n,"Defeat another mob nearby to extend the chain");
}

public static void init(){

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

public static void reset(){clear();}
}
