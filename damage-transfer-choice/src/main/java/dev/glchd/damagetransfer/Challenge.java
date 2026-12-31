package dev.glchd.damagetransfer;
import dev.glchd.damagetransfer.core.*;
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
import static dev.glchd.damagetransfer.ChallengeMod.*;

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

static final class S{double stored;long deadline;Set<UUID> marked=new LinkedHashSet<>();}
static final Map<UUID,S> states=new HashMap<>();
static boolean bypass;
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void resetState(S s){s.stored=0;s.deadline=0;s.marked.clear();}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){
 if(bypass||!(e instanceof ServerPlayer p)||!active(p)||amount<=0)return true;
 if(source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY))return true;
 if(p.damageCooldownTime>10)return true;
 List<Mob> nearby=mobs(p.level(),p.position(),c().markRange);
 nearby.removeIf(m->boss(m));
 if(nearby.isEmpty())return true;
 S s=st(p);
 double take=Logic.stored(amount,c().storedPercent,c().maxStored-s.stored);
 if(take<=.01)return true;
 if(s.stored<=0)s.deadline=c().ticks+Logic.duration(c().transferSeconds,intensity(p));
 s.stored+=take;
 nearby.sort(Comparator.comparingDouble(m->m.distanceToSqr(p)));
 for(Mob m:nearby){if(s.marked.size()>=8)break;s.marked.add(m.getUUID());}
 float immediate=(float)Math.max(0,amount-take);
 if(immediate>.01){
  bypass=true;
  try{return !p.hurtServer(p.level(),source,immediate)?finishRejected(p,s,take):false;}
  finally{bypass=false;}
 }
 return false;
}
static boolean finishRejected(ServerPlayer p,S s,double take){
 s.stored=Math.max(0,s.stored-take);
 if(s.stored<=.01)resetState(s);
 return true;
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(bypass||!(source.getEntity() instanceof ServerPlayer p)||!active(p))return;
 S s=states.get(p.getUUID());
 if(s==null||s.stored<=0||!s.marked.contains(e.getUUID()))return;
 if(!e.isAlive()){
  // A finishing blow still releases the stored damage; pass it to another marked mob.
 }
 transfer(p,s,e);
}
static void transfer(ServerPlayer p,S s,LivingEntity e){
 double stored=s.stored;List<UUID> marked=new ArrayList<>(s.marked);
 resetState(s);
 LivingEntity target=e;
 if(!target.isAlive()){
  target=null;
  for(UUID id:marked){Entity other=findEntity(id);if(other instanceof Mob m&&m.isAlive()&&m.level()==p.level()){target=m;break;}}
 }
 if(target instanceof Mob m&&m.level()==p.level()){
  bypass=true;
  try{
   m.damageCooldownTime=0;
   m.hurtServer(p.level(),p.level().damageSources().playerAttack(p),(float)(stored*c().transferMultiplier));
  }finally{bypass=false;}
  line(p.level(),center(p),center(m),dust(c().effectColor));
  burst(p.level(),center(m),c().effectColor,25);
 }
 sound(p.level(),p.position(),SoundEvents.EXPERIENCE_ORB_PICKUP,.8f);
 overlay(p,"Transferred "+fmt(stored*c().transferMultiplier)+" damage!");
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);if(s.stored<=0)return;
 long now=c().ticks;ServerLevel l=p.level();
 if(now>=s.deadline){
  double amount=s.stored;resetState(s);
  bypass=true;
  try{p.damageCooldownTime=0;hurt(p,(float)amount);}finally{bypass=false;}
  ring(l,p.position(),1.2,dust(0xFF4444));
  sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,.8f);
  overlay(p,"Stored damage returned: "+fmt(amount));
  return;
 }
 if(now%5==0)for(UUID id:s.marked){
  Entity e=findEntity(id);
  if(e instanceof Mob m&&m.isAlive()&&m.level()==l){
   particles(l,dust(c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.25,m.getZ(),4,.2);
   if(now%10==0)line(l,center(p),center(m),dust(c().effectColor));
  }
 }
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();bypass=false;}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 if(s.stored<=0)return List.of("Stored damage: none","Taking damage marks nearby hostile mobs");
 return List.of("Stored damage: "+fmt(s.stored)+" HP","Transfer within "+time(s.deadline-c().ticks)+" or absorb it","Marked mobs: "+s.marked.size());
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
