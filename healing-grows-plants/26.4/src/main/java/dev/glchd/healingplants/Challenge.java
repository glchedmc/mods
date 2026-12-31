package dev.glchd.healingplants;
import dev.glchd.healingplants.core.*;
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
import static dev.glchd.healingplants.ChallengeMod.*;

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

static final class S{float health=-1;double accumulated;}
static final Map<UUID,S> states=new HashMap<>();
static final Map<UUID,Mob> hidden=new HashMap<>();
static final Map<String,Long> gardens=new HashMap<>();
static S st(ServerPlayer p){return states.computeIfAbsent(p.getUUID(),k->new S());}
static String key(Level l,BlockPos p){return dimOf(l)+":"+p.asLong();}
static void reveal(Mob m){clearSpeed(m);if(m.isInvisible()&&hidden.containsKey(m.getUUID()))m.setInvisible(false);}
static void revealAll(UUID id,Mob m){clearSpeed(m);m.setInvisible(false);}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);float h=p.getHealth();
 if(s.health>=0&&h>s.health){
  int[] n=Logic.grow(s.accumulated,h-s.health,c().plantsPerHeart,intensity(p));
  s.accumulated=h-s.health+s.accumulated;
  s.accumulated=Logic.remainder(s.accumulated,c().plantsPerHeart,intensity(p));
  if(n[0]>0)grow(p,Math.min(n[0],30));
 }
 s.health=h;
}
static void grow(ServerPlayer p,int count){
 ServerLevel l=p.level();BlockPos base=p.blockPosition();
 int r=c().growthRadius,made=0,life=c().plantLifetime*20;
 Block[] flowers={Blocks.POPPY,Blocks.DANDELION,Blocks.CORNFLOWER,Blocks.AZURE_BLUET,Blocks.SHORT_GRASS,Blocks.FERN};
 for(int attempt=0;attempt<count*8&&made<count;attempt++){
  int x=p.getRandom().nextInt(r*2+1)-r,z=p.getRandom().nextInt(r*2+1)-r;
  if(x*x+z*z>r*r+1)continue;
  for(int y=1;y>=-2;y--){
   BlockPos ground=base.offset(x,y-1,z),above=ground.above();
   if(!loaded(l,ground)||!solid(l,ground)||!passable(l,above))continue;
   String k=key(l,ground);
   if(gardens.containsKey(k)&&gardens.get(k)>c().ticks)break;
   boolean changed=change(l,ground,Blocks.MOSS_BLOCK.defaultBlockState(),life+20);
   Block flower=flowers[p.getRandom().nextInt(flowers.length)];
   boolean planted=placeAir(l,above,flower.defaultBlockState(),life);
   if(!changed&&!planted){
    // In the Nether and End, existing moss still grows; mark only changed ground.
    break;
   }
   gardens.put(k,c().ticks+life);made++;
   burst(l,Vec3.atCenterOf(above),c().effectColor,6);
   break;
  }
 }
 if(made>0)sound(l,p.position(),SoundEvents.BONE_MEAL_USE,1.1f);
}
public static void serverTick(MinecraftServer server){
 long now=c().ticks;
 if(now%5!=0)return;
 gardens.entrySet().removeIf(e->e.getValue()<=now);
 Set<UUID> current=new HashSet<>();
 for(ServerPlayer p:server.getPlayerList().getPlayers())if(active(p)){
  ServerLevel l=p.level();
  for(Mob m:mobs(l,p.position(),32)){
   if(boss(m)||current.contains(m.getUUID()))continue;
   BlockPos feet=m.blockPosition();
   if(!gardens.containsKey(key(l,m.getOnPos()))&&!gardens.containsKey(key(l,feet.below()))&&!gardens.containsKey(key(l,feet)))continue;
   boolean revealNow=!c().hideMobs||m.isInvisible()&&!hidden.containsKey(m.getUUID());
   for(ServerPlayer viewer:l.players())if(viewer.isAlive()&&!viewer.isSpectator()&&viewer.distanceTo(m)<=c().revealDistance)revealNow=true;
   if(!hidden.containsKey(m.getUUID())&&m.isInvisible()){
    speed(m,Logic.boost(c().mobSpeed,intensity(p)));
   }else{
    hidden.putIfAbsent(m.getUUID(),m);
    m.setInvisible(!revealNow);
    speed(m,Logic.boost(c().mobSpeed,intensity(p)));
   }
   current.add(m.getUUID());
   if(now%10==0)particles(l,ParticleTypes.HAPPY_VILLAGER,m.getX(),m.getY()+.3,m.getZ(),2,.3);
  }
 }
 Iterator<Map.Entry<UUID,Mob>> it=hidden.entrySet().iterator();
 while(it.hasNext()){
  var e=it.next();Mob m=e.getValue();
  if(!current.contains(e.getKey())||!m.isAlive()){
   m.setInvisible(false);clearSpeed(m);it.remove();
  }
 }
 moved.entrySet().removeIf(e->{
  Mob m=e.getValue();
  if(current.contains(e.getKey())&&m.isAlive())return false;
  clearSpeed(m);return true;
 });
 for(UUID id:current){Entity e=findEntity(id);if(e instanceof Mob m)moved.put(id,m);}
}
static final Map<UUID,Mob> moved=new HashMap<>();
public static void leave(UUID id){states.remove(id);}
public static void inactive(ServerPlayer p){states.remove(p.getUUID());}
public static void clear(){
 for(Mob m:hidden.values()){m.setInvisible(false);clearSpeed(m);}
 for(Mob m:moved.values())clearSpeed(m);
 hidden.clear();moved.clear();states.clear();gardens.clear();
}
public static List<String> hud(ServerPlayer p){
 return List.of("Overgrown patches: "+gardens.size(),"Mobs empowered by plants: "+hidden.size(),"Healing makes the ground grow");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(level instanceof ServerLevel l&&findChange(l,pos)!=null){
   if(player instanceof ServerPlayer p)overlay(p,"This block is temporary and will restore itself.");
   return false;
  }
  return true;
 });

}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void kill(ServerPlayer p,LivingEntity killed){}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

public static void reset(){clear();}
}
