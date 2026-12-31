package dev.glchd.footprintecho;
import dev.glchd.footprintecho.core.*;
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
import static dev.glchd.footprintecho.ChallengeMod.*;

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

static final class Print{long id;Vec3 pos;long expires;boolean left;}
static final class S{List<Print> prints=new ArrayList<>();Vec3 last;long seq;}
static final class Follower{UUID owner;long print;}
static final Map<UUID,S> states=new HashMap<>();
static final Map<UUID,Follower> followers=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);long now=c().ticks;ServerLevel l=p.level();
 s.prints.removeIf(f->f.expires<=now);
 if(p.isInWater()){
  if(c().waterHides&&!s.prints.isEmpty()){
   s.prints.clear();particles(l,ParticleTypes.SPLASH,p.getX(),p.getY()+.2,p.getZ(),12,.4);
  }
  s.last=null;
 }else if(c().sneakHides&&p.isShiftKeyDown()){
  s.last=null;
 }else if(p.onGround()&&!p.isPassenger()){
  if(s.last==null)s.last=p.position();
  else if(p.position().distanceTo(s.last)>=1.0){
   Print f=new Print();f.id=++s.seq;f.left=f.id%2==0;
   Vec3 dir=flat(s.last,p.position());
   double side=f.left?.16:-.16;
   f.pos=p.position().add(-dir.z*side,.08,dir.x*side);
   f.expires=now+Logic.lifetime(c().lifetime,intensity(p));
   s.prints.add(f);s.last=p.position();
   while(s.prints.size()>c().maxFootprints)s.prints.remove(0);
  }
 }
 if(now%5==0)for(Print f:s.prints){
  if(f.pos.distanceToSqr(p.position())>48*48)continue;
  double remaining=(f.expires-now)/(double)Math.max(1,Logic.lifetime(c().lifetime,intensity(p)));
  int col=remaining<.25?0x668899:c().effectColor;
  particles(l,dust(col),f.pos.x,f.pos.y,f.pos.z,2,.07);
 }
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;if(now%10!=0)return;
 Set<UUID> seen=new HashSet<>();
 for(ServerPlayer p:server.getPlayerList().getPlayers())if(active(p)){
  S s=states.get(p.getUUID());if(s==null||s.prints.isEmpty())continue;
  for(Mob m:mobs(p.level(),p.position(),c().detectionRange)){
   if(boss(m)||m.isNoAi()||seen.contains(m.getUUID()))continue;
   seen.add(m.getUUID());
   Follower f=followers.get(m.getUUID());
   if(f==null||!f.owner.equals(p.getUUID())){
    Print best=null;double dist=64;
    for(Print q:s.prints){double d=q.pos.distanceToSqr(m.position());if(d<dist){dist=d;best=q;}}
    if(best==null)continue;
    f=new Follower();f.owner=p.getUUID();f.print=best.id;followers.put(m.getUUID(),f);
   }
   // Skip faded footprints and advance past footprints already reached.
   Print target=null;
   for(Print q:s.prints){
    if(q.id<f.print)continue;
    if(q.pos.distanceToSqr(m.position())<2.25){f.print=q.id+1;continue;}
    target=q;break;
   }
   if(target==null){
    Print last=s.prints.get(s.prints.size()-1);
    f.print=last.id;
    target=last;
    if(m.distanceToSqr(p.position())>9&&m.position().distanceToSqr(last.pos)<2.25)continue;
   }
   if(m.distanceToSqr(p.position())<=6.25){
    m.setTarget(p);
   }else{
    // Follow the trail rather than knowing the player's current position.
    m.setTarget(null);
    m.getNavigation().moveTo(target.pos.x,target.pos.y,target.pos.z,1.05);
    if(now%20==0)line(p.level(),m.position().add(0,.2,0),target.pos,dust(c().effectColor));
   }
  }
 }
 followers.keySet().removeIf(id->!seen.contains(id)||!states.containsKey(followers.get(id).owner));
}
public static void leave(UUID id){states.remove(id);followers.values().removeIf(f->f.owner.equals(id));}
public static void inactive(ServerPlayer p){leave(p.getUUID());}
public static void clear(){states.clear();followers.clear();}
public static List<String> hud(ServerPlayer p){
 S s=st(p);int n=0;for(Follower f:followers.values())if(f.owner.equals(p.getUUID()))n++;
 return List.of("Glowing footprints: "+s.prints.size(),"Mobs following your trail: "+n,
 c().sneakHides?"Sneak or enter water to hide your trail":"Your footprints fade over time");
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
