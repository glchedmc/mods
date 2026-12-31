package dev.glchd.traveldirection;
import dev.glchd.traveldirection.core.*;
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
import static dev.glchd.traveldirection.ChallengeMod.*;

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

static final String[] DIRS={"North","East","South","West"};
static final double[] DX={0,1,0,-1},DZ={-1,0,1,0};
static final class S{ServerPlayer p;double stamina=100;boolean exhausted;int previous=-1;String status="Resting";}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){S s=states.computeIfAbsent(p.getUUID(),k->new S());s.p=p;return s;}
static long cycle(ServerPlayer p){return (long)Math.max(100,Math.round(c().directionSeconds*20.0/Math.sqrt(intensity(p))));}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks,len=cycle(p),n=now/len,left=len-now%len;
 int d=Logic.direction(n,c().pattern);
 if(s.previous>=0&&s.previous!=d){overlay(p,"The wind now blows "+DIRS[d]+".");sound(p.level(),p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.3f);}
 s.previous=d;
 double align=0;
 if(t.pos!=null&&!p.isPassenger()){
  double dx=p.getX()-t.pos.x,dz=p.getZ()-t.pos.z,dist=Math.sqrt(dx*dx+dz*dz);
  if(dist>.015&&dist<8)align=Logic.alignment(dx,dz,DX[d],DZ[d]);
 }
 if(align>.5){
  s.stamina=Math.min(100,s.stamina+c().staminaRecovery/20.0*1.5);
  s.status="Tailwind";
 }else if(align<-.5){
  s.stamina=Math.max(0,s.stamina-c().staminaDrain*intensity(p)/20.0*(p.isShiftKeyDown()?.5:1));
  s.status="Headwind";
 }else{
  s.stamina=Math.min(100,s.stamina+c().staminaRecovery/20.0);
  s.status=align==0?"Resting":"Crosswind";
 }
 if(s.stamina<=0&&!s.exhausted){s.exhausted=true;overlay(p,"Out of stamina! Rest or travel with the wind.");}
 if(s.exhausted&&s.stamina>=30)s.exhausted=false;
 double mod=s.exhausted?-.45:align>.5?c().bonusSpeed/100.0:align<-.5?-.15:0;
 speed(p,mod);
 if(now%5==0){
  Vec3 start=p.position().add(-DX[d]*1.2,.15,-DZ[d]*1.2);
  Vec3 end=p.position().add(DX[d]*1.8,.15,DZ[d]*1.8);
  line(p.level(),start,end,dust(c().effectColor));
  Vec3 side=new Vec3(-DZ[d],0,DX[d]).scale(.55);
  Vec3 back=end.add(-DX[d]*.65,0,-DZ[d]*.65);
  line(p.level(),end,back.add(side),dust(c().effectColor));
  line(p.level(),end,back.subtract(side),dust(c().effectColor));
 }
}
static void cleanup(UUID id){S s=states.remove(id);if(s!=null)clearSpeed(s.p);}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))cleanup(id);}
public static List<String> hud(ServerPlayer p){
 S s=st(p);long len=cycle(p),n=c().ticks/len;
 return List.of("Wind: "+DIRS[Logic.direction(n,c().pattern)]+" - "+s.status,
 "Stamina "+Math.round(s.stamina)+"% "+bar(s.stamina,100)+(s.exhausted?" EXHAUSTED":""),
 "Next: "+DIRS[Logic.direction(n+1,c().pattern)]+" in "+time(len-c().ticks%len));
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
