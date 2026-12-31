package dev.glchd.timebank;
import dev.glchd.timebank.core.*;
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
import static dev.glchd.timebank.ChallengeMod.*;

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

static final class S{ServerPlayer p;}
static final Map<UUID,S> states=new HashMap<>();
static S st(ServerPlayer p){S s=states.computeIfAbsent(p.getUUID(),k->new S());s.p=p;
 String key=p.getUUID()+":bank";
 if(!c().savedData.containsKey(key))c().savedData.put(key,(double)Math.min(c().capacity,c().startingTime));
 return s;
}
static double bank(ServerPlayer p){st(p);return saved(p,"bank",0);}
static void addTime(ServerPlayer p,double amount){st(p);storeSaved(p,"bank",Logic.change(saved(p,"bank",0),amount,c().capacity));}
static String area(ServerPlayer p){
 BlockPos b=p.blockPosition();int n=c().areaSize;
 return "area:"+dimOf(p.level())+":"+Math.floorDiv(b.getX(),n)+":"+Math.floorDiv(b.getZ(),n);
}
public static void tick(ServerPlayer p,PlayerTrack t){
 S s=st(p);ServerLevel l=p.level();long now=c().ticks;
 if(c().passiveDrain)addTime(p,-intensity(p)/20.0);
 if(t.jumped)addTime(p,-.25*intensity(p));
 String a=area(p);
 if(saved(p,a,0)==0){
  boolean first=saved(p,"initialized",0)==0;
  storeSaved(p,a,1);storeSaved(p,"initialized",1);
  if(!first){
   addTime(p,c().exploreReward);
   burst(l,p.position().add(0,1,0),c().effectColor,12);
   overlay(p,"New area discovered: +"+c().exploreReward+"s");
  }
 }
 double b=bank(p);
 if(b<=0){
  speed(p,Logic.penalty(intensity(p)));
  if(now%10==0)ring(l,p.position(),.8,dust(0xFF5555));
  if(now%100==0)sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,.9f);
 }else{
  clearSpeed(p);
  if(now%40==0&&b<20)overlay(p,"Time bank is low! Explore or fight to refill it.");
 }
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 addTime(p,-c().actionCost*intensity(p));
}
public static void damaged(LivingEntity e,DamageSource source,float amount){
 if(source.getEntity() instanceof ServerPlayer p&&active(p)&&e!=p)addTime(p,-.5*intensity(p));
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(killed instanceof Enemy){
  addTime(p,c().killReward);
  burst(p.level(),center(p),c().effectColor,15);
  sound(p.level(),p.position(),SoundEvents.EXPERIENCE_ORB_PICKUP,1.2f);
 }
}
record Place(ServerPlayer p,ServerLevel l,BlockPos clicked,BlockPos adjacent,Block block,net.minecraft.world.InteractionHand hand,Item item,int count){}
static final List<Place> places=new ArrayList<>();
public static void serverTick(MinecraftServer server){
 for(Place q:places){
  if(!active(q.p)||q.p.level()!=q.l)continue;
  ItemStack after=q.p.getItemInHand(q.hand);
  if((q.p.isCreative()||after.getItem()!=q.item||after.getCount()<q.count)&&
     ((loaded(q.l,q.adjacent)&&q.l.getBlockState(q.adjacent).getBlock()==q.block)||
      (loaded(q.l,q.clicked)&&q.l.getBlockState(q.clicked).getBlock()==q.block)))
   addTime(q.p,-c().actionCost*intensity(q.p));
 }
 places.clear();
}
static void cleanup(UUID id){S s=states.remove(id);if(s!=null)clearSpeed(s.p);}
public static void leave(UUID id){cleanup(id);}
public static void inactive(ServerPlayer p){cleanup(p.getUUID());}
public static void clear(){for(UUID id:new ArrayList<>(states.keySet()))cleanup(id);places.clear();}
public static void reset(){clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 double b=bank(p);
 return List.of("Time bank "+time((long)Math.ceil(b*20))+" "+bar(b,c().capacity),
 b<=0?"EMPTY - explore or defeat mobs to recover":"New area +"+c().exploreReward+"s | Hostile kill +"+c().killReward+"s");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(player instanceof ServerPlayer p&&level instanceof ServerLevel l&&active(p)){
   ItemStack item=p.getItemInHand(hand);
   if(!item.isEmpty()&&item.getItem() instanceof BlockItem bi){
    BlockPos clicked=hit.getBlockPos().immutable(),adj=clicked.relative(hit.getDirection());
    if(loaded(l,clicked)&&loaded(l,adj)&&l.getBlockState(clicked).getBlock()!=bi.getBlock()&&l.getBlockState(adj).getBlock()!=bi.getBlock())
     places.add(new Place(p,l,clicked,adj,bi.getBlock(),hand,item.getItem(),item.getCount()));
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

 net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents.BEFORE.register((level,player,pos,state,be)->{
  if(level instanceof ServerLevel l&&findChange(l,pos)!=null){
   if(player instanceof ServerPlayer p)overlay(p,"This block is temporary and will restore itself.");
   return false;
  }
  return true;
 });

}

public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void death(LivingEntity e,DamageSource source){}
public static void stop(){clear();}

}
