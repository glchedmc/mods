package dev.glchd.wallbounce;
import dev.glchd.wallbounce.core.*;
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
import static dev.glchd.wallbounce.ChallengeMod.*;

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

static final class S{double dx,dz;long lastBounce=-1000,lastMove=-100;int combo;Vec3 previous;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;ServerLevel l=p.level();
 if(now-s.lastBounce>60)s.combo=0;
 if(t.pos==null)return;
 double dx=p.getX()-t.pos.x,dz=p.getZ()-t.pos.z;
 if(c().sneakStops&&p.isShiftKeyDown()){s.combo=0;s.dx=0;s.dz=0;return;}
 if(p.isPassenger()||p.isFallFlying()||p.isInWater()||p.isInLava()||p.onClimbable()){s.dx=0;s.dz=0;return;}

 if(now-s.lastBounce<=40&&c().impactDamage>0){
  for(Mob m:mobs(l,p.position(),1.8))if(!boss(m)){
   String k=p.getUUID()+":"+m.getUUID();
   if(hits.getOrDefault(k,-1L)==s.lastBounce)continue;
   hits.put(k,s.lastBounce);
   m.hurtServer(l,l.damageSources().playerAttack(p),(float)Logic.damage(c().impactDamage,s.combo));
   Vec3 dir=flat(p.position(),m.position());launch(m,new Vec3(dir.x*.8,.35,dir.z*.8));
   burst(l,center(m),c().effectColor,15);
  }
 }
 double speed=Math.sqrt(s.dx*s.dx+s.dz*s.dz);
 // Check the wall directly ahead using the most recent movement.
 if(speed>=c().minimumSpeed/20.0&&now-s.lastBounce>=6&&now-s.lastMove<=3){
  double ux=s.dx/speed,uz=s.dz/speed;
  AABB box=p.getBoundingBox();
  boolean hitX=Math.abs(ux)>.2&&wall(l,box.move(Math.signum(ux)*.25,0,0));
  boolean hitZ=Math.abs(uz)>.2&&wall(l,box.move(0,0,Math.signum(uz)*.25));
  if(hitX||hitZ){
   s.combo=Math.min(c().maxCombo,s.combo+1);
   double force=Logic.force(c().bounceStrength,s.combo,intensity(p));
   double bx=hitX?-ux:ux,bz=hitZ?-uz:uz;
   double len=Math.hypot(bx,bz);bx/=len;bz/=len;
   launch(p,new Vec3(bx*force,.38,bz*force));
   p.resetFallDistance();
   s.lastBounce=now;s.dx=bx*speed;s.dz=bz*speed;s.lastMove=now;
   ring(l,p.position(),1,dust(c().effectColor));
   sound(l,p.position(),SoundEvents.SLIME_JUMP,(float)(.8+s.combo*.12));
   return;
  }
 }
 double cur=Math.hypot(dx,dz);
 if(cur>.02&&cur<4){s.dx=dx;s.dz=dz;s.lastMove=now;}
 if(now%200==0)hits.entrySet().removeIf(e->now-e.getValue()>100);
}
static final Map<String,Long> hits=new HashMap<>();
static boolean wall(ServerLevel l,AABB box){
 BlockPos p=BlockPos.containing((box.minX+box.maxX)/2,box.minY+.6,(box.minZ+box.maxZ)/2);
 if(!loaded(l,p))return false;
 // Ignore low steps that the player can walk up normally.
 AABB upper=new AABB(box.minX,box.minY+.6,box.minZ,box.maxX,Math.max(box.minY+.7,box.maxY),box.maxZ);
 return !l.noCollision(upper);
}
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){states.clear();hits.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);
 return List.of("Wall bounce combo: "+s.combo+"/"+c().maxCombo,c().sneakStops?"Sneak to stop bouncing":"Walls always bounce you", "Hit hostile mobs while bouncing");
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
