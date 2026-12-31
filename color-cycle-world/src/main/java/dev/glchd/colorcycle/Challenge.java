package dev.glchd.colorcycle;
import dev.glchd.colorcycle.core.*;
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
import static dev.glchd.colorcycle.ChallengeMod.*;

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

static final String[] NAMES={"Green","Blue","Gray","White","Red","Yellow","Brown","Dark"};
static final int[] COLORS={0x55C85A,0x448DE0,0xAAAAAA,0xF4F4F4,0xE54848,0xF2D64B,0xA87545,0x49404F};
static final class S{ServerPlayer p;long lastCycle=-1;long penaltyUntil;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){S s=states.computeIfAbsent(p.getUUID(),k->new S());s.p=p;return s;}
static long cycle(ServerPlayer p){return Logic.cycle(c().cycleSeconds,intensity(p));}
static int current(ServerPlayer p){return (int)Math.floorMod(c().ticks/cycle(p),8L);}
static int color(ServerLevel l,BlockPos pos,BlockState b){
 if(b.isAir())return -1;
 return Logic.family(b.getMapColor(l,pos).col);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;int cur=current(p);
 long cy=now/cycle(p);
 if(s.lastCycle!=cy){
  if(s.lastCycle>=0){
   overlay(p,"Active color: "+NAMES[cur]+" - avoid "+NAMES[Logic.opposite(cur)]);
   sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.2f);
  }
  s.lastCycle=cy;
 }
 BlockPos pos=p.getOnPos();
 int g=p.onGround()&&loaded(l,pos)?color(l,pos,l.getBlockState(pos)):-1;
 speed(p,g==cur?.3:g==Logic.opposite(cur)&&c().punishStanding?-.25:0);
 if(now%10==0){
  ring(l,p.position(),g==cur?1.1:.65,dust(COLORS[cur]));
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 S s=st(p);ServerLevel l=p.level();int cur=current(p),col=color(l,pos,state);
 if(col==cur){
  effect(p,MobEffects.HASTE,c().benefitSeconds*20,0);
  effect(p,MobEffects.ABSORPTION,c().benefitSeconds*20,0);
  burst(l,Vec3.atCenterOf(pos),COLORS[cur],12);
  sound(l,Vec3.atCenterOf(pos),SoundEvents.AMETHYST_BLOCK_CHIME,1.6f);
 }else if(col==Logic.opposite(cur)){
  burst(l,Vec3.atCenterOf(pos),0xFF4444,20);
  if(c().ticks<s.penaltyUntil)return;
  s.penaltyUntil=c().ticks+40;
  if(c().penaltyDamage>0)hurt(p,(float)Math.min(12,c().penaltyDamage*intensity(p)));
  for(Mob m:mobs(l,p.position(),c().penaltyRadius))if(!boss(m)){
   m.setTarget(p);m.getNavigation().moveTo(p,1.15);
  }
  sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,1.2f);
  overlay(p,"You broke the opposite color! Hostile mobs are coming.");
 }
}
static void cleanup(UUID id){S s=states.remove(id);if(s!=null)clearSpeed(s.p);}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))cleanup(id);}
public static List<String> hud(ServerPlayer p){
 int cur=current(p);long len=cycle(p);
 return List.of("Active color: "+NAMES[cur]+" - "+time(len-c().ticks%len),
 "Opposite color: "+NAMES[Logic.opposite(cur)],"Next active color: "+NAMES[(cur+1)%8]);
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
