package dev.glchd.mobblockswitch;
import dev.glchd.mobblockswitch.core.*;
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
import static dev.glchd.mobblockswitch.ChallengeMod.*;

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

static final class S{UUID target;int charges;long due,ready;int blocks;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static void cancel(S s){s.target=null;s.charges=0;s.due=0;}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(!(source.getEntity() instanceof ServerPlayer p)||!active(p)||!ordinary(e)||!e.isAlive())return;
 S s=st(p);
 if(c().ticks<s.ready||s.due>0)return;
 if(s.target==null||!s.target.equals(e.getUUID())){s.target=e.getUUID();s.charges=Math.min(s.charges,Math.max(0,c().blocksCharge?c().hitsToSwitch-1:0));}
 s.charges=Logic.charge(s.charges,1,c().hitsToSwitch);
 if(s.charges>=c().hitsToSwitch){
  s.due=c().ticks+Logic.countdown(c().countdown,intensity(p));
  overlay(p,"Position switch incoming! Defeat the marked mob to cancel it.");
  sound(p.level(),p.position(),SoundEvents.NOTE_BLOCK_PLING.value(),.7f);
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 if(!c().blocksCharge)return;
 S s=st(p);if(s.due>0||c().ticks<s.ready)return;
 if(++s.blocks>=4){s.blocks=0;s.charges=Math.min(c().hitsToSwitch-1,s.charges+1);}
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);if(s.target==null)return;
 ServerLevel l=p.level();Entity e=findEntity(s.target);
 if(e==null||!e.isAlive()||e.level()!=l||!(e instanceof Mob m)||e.distanceTo(p)>c().maxDistance){
  if(s.due>0)overlay(p,"Position switch canceled.");
  cancel(s);return;
 }
 long now=c().ticks;
 if(now%5==0){
  ring(l,m.position(),.8,dust(c().effectColor));
  if(s.due>0){line(l,center(p),center(m),dust(c().effectColor));ring(l,p.position(),.8,dust(c().effectColor));}
 }
 if(s.due>0&&now>=s.due){
  Vec3 a=p.position(),b=m.position();
  if(p.isPassenger()||m.isPassenger()||m.isVehicle()||p.isVehicle()||!safeSpot(l,p,b)||!safeSpot(l,m,a)){
   overlay(p,"Position switch canceled: one location is unsafe.");
   cancel(s);s.ready=now+40;return;
  }
  p.teleportTo(b.x,b.y,b.z);m.teleportTo(a.x,a.y,a.z);
  p.resetFallDistance();m.resetFallDistance();
  if(c().shockOnSwitch)effect(m,MobEffects.SLOWNESS,40,2);
  burst(l,a.add(0,1,0),c().effectColor,30);burst(l,b.add(0,1,0),c().effectColor,30);
  sound(l,a,SoundEvents.ENDERMAN_TELEPORT,1);sound(l,b,SoundEvents.ENDERMAN_TELEPORT,1.2f);
  cancel(s);s.ready=now+c().cooldown*20L;
 }
}
public static void kill(ServerPlayer p,LivingEntity killed){
 S s=states.get(p.getUUID());if(s!=null&&killed.getUUID().equals(s.target))cancel(s);
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);long now=c().ticks;
 if(s.due>0)return List.of("SWITCHING PLACES in "+time(now<s.due?s.due-now:0),"Defeat the marked mob to cancel");
 if(now<s.ready)return List.of("Next switch available in "+time(s.ready-now));
 return List.of("Switch charge "+s.charges+"/"+c().hitsToSwitch,"Hit the same hostile mob to charge");
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
