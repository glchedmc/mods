package dev.glchd.lightstorage;
import dev.glchd.lightstorage.core.*;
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
import static dev.glchd.lightstorage.ChallengeMod.*;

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

static final class S{ServerPlayer p;long boostUntil;int darkBlocks;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){S s=states.computeIfAbsent(p.getUUID(),k->new S());s.p=p;return s;}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 ServerLevel l=p.level();
 int light=Math.max(l.getMaxLocalRawBrightness(pos),l.getMaxLocalRawBrightness(p.blockPosition().above()));
 int kind=Logic.kind(light,c().brightLevel,c().darkLevel);
 if(kind==1){
  double lightEnergy=Math.min(100,saved(p,"light",0)+c().energyPerBlock);
  storeSaved(p,"light",lightEnergy);
  burst(l,Vec3.atCenterOf(pos),c().effectColor,10);
  if(c().release==1&&lightEnergy>=100)release(p);
 }else if(kind==-1){
  double dark=saved(p,"dark",0)+c().energyPerBlock*intensity(p);
  burst(l,Vec3.atCenterOf(pos),0x9B4DCA,10);
  if(dark>=100){dark=0;darkBurst(p);}
  storeSaved(p,"dark",dark);
 }
}
static void release(ServerPlayer p){
 S s=st(p);double energy=saved(p,"light",0);
 double cost=c().release==1?100:c().burstCost;
 if(energy<cost){overlay(p,"Need "+Math.round(cost)+"% light energy for a burst.");return;}
 storeSaved(p,"light",energy-cost);
 s.boostUntil=c().ticks+c().burstSeconds*20L;
 effect(p,MobEffects.HASTE,c().burstSeconds*20,0);
 ring(p.level(),p.position(),2,dust(c().effectColor));
 sound(p.level(),p.position(),SoundEvents.EXPERIENCE_ORB_PICKUP,1.4f);
}
static void darkBurst(ServerPlayer p){
 ServerLevel l=p.level();
 ring(l,p.position(),4,dust(0x9B4DCA));
 particles(l,ParticleTypes.LARGE_SMOKE,p.getX(),p.getY()+1,p.getZ(),30,1);
 int count=0;
 for(Mob m:mobs(l,p.position(),16))if(!boss(m)){
  effect(m,MobEffects.SPEED,160,intensity(p)>=2?1:0);
  effect(m,MobEffects.STRENGTH,160,0);
  m.setTarget(p);m.getNavigation().moveTo(p,1.15);count++;
 }
 if(c().darkDamage>0)hurt(p,(float)Math.min(10,c().darkDamage));
 sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,.8f);
 overlay(p,count>0?"Dark energy burst! Nearby hostile mobs are empowered.":"Dark energy burst! Add light before mining more.");
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);
 if(c().release==0&&t.jumped&&p.isShiftKeyDown())release(p);
 if(c().ticks<s.boostUntil){
  speed(p,.6);
  if(c().ticks%3==0)burst(p.level(),p.position().add(0,.2,0),c().effectColor,3);
 }else speed(p,0);
 if(c().ticks%20==0){
  double dark=saved(p,"dark",0);
  int light=p.level().getMaxLocalRawBrightness(p.blockPosition().above());
  if(dark>0&&light>=c().brightLevel)storeSaved(p,"dark",Math.max(0,dark-1));
 }
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(killed instanceof Enemy)storeSaved(p,"dark",Math.max(0,saved(p,"dark",0)-15));
}
static void cleanup(UUID id){S s=states.remove(id);if(s!=null)clearSpeed(s.p);}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))cleanup(id);}
public static void reset(){clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);double a=saved(p,"light",0),b=saved(p,"dark",0);
 return List.of("Light "+Math.round(a)+"% "+bar(a,100),"Darkness "+Math.round(b)+"% "+bar(b,100),
 c().ticks<s.boostUntil?"Speed burst: "+time(s.boostUntil-c().ticks):c().release==0?"Sneak + jump to release light":"Light releases automatically when full");
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
