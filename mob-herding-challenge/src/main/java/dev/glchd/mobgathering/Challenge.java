package dev.glchd.mobgathering;
import dev.glchd.mobgathering.core.Config.Station;
import dev.glchd.mobgathering.core.*;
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
import static dev.glchd.mobgathering.ChallengeMod.*;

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

static final class S{ServerLevel l;BlockPos pos;UUID owner;long start,end;}
static final Map<String,S> stations=new HashMap<>();
record Pending(ServerPlayer p,ServerLevel l,BlockPos pos,Block block,BlockState before,boolean use){}
static final List<Pending> pending=new ArrayList<>();
static boolean workstation(BlockState b){return Logic.workstation(blockId(b));}
static boolean loadedBlocks=false;

static void persist(String k,S s){
 storeKey(k+"|x",s.pos.getX());storeKey(k+"|y",s.pos.getY());storeKey(k+"|z",s.pos.getZ());
 storeKey(k+"|end",s.end);
}
// Persistent records use a numbered index so string keys need not encode numeric data.
static void storeKey(String k,double v){c().savedData.put(k,v);}
static void writeAll(){
 c().savedData.clear();
 c().savedStations.clear();
 for(S s:stations.values()){
  Config.Station d=new Config.Station();d.dim=dimOf(s.l);d.pos=s.pos.asLong();d.owner=s.owner.toString();d.start=s.start;d.end=s.end;
  c().savedStations.add(d);
 }
}
static void loadAll(MinecraftServer server){
 if(loadedBlocks)return;loadedBlocks=true;
 for(Config.Station d:c().savedStations){
  for(ServerLevel l:server.getAllLevels())if(dimOf(l).equals(d.dim)){
   try{
    S s=new S();s.l=l;s.pos=BlockPos.of(d.pos);s.owner=UUID.fromString(d.owner);s.start=d.start;s.end=d.end;
    stations.put(d.dim+":"+d.pos,s);
   }catch(IllegalArgumentException ignored){}
  }
 }
}
static void register(ServerPlayer p,BlockPos pos){
 String k=dimOf(p.level())+":"+pos.asLong();
 if(stations.containsKey(k))return;
 if(stations.size()>=64){
  String oldest=null;long time=Long.MAX_VALUE;
  for(var e:stations.entrySet())if(e.getValue().start<time){oldest=e.getKey();time=e.getValue().start;}
  if(oldest!=null)stations.remove(oldest);
 }
 S s=new S();s.l=p.level();s.pos=pos.immutable();s.owner=p.getUUID();s.start=c().ticks;
 s.end=c().ticks+c().stationMinutes*1200L;stations.put(k,s);writeAll();
 overlay(p,"Hostile mobs will gather around this workstation. Defend it!");
}
public static void serverTick(MinecraftServer server){
 loadAll(server);long now=c().ticks;
 for(Pending q:pending){
  if(!active(q.p)||q.p.level()!=q.l||!loaded(q.l,q.pos))continue;
  BlockState b=q.l.getBlockState(q.pos);
  if(q.use){if(workstation(b))register(q.p,q.pos);}
  else if(b.getBlock()==q.block&&b!=q.before&&workstation(b))register(q.p,q.pos);
 }
 pending.clear();
 if(now%10!=0)return;
 boolean changed=false;
 Iterator<Map.Entry<String,S>> it=stations.entrySet().iterator();
 while(it.hasNext()){
  S s=it.next().getValue();ServerLevel l=s.l;
  if(now>=s.end){it.remove();changed=true;continue;}
  if(!loaded(l,s.pos))continue;
  if(!workstation(l.getBlockState(s.pos))){it.remove();changed=true;continue;}
  ServerPlayer p=server.getPlayerList().getPlayer(s.owner);
  if(p==null||!active(p)||p.level()!=l)continue;
  Vec3 at=Vec3.atCenterOf(s.pos);
  if(p.position().distanceToSqr(at)>64*64)continue;
  if(now%20==0){
   ring(l,at.add(0,-.45,0),2.0,dust(c().effectColor));
   particles(l,ParticleTypes.ENCHANT,at.x,at.y+1,at.z,8,.4);
  }
  if(now-s.start<c().warningSeconds*20L)continue;
  int count=0;
  int limit=(int)Math.min(24,Math.ceil(c().maxHostiles*Math.min(2,Math.max(.5,intensity(p)))));
  for(Mob m:mobs(l,at,c().attractRadius)){
   if(boss(m)||m.isNoAi())continue;
   if(count++>=limit)break;
   double d=m.position().distanceTo(at);
   // Let a mob fight a player who is right beside it; otherwise head to the workstation.
   if(m.distanceTo(p)<2.5){m.setTarget(p);}
   else if(d>3){
    m.setTarget(null);
    m.getNavigation().moveTo(at.x,s.pos.getY(),at.z,1.0);
   }else{
    m.setTarget(p);
   }
   if(now%20==0&&count<=4)line(l,center(m),at.add(0,.5,0),dust(c().effectColor));
  }
 }
 if(changed)writeAll();
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 if(stations.remove(dimOf(p.level())+":"+pos.asLong())!=null)writeAll();
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(!c().defendReward||!(killed instanceof Enemy))return;
 for(S s:stations.values())if(s.l==p.level()&&s.owner.equals(p.getUUID())&&Vec3.atCenterOf(s.pos).distanceTo(p.position())<=10){
  effect(p,MobEffects.HASTE,100,0);burst(p.level(),center(p),c().effectColor,10);break;
 }
}
public static void clear(){
 if(loadedBlocks)writeAll();
 // Stop keeps saved workstations; reset clears them.
 stations.clear();pending.clear();loadedBlocks=false;
}
public static void reset(){clear();stations.clear();c().savedStations.clear();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 int n=0;double nearest=Double.MAX_VALUE;
 for(S s:stations.values())if(s.l==p.level()&&s.owner.equals(p.getUUID())){
  n++;nearest=Math.min(nearest,Vec3.atCenterOf(s.pos).distanceTo(p.position()));
 }
 return List.of("Active workstations: "+n,n==0?"Place or use a workstation to begin":"Nearest workstation: "+Math.round(nearest)+" blocks");
}

public static void init(){

 net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player,level,hand,hit)->{
  if(player instanceof ServerPlayer p&&level instanceof ServerLevel l&&active(p)){
   if(server()!=null)loadAll(server());
   BlockPos clicked=hit.getBlockPos().immutable();
   ItemStack item=p.getItemInHand(hand);
   if(!item.isEmpty()&&item.getItem() instanceof BlockItem bi&&workstation(bi.getBlock().defaultBlockState())){
    for(BlockPos pos:List.of(clicked,clicked.relative(hit.getDirection())))
     if(loaded(l,pos))pending.add(new Pending(p,l,pos,bi.getBlock(),l.getBlockState(pos),false));
   }else if(c().existingStations&&hand==net.minecraft.world.InteractionHand.MAIN_HAND&&loaded(l,clicked)&&workstation(l.getBlockState(clicked))){
    pending.add(new Pending(p,l,clicked,l.getBlockState(clicked).getBlock(),l.getBlockState(clicked),true));
   }
  }
  return net.minecraft.world.InteractionResult.PASS;
 });

}

public static void tick(ServerPlayer p,ChallengeMod.PlayerTrack t){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void leave(UUID id){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
